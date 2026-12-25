package tv.own.owntv.player

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.player.MpvCodecPolicy.ffmpegCodecName
import tv.own.owntv.player.MpvCodecPolicy.hardwareCanDecode
import tv.own.owntv.player.MpvCodecPolicy.videoMimeFor
import tv.own.owntv.player.MpvTimings.RENDER_RECONFIG_MS

/**
 * Video decode capability checks, failure message mapping, and the 3-rung decode rescue ladder
 * (archive software → mediacodec-copy → software) for [OwnTVPlayer].
 */
internal class MpvDecodeRescue(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsBinder: MpvSettingsBinder,
    private val buffering: MutableStateFlow<Boolean>,
    private val position: StateFlow<Long>,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val loadGeneration: () -> Int,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val lastVideoHeightPx: () -> Int,
    private val glUnsupported: () -> Boolean,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val resolutionLabel: (Int) -> String?,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
    ) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
) {
    /** Hardware definitely can't decode the current stream's codec at its declared size. */
    fun hardwareCannotDecodeCurrent(): Boolean {
        val currentLoad = load()
        val mime = ffmpegCodecName(currentLoad.currentVideoCodec)?.let { videoMimeFor(it) } ?: return false
        val w = currentLoad.currentWidthPx
        val h = currentLoad.currentHeightPx.takeIf { it > 0 } ?: lastVideoHeightPx()
        if (w <= 0 || h <= 0) return false
        return hardwareCanDecode(mime, w, h) == false
    }

    /** mpv/decoder text that means "the video decoder failed", as opposed to a container/network fault. */
    private val decoderFailureRx = Regex(
        "mediacodec|omx\\.|c2\\.|hwdec|hardware decod|could not open codec|decoder|0x8000|0xfffffff",
        RegexOption.IGNORE_CASE,
    )
    fun looksLikeDecoderFailure(raw: String?): Boolean =
        raw != null && decoderFailureRx.containsMatchIn(raw)

    /** The copy rung is available: hardware decoding is on, GL works, and we haven't used it yet. */
    fun canTryCopyRescue(): Boolean =
        settingsBinder.hwDecodingActive() && !glUnsupported() && !item().triedCopyRescue && currentUrl() != null

    /** The software rung is available. Kept gated at ≤1080p — [enforceDecodeGuard] would abort above it —
     *  unless the user allowed software decoding above 1080p. */
    fun canTrySoftwareRescue(): Boolean =
        settingsBinder.hwDecodingActive() && !glUnsupported() && (lastVideoHeightPx() <= 1080 || settingsBinder.softwareAbove1080p) && currentUrl() != null

    /** Honest terminal state for a decode failure; presentation wording belongs to the HUD. */
    fun decodeFailureMessage(raw: String?): PlaybackFailure {
        val currentLoad = load()
        val res = resolutionLabel(currentLoad.currentHeightPx.takeIf { it > 0 } ?: lastVideoHeightPx())
        val codec = currentLoad.currentVideoCodec?.uppercase()
        if (hardwareCannotDecodeCurrent() && res != null && codec != null) {
            return PlaybackFailure.HardwareFormat(resolution = res, codec = codec)
        }
        return PlayerErrors.visibleFailure(raw, currentUrl(), PlaybackFailure.MpvOpenDecode)
    }

    /** Wraps a terminal mpv VOD error message: if ExoPlayer already failed this item first
     *  (ExoPlayer-preferred setting), report that both engines failed rather than just mpv. */
    fun vodErrorMessage(mpvMsg: PlaybackFailure): PlaybackFailure {
        val exoErr = item().exoFailureBeforeMpv ?: return mpvMsg
        android.util.Log.w(OwnTVPlayer.TAG, "VOD failed on BOTH engines — exo first: '$exoErr' / mpv: '$mpvMsg'")
        return PlaybackFailure.BothEnginesExoFirst
    }

    /** Where a rescue resumes. An archive has no Range support — reopening it at an offset fails
     *  outright, so it restarts, and so does a live stream. */
    private fun rescueResumePosition(): Long =
        if (isLiveContent() || item().archiveThisItem) 0L else position.value

    /**
     * The tail every rescue rung shares: reconfigure the render path, then reopen the same item once
     * mpv has applied it. The wait matters — reloading before the new vo/hwdec has landed reopens the
     * item on the path that just failed. [ItemState.forceFullProbe] because a rescue follows a decoder failure,
     * where the trimmed fast-zap probe may have under-read the stream's config.
     */
    private fun reloadAfterRescue(url: String, positionMs: Long) {
        val gen = loadGeneration()
        load().expectingPlayback = false
        buffering.value = true
        item().forceFullProbe = true
        mpvAsync { with(settingsBinder) { applyRenderConfig() } }
        scope.launch {
            delay(RENDER_RECONFIG_MS)
            if (gen == loadGeneration()) {
                loadUrl(url, currentMetaSnapshot(), isLiveContent(), positionMs, false)
            }
        }
    }

    /**
     * Rescue rung 2 on its own: reopen this item in pure software decode. Some weak TV decoders reject
     * streams software decoding plays fine.
     *
     * Callers that have already established the copy rung is wrong for their situation — a failure that
     * doesn't look like a decoder failure, or a direct path whose retries are spent — take this directly
     * rather than [tryDecodeRescue], which would try the copy rung first.
     */
    fun trySoftwareRescue(reason: String): Boolean {
        val url = currentUrl() ?: return false
        if (!canTrySoftwareRescue()) return false
        item().forceSoftwareThisLoad = true
        android.util.Log.w(OwnTVPlayer.TAG, "$reason — rescue rung 2: software decode")
        // Worth a log line even though playback recovers: a stream that only plays on rung 2 is the
        // exact "it stutters on my box but not yours" report that used to arrive with no evidence.
        PlaybackErrorLog.event(
            context, "mpv", isLiveContent(),
            reason = PlayerFailureReason.SOFTWARE_FALLBACK,
            detail = reason,
        )
        reloadAfterRescue(url, rescueResumePosition())
        return true
    }

    /**
     * Step down the decode ladder one rung and reload the same item: copy rescue → software → nothing.
     * Returns true when a rung was taken (the caller must not also surface an error).
     */
    fun tryDecodeRescue(reason: String): Boolean {
        val url = currentUrl() ?: return false
        if (!canTryCopyRescue()) return trySoftwareRescue(reason)
        val currentItem = item()
        currentItem.triedCopyRescue = true
        currentItem.forceCopyThisLoad = true
        android.util.Log.w(OwnTVPlayer.TAG, "$reason — rescue rung 1: hwdec=mediacodec-copy (GL compositing)")
        PlaybackErrorLog.event(
            context, "mpv", isLiveContent(),
            reason = PlayerFailureReason.COPY_MODE_FALLBACK,
            detail = reason,
        )
        reloadAfterRescue(url, rescueResumePosition())
        return true
    }

    /**
     * The mid-GOP rescue: this catch-up archive was opened in hardware and produced no picture, so
     * reopen it in software and remember the channel for the rest of the session
     * ([LiveStreamQuirks.rememberArchiveNeedsSoftware]).
     *
     * This is the counterpart of opening archives in hardware by default. It runs BEFORE the generic
     * decode ladder wherever both could apply: for an archive, mid-GOP is the likely cause, and the
     * generic rungs either burn retries on a path that will fail identically (the copy rung still hands
     * the decoder the same mid-GOP bytes) or refuse above 1080p — where a mid-GOP archive is exactly as
     * broken. Returns true when the rescue was taken, so the caller must not also error/hard-reset.
     */
    fun tryArchiveSoftwareRescue(reason: String): Boolean {
        val url = currentUrl() ?: return false
        val currentItem = item()
        if (!currentItem.archiveThisItem || currentItem.forceSoftwareThisLoad || glUnsupported()) return false
        LiveStreamQuirks.rememberArchiveNeedsSoftware(url)
        currentItem.forceSoftwareThisLoad = true
        android.util.Log.w(OwnTVPlayer.TAG, "$reason — archive rescue: reopening mid-GOP catch-up in software decode")
        PlaybackErrorLog.event(
            context, "mpv", isLiveContent(),
            reason = PlayerFailureReason.ARCHIVE_SOFTWARE_FALLBACK,
            detail = reason,
        )
        // Archives are served without Range support: always restart from the beginning.
        reloadAfterRescue(url, 0L)
        return true
    }
}
