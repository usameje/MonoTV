package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import androidx.core.graphics.createBitmap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.TrackLanguages
import tv.own.owntv.player.MpvCodecPolicy.regularCodecInfos
import tv.own.owntv.player.MpvTimings.DECODER_RELEASE_MS
import tv.own.owntv.player.MpvTimings.FREEZE_MAX_W

/**
 * Owns [ExoSubtitleEngine] lifecycle, audio codec gating, image-subtitle handoff, fresh-surface
 * Exo restarts, freeze-frame PixelCopy capture/recycling, and teardown back to mpv for
 * [OwnTVPlayer].
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
internal class VodExoHandoff(
    private val context: Context,
    private val streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    private val scope: CoroutineScope,
    private val settingsBinder: MpvSettingsBinder,
    private val trackManager: MpvTrackManager,
    private val localFiles: LocalFileSession,
    private val exoBridge: VodExoBridge,
    private val toastRenderer: PlayerToastRenderer,
    private val directRender: MutableStateFlow<Boolean>,
    private val position: StateFlow<Long>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val volume: StateFlow<Int>,
    private val audioOnly: StateFlow<Boolean>,
    private val engineChip: MutableStateFlow<String?>,
    private val subText: MutableStateFlow<String?>,
    private val surfaceResetToken: MutableStateFlow<Int>,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val loadGeneration: () -> Int,
    private val bumpLoadGeneration: () -> Unit,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val currentUserAgent: () -> String?,
    private val currentHeaders: () -> Map<String, String>,
    private val currentDrm: () -> tv.own.owntv.core.drm.DrmConfig?,
    private val currentManifestType: () -> tv.own.owntv.core.player.ManifestType?,
    private val attachedSurface: () -> Surface?,
    private val surfaceWidth: () -> Int,
    private val surfaceHeight: () -> Int,
    private val playerBudget: () -> PlayerBudget?,
    private val setPlayerBudget: (PlayerBudget) -> Unit,
    private val setPendingUrl: (String?) -> Unit,
    private val setForceSurfaceResetNextLoad: (Boolean) -> Unit,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val cancelErrorAndVideoChecks: () -> Unit,
    private val toast: (String) -> Unit,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
    ) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
    private val stopWithStopClassification: MpvCore.(String) -> Unit,
    private val setMpvHasSurface: (Boolean) -> Unit,
    private val reattachMpvSurface: (Surface) -> Unit,
    private val onPreviewSeekReady: () -> Unit = {},
    private val onAbortSeekPreview: () -> Unit = {},
) {
    var exoEngine: ExoSubtitleEngine? = null
    @Volatile var exoActive = false
    var mpvFailureBeforeFallback: PlaybackFailure? = null
    private var pendingImageSub: TrackOption? = null
    private val freezeHandler = android.os.Handler(android.os.Looper.getMainLooper())

    private val _freezeFrame = MutableStateFlow<android.graphics.Bitmap?>(null)
    /** A snapshot of the last mpv frame, shown over the surface during the mpv→ExoPlayer swap so the
     *  ~second-long decoder switch doesn't flash black. Cleared on ExoPlayer's first rendered frame. */
    val freezeFrame: StateFlow<android.graphics.Bitmap?> = _freezeFrame.asStateFlow()

    /**
     * Replace the freeze frame, recycling the one it replaces.
     *
     * The bitmap is an `ARGB_8888` captured at up to [FREEZE_MAX_W] wide (~2 MB; it used to be captured
     * full-size, ~33 MB at 4K). It was recycled only on the PixelCopy failure branch, so every
     * *successful* handoff left the previous one to the garbage collector, and a session of engine
     * switches on a 4K film walked the heap up a step at a time.
     *
     * Recycling here is safe because the only consumer draws it from `freezeFrame` and is unmounted before
     * the value changes: the swap sets it once, and it is cleared when ExoPlayer renders its first frame
     * or the handoff is torn down.
     */
    fun setFreezeFrame(next: android.graphics.Bitmap?) {
        val previous = _freezeFrame.value
        _freezeFrame.value = next
        if (previous != null && previous !== next && !previous.isRecycled) {
            runCatching { previous.recycle() }
        }
    }

    /**
     * ExoPlayer's counterpart of `reloadCurrentInPlace`: rebuild it at its position, so an audio setting
     * it reads at build time (surround, passthrough) reaches the film playing now. The subtitle on screen
     * comes along, as on the HUD engine toggle.
     */
    fun rebuildExoInPlace() {
        val url = currentUrl() ?: return
        val selSub = trackManager.subTrackList.value.firstOrNull { it.selected }
        item().pendingExoExternalSelect = selSub?.let { s -> trackManager.sessionExternalSubs.firstOrNull { it.title == s.label } }
        restartExoOnFreshSurface(url, position.value, selSub.takeIf { item().pendingExoExternalSelect == null }, loadGeneration())
    }

    /** ExoPlayer can play this VOD's active audio? The hand-off to ExoPlayer (image subtitle, fallback)
     *  is refused when it cannot, so it doesn't fail and bounce back to mpv. Video is the same MediaCodec
     *  under both, so only audio gates it — see [ExoAudioGate.verdict]. Unknown codec → try. */
    fun audioCodecSafeForExo(): Boolean {
        val sel = trackManager.audioTrackList.value.firstOrNull { it.selected } ?: trackManager.audioTrackList.value.firstOrNull()
        val codec = sel?.codec?.lowercase() ?: return true
        // A receiver that takes DTS/TrueHD is a way to play it too — when the settings let it bitstream.
        val passthrough = settingsBinder.multichannelAllowed() && settingsBinder.playbackSettings.value?.let {
            AudioDynamics.passthroughAllowed(it.audioPassthrough, it.nightMode, it.volumeLevelling)
        } != false
        val verdict = ExoAudioGate.verdict(
            codec,
            deviceDecoder = ::deviceHasAudioDecoder,
            ffmpeg = FfmpegAudio::supports,
            passthrough = { passthrough && outputTakesPassthrough(it) },
        )
        android.util.Log.i(OwnTVPlayer.TAG, "Exo codec gate: audio codec='$codec' → $verdict")
        return verdict.safe
    }

    /** The current audio output (HDMI/ARC receiver) can bitstream [mime] undecoded. */
    private fun outputTakesPassthrough(mime: String): Boolean = runCatching {
        val attributes = OWNTV_MEDIA_AUDIO
        androidx.media3.exoplayer.audio.AudioCapabilities.getCapabilities(context, attributes, null, emptyList())
            .isPassthroughPlaybackSupported(androidx.media3.common.Format.Builder().setSampleMimeType(mime).build(), attributes)
    }.getOrDefault(false)

    /** Does this device expose a (hardware or software) MediaCodec decoder for [mime]? */
    private fun deviceHasAudioDecoder(mime: String): Boolean = runCatching {
        regularCodecInfos().any { info -> !info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) } }
    }.getOrDefault(false)

    /** Hand playback from mpv to ExoPlayer to show an image subtitle (VOD only). */
    fun handoffToExo(sub: TrackOption) {
        onAbortSeekPreview()
        // A guard, not a value: the handoff deliberately tears this surface down and starts ExoPlayer on
        // a fresh one (see the capture/settle comment below), so there must BE one, but never this one.
        if (attachedSurface() == null) return
        val url = currentUrl() ?: return
        if (!audioCodecSafeForExo()) {
            toast(toastRenderer.render(PlaybackFailure.ImageSubtitleAudio))
            // The selection is deliberately left alone. The handoff was refused, so mpv keeps playing with
            // whatever subtitle was already on — blanking the list claimed the user's working text subtitle
            // had been switched off while it carried on rendering.
            return
        }
        val pos = position.value
        pendingImageSub = sub
        trackManager.subTrackList.value = trackManager.subTrackList.value.map { it.copy(selected = it.id == sub.id) }
        bumpLoadGeneration() // supersede any mpv retry/watchdog work for this item
        cancelErrorAndVideoChecks()
        load().expectingPlayback = false
        error.value = null
        buffering.value = true
        val gen = loadGeneration()
        // Capture the current frame to mask the decoder swap, THEN stop mpv + release its surface on the
        // worker (frees the connection + decoder), THEN — after a settle beat, on a FRESH surface — start
        // ExoPlayer. The settle + recreation matter: mpv's MediaCodec takes a moment to release and leaves
        // the surface dirty (Realtek), which intermittently gave Exo "audio plays, no video".
        captureFreezeThen {
            mpvAsync {
                stopWithStopClassification("handoff to exo")
                setPropertyString("vo", "null")
                runCatching { this.detachSurface() }; setMpvHasSurface(false) // mpv's detachSurface (the receiver), not OwnTVPlayer's
                scope.launch {
                    delay(DECODER_RELEASE_MS) // let mpv's MediaCodec finish releasing before ExoPlayer claims the decoder
                    if (gen != loadGeneration()) return@launch // superseded meanwhile
                    setPendingUrl(url)
                    load().pendingSeekMs = pos
                    load().pendingStartPaused = false
                    load().pendingExoSub = sub
                    load().pendingExoStart = true
                    surfaceResetToken.value++ // fresh surface → attachSurface routes it into startExo
                }
            }
        }
    }

    fun startExo(url: String, pos: Long, surface: Surface?, sub: TrackOption?) {
        exoActive = true
        engineChip.value = "EXO"
        exoBridge.markActive()
        directRender.value = true // ExoPlayer also renders direct-to-surface → the view sizes for zoom
        subText.value = null // mpv's text overlay is off during the handoff
        val budget = playerBudget() ?: PlayerBudget.of(context).also(setPlayerBudget)
        val engine = exoEngine ?: ExoSubtitleEngine(context, streamingHttp, budget, exoBridge, settingsBinder.exoAudioDelay).also { exoEngine = it }
        engine.onPreviewSeekReady = onPreviewSeekReady
        engine.setVideoTrackDisabled(currentMetaSnapshot().isAudioItem || audioOnly.value)
        // Keep the handoff engine on the same audio policy as mpv, and let its watchdog restart the item
        // on a stereo sink — the session latch is already set by the time this fires, so `start` rebuilds.
        engine.surroundMode = settingsBinder.surroundMode
        engine.hwDecodingEnabled = settingsBinder.hwDecoding
        engine.softwareAbove1080p = settingsBinder.softwareAbove1080p
        engine.preferSdr = settingsBinder.preferSdr
        settingsBinder.playbackSettings.value?.let {
            engine.passthroughAllowed = AudioDynamics.passthroughAllowed(it.audioPassthrough, it.nightMode, it.volumeLevelling)
        }
        // Auto frame rate and the preferred languages used to reach mpv only, so an item that landed on
        // ExoPlayer (image-subtitle handoff, "prefer ExoPlayer for VOD", or an mpv fallback) quietly
        // ignored three settings the user had set. Same values, same source of truth.
        engine.autoFrameRateEnabled = settingsBinder.autoFrameRateFilms
        settingsBinder.playbackSettings.value?.let {
            engine.filmBufferSecs = it.vodBufferSecs
            engine.filmTimeoutSecs = it.vodNetworkTimeoutSecs
            engine.filmReconnects = it.vodReconnects
            engine.backgroundPlayback = it.backgroundPlayback
        }
        engine.qualityCap = settingsBinder.qualityCap()
        // An engine switch is no new load, so the remembered audio language would count as applied
        // already and ExoPlayer would open on its default track: apply it again to ExoPlayer's list.
        // (The subtitle on screen is carried across explicitly — see [sub].)
        trackManager.trackRecall?.audioDone = false
        engine.prefAudioLang = TrackLanguages.forEngine(settingsBinder.prefAudioLang)
        engine.prefSubLang = settingsBinder.prefSubLang
        // Carry this item's request identity across the handoff — a stream that needs a custom
        // UA/Referer on mpv needs exactly the same on ExoPlayer.
        engine.userAgent = currentUserAgent()
        engine.httpHeaders = currentHeaders()
        engine.drmConfig = currentDrm()
        engine.manifestType = currentManifestType()
        val restartGen = loadGeneration()
        engine.onAudioFallback = { stereoLatched ->
            if (stereoLatched) toast(toastRenderer.render(PlaybackFailure.Surround))
            // Rebuilding immediately on the same Surface leaves some Realtek/TCL decoders alive-but-
            // blank. Release first, give MediaCodec time to settle, then restart on a fresh Surface.
            if (restartGen == loadGeneration() && exoActive) {
                restartExoOnFreshSurface(url, position.value, sub, restartGen)
            }
        }
        // ExoPlayer's own software rung: this item failed on Exo's hardware decoder in a way a software
        // decoder can plausibly fix, so restart it HERE rather than handing it to mpv. Keeps the ladder
        // symmetric (Exo hardware → Exo software → mpv hardware → mpv copy → mpv software) instead of
        // leaving the user's preferred engine after a single hardware stumble.
        //
        // fromStart: a mid-GOP archive has no Range support, so resuming at an offset would fail
        // outright — it restarts at 0. A normal movie/episode resumes where it stopped.
        engine.onSoftwareRescue = { _, fromStart ->
            if (restartGen == loadGeneration() && exoActive) {
                item().forceSoftwareThisLoad = true
                PlaybackErrorLog.event(
                    context, "exoplayer", isLiveContent(),
                    reason = PlayerFailureReason.SOFTWARE_FALLBACK,
                    detail = "hardware decoder produced no usable video on ExoPlayer",
                )
                restartExoOnFreshSurface(
                    url = url,
                    pos = if (fromStart) 0L else position.value,
                    sub = sub,
                    generation = restartGen,
                )
            }
        }
        val extSelect = item().pendingExoExternalSelect
        item().pendingExoExternalSelect = null
        engine.start(
            localFiles.sourceUrl(url), pos, surface, sub?.lang, sub?.typeIndex ?: -1, fallback = item().exoVodFallback,
            // Re-seed this session's external subs so they stay listed across the engine switch;
            // only when Exo owns playback as a VOD engine (the HUD shows Exo's track list then).
            sideloadSubs = if (item().exoVodFallback) trackManager.sessionExternalSubs.toList() else emptyList(),
            selectExternalLabel = extSelect?.title,
            // Carry this item's decode path across the engine switch: whichever rung mpv ended up on is
            // the one that works for this stream, and a mid-GOP archive fails ExoPlayer's hardware
            // decoder the same way it failed mpv's.
            preferSoftware = item().forceSoftwareThisLoad,
            isArchive = item().archiveThisItem,
        )
        // Re-apply the carried subtitle's remembered timing on the incoming engine.
        if (extSelect != null) trackManager.onActiveSubtitleChanged?.invoke("path:${extSelect.path}")
        else if (sub != null && !sub.image) trackManager.onActiveSubtitleChanged?.invoke("emb:${sub.typeIndex}:${sub.lang ?: ""}")
        engine.setVolume(volume.value) // carry the current HUD volume into ExoPlayer
        exoBridge.startExoTick()
    }

    /**
     * Rebuild Exo after a renderer configuration change without reusing the outgoing decoder's Surface.
     *
     * Both the surround -> stereo fallback and the hardware -> software rescue replace the renderer
     * factory, which means replacing the whole ExoPlayer and its MediaCodec video decoder. Realtek/TCL
     * devices can leave that decoder's buffer queue dirty after release; immediately binding the new
     * decoder to the same Surface then gives audio with a permanently blank picture. Every cross-engine
     * transition already observes [DECODER_RELEASE_MS] and recreates the Surface for this reason.
     *
     * Keep Exo logically active so the UI never exposes or reattaches mpv during the short restart. Once
     * the fresh Surface arrives, `attachSurface` consumes [LoadState.pendingExoStart] and calls [startExo]
     * at the captured position with the new stereo/software policy already latched.
     */
    fun restartExoOnFreshSurface(
        url: String,
        pos: Long,
        sub: TrackOption?,
        generation: Int,
    ) {
        if (generation != loadGeneration() || !exoActive || currentUrl() != url) return
        buffering.value = true
        exoBridge.stopExoTick()
        exoEngine?.stop()
        scope.launch {
            delay(DECODER_RELEASE_MS)
            if (generation != loadGeneration() || !exoActive || currentUrl() != url) return@launch
            if (currentMetaSnapshot().isAudioItem) {
                startExo(url, pos, surface = null, sub = sub)
                return@launch
            }
            setPendingUrl(url)
            load().pendingSeekMs = pos
            load().pendingStartPaused = false
            load().pendingExoSub = sub
            load().pendingExoStart = true
            surfaceResetToken.value++
        }
    }

    /** PixelCopy the live surface into a bitmap (shown during the swap), then run [block]. Best-effort:
     *  on any failure or after a short timeout it proceeds with no freeze (no worse than a black flash). */
    private fun captureFreezeThen(block: () -> Unit) {
        val surface = attachedSurface()
        val w = surfaceWidth(); val h = surfaceHeight()
        if (surface == null || w <= 0 || h <= 0) {
            android.util.Log.w(OwnTVPlayer.TAG, "freeze-frame skipped: surface=${surface != null} size=${w}x$h sdk=${android.os.Build.VERSION.SDK_INT}")
            block(); return
        }
        // PixelCopy scales into whatever destination it is given, and the frame is drawn with
        // FillBounds over the same geometry, so a reduced capture looks the same. At 4K a full-size
        // ARGB_8888 bitmap is ~33 MB allocated, copied and thrown away for a 250 ms placeholder that
        // sits behind a decoder switch; capped at FREEZE_MAX_W it is under 4 MB.
        val scale = minOf(1f, FREEZE_MAX_W.toFloat() / w)
        val cw = (w * scale).toInt().coerceAtLeast(1)
        val ch = (h * scale).toInt().coerceAtLeast(1)
        val bmp = runCatching { createBitmap(cw, ch) }.getOrNull()
        if (bmp == null) { android.util.Log.w(OwnTVPlayer.TAG, "freeze-frame skipped: bitmap alloc failed ${cw}x$ch"); block(); return }
        var proceeded = false
        val proceed = { if (!proceeded) { proceeded = true; block() } }
        runCatching {
            android.view.PixelCopy.request(surface, bmp, { result ->
                android.util.Log.i(OwnTVPlayer.TAG, "freeze-frame PixelCopy result=$result (SUCCESS=${android.view.PixelCopy.SUCCESS})")
                if (result == android.view.PixelCopy.SUCCESS) setFreezeFrame(bmp) else bmp.recycle()
                proceed()
            }, freezeHandler)
        }.onFailure { runCatching { bmp.recycle() }; proceed() }
        // Safety net: never block the handoff if PixelCopy doesn't call back.
        freezeHandler.postDelayed({ proceed() }, 250)
    }

    /** Tear down the Exo handoff and give the surface back to mpv (does NOT reload — caller decides). */
    fun deactivateExo() {
        if (!exoActive) return
        onAbortSeekPreview()
        exoActive = false
        item().exoVodFallback = false
        mpvFailureBeforeFallback = null
        engineChip.value = "MPV"
        exoBridge.resetOnDeactivate()
        setFreezeFrame(null)
        exoEngine?.stop()
        pendingImageSub = null
        attachedSurface()?.let(reattachMpvSurface)
    }

    /** Hand playback back to mpv (image sub turned off, a text sub picked, or an Exo failure), resuming
     *  the same item at its current position with subtitles off (or [thenSelectSid] applied after load). */
    fun revertToMpv(error: PlaybackFailure? = null, thenSelectSid: Int? = null) {
        if (!exoActive) return
        if (item().exoVodFallback) return // mpv already failed this item — never hand it back mid-fallback
        val url = currentUrl() ?: return
        val pos = position.value
        if (error != null) {
            MpvFallbackLog.record(
                context = context,
                scope = if (item().archiveThisItem) MpvFallbackLog.Scope.ARCHIVE else MpvFallbackLog.Scope.VOD,
                trigger = MpvFallbackLog.Trigger.AUTO_FALLBACK,
                reason = MpvFallbackLog.Reason.SUBTITLE_REQUIREMENT,
                code = error.javaClass.simpleName,
                ffmpegAvailable = FfmpegAudio.available,
                detail = error.toString(),
            )
        }
        deactivateExo() // releases Exo's codec
        error?.let { toast(toastRenderer.render(it)) }
        item().pendingSelectSid = thenSelectSid
        trackManager.subTrackList.value = trackManager.subTrackList.value.map { it.copy(selected = thenSelectSid != null && it.id == thenSelectSid) }
        buffering.value = true
        scope.launch {
            delay(DECODER_RELEASE_MS) // let ExoPlayer's MediaCodec finish releasing before mpv claims the decoder
            if (currentUrl() != url) return@launch // superseded (user zapped/backed out meanwhile)
            setForceSurfaceResetNextLoad(true) // Exo left the surface dirty — mpv gets a fresh one
            loadUrl(url, currentMetaSnapshot(), isLiveContent(), pos, false)
        }
    }

    fun clearFreezeCallbacks() {
        // Queued freeze-frame/PixelCopy callbacks must never fire after teardown (released surface/bitmap).
        freezeHandler.removeCallbacksAndMessages(null)
    }

    fun release() {
        clearFreezeCallbacks()
        exoActive = false
        exoEngine?.release()
        exoEngine = null
    }
}
