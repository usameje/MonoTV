package tv.own.owntv.player

import android.os.Handler
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.player.LivePreviewPolicies.FPS_BASELINE_MS
import tv.own.owntv.player.LivePreviewPolicies.FPS_GIVE_UP_ATTEMPTS
import tv.own.owntv.player.LivePreviewPolicies.FPS_MAX_ATTEMPTS
import tv.own.owntv.player.LivePreviewPolicies.FPS_TICK_MS
import tv.own.owntv.player.LivePreviewPolicies.QUICK_FPS_ATTEMPTS
import tv.own.owntv.player.LivePreviewPolicies.QUICK_FPS_TICK_MS

@OptIn(UnstableApi::class)
internal class LiveStreamInfo(
    private val player: () -> ExoPlayer?,
    private val mainHandler: () -> Handler,
    private val streamChips: () -> MutableStateFlow<List<String>>,
    private val videoFps: () -> MutableStateFlow<Float?>,
    private val activeRoute: () -> StreamRoute,
    private val tune: () -> TuneState,
    private val hwDecodingEnabled: () -> Boolean,
    private val audioWatchdog: () -> AudioWatchdog,
    private val surroundMode: () -> SurroundMode,
    private val builtLoadControl: () -> LiveBuffer.LoadControlMs?,
    private val effectivePrerollSecs: () -> Int,
    private val prerollOverrideSecs: () -> Int?,
    private val currentUrl: () -> String?,
) {
    val throughputTracker = ThroughputTracker()
    val fpsSample = FpsSample()
    /** The exact rate from frame timestamps; preferred over [fpsSample], which cannot tell 59.94 from 60. */
    val ptsRate = PtsFrameRate()
    var dropsBaseline = 0

    private var fpsAttempts = 0
    private val fpsFastRefresh: Runnable = Runnable {
        val exact = ptsRate.rate()?.takeIf { FpsSample.nearestStandardRate(it) != null }
        val counted = if (exact == null) player()?.let { fpsSample.peek(it) } else null
        fpsAttempts++
        val settled = settledFps(exact, counted, fpsSample.confident, fpsAttempts)
        if (settled != null) {
            fpsSample.publish(settled)
            LiveDiagnosticsLog.event("measured fps=$settled exact=${exact != null} tries=$fpsAttempts")
            updateStreamChips()
        } else if (fpsAttempts < FPS_GIVE_UP_ATTEMPTS) {
            mainHandler().postDelayed(fpsFastRefresh, FPS_TICK_MS)
        }
    }

    /** Puts the badge up as soon as [PtsFrameRate.quickRate] knows it, seconds before the exact rate. */
    private var quickAttempts = 0
    private val quickFpsBadge: Runnable = Runnable {
        quickAttempts++
        if (ptsRate.quickRate() != null) {
            updateStreamChips()
        } else if (quickAttempts < QUICK_FPS_ATTEMPTS) {
            mainHandler().postDelayed(quickFpsBadge, QUICK_FPS_TICK_MS)
        }
    }

    fun restartFpsMeasurement() {
        cancelFpsRefresh()
        quickAttempts = 0
        mainHandler().postDelayed(quickFpsBadge, QUICK_FPS_TICK_MS)
        fpsSample.resetWindow() // keeps the old reading visible until replaced
        fpsAttempts = 0
        mainHandler().postDelayed(fpsFastRefresh, FPS_BASELINE_MS)
    }

    fun cancelFpsRefresh() {
        mainHandler().removeCallbacks(quickFpsBadge)
        mainHandler().removeCallbacks(fpsFastRefresh)
    }

    /** Semantic media details for the playback error renderer. */
    fun exoSpec(): MediaSpec? {
        val f = player()?.videoFormat
        val codec = f?.sampleMimeType?.substringAfterLast('/')?.let { mimeName(it) }
        val resolution = if (f != null && f.width > 0 && f.height > 0) "${f.width}x${f.height}" else null
        val decoder = tune().lastVideoDecoder?.let { DecoderSpec.Named(it, hardware = tune().lastVideoDecoderHardware == true) }
            ?: if (f != null) DecoderSpec.Hardware() else null
        return MediaSpec(codec = codec, resolution = resolution, decoder = decoder)
            .takeIf { it.codec != null || it.resolution != null || it.decoder != null }
    }

    /** Technical readout for the stream-info overlay, from the active ExoPlayer formats. */
    fun streamInfo(): List<StreamInfoRow> {
        val p = player() ?: return emptyList()
        val out = ArrayList<StreamInfoRow>()
        out += StreamInfoRow(StreamInfoLabel.ENGINE, StreamInfoValue.Engine(StreamEngine.EXOPLAYER))
        out += StreamInfoRow(StreamInfoLabel.FORMAT, StreamInfoValue.Format(activeRoute().formatLabel))
        p.videoFormat?.let { f ->
            out += StreamInfoRow(
                StreamInfoLabel.VIDEO,
                StreamInfoValue.Video(
                    codec = f.sampleMimeType?.substringAfterLast('/')?.let { mimeName(it) },
                    width = f.width.takeIf { it > 0 },
                    height = f.height.takeIf { it > 0 },
                    fps = badgeFps(f)?.toDouble(),
                ),
            )
            when (f.colorInfo?.colorTransfer) {
                C.COLOR_TRANSFER_ST2084 -> StreamHdrMode.HDR10_PQ
                C.COLOR_TRANSFER_HLG -> StreamHdrMode.HLG
                else -> null
            }?.let { out += StreamInfoRow(StreamInfoLabel.HDR, StreamInfoValue.Hdr(it)) }
            bitrateRow(f, throughputTracker)?.let { out += it }
        }
        out += StreamInfoRow(
            StreamInfoLabel.DECODER,
            // What is decoding, not what was asked for: with decoder fallback in play these can differ,
            // and the setting was the only thing this row ever reported.
            tune().lastVideoDecoder?.let { name ->
                StreamInfoValue.Decoder(
                    DecoderKind.NAMED,
                    name = name,
                    hardware = tune().lastVideoDecoderHardware == true,
                    software = tune().lastVideoDecoderHardware == false,
                )
            } ?: StreamInfoValue.Decoder(
                if (hwDecodingEnabled()) DecoderKind.HARDWARE else DecoderKind.SOFTWARE,
                name = "ExoPlayer",
            ),
        )
        p.audioFormat?.let { f ->
            out += StreamInfoRow(
                StreamInfoLabel.AUDIO,
                StreamInfoValue.Audio(
                    codec = f.sampleMimeType?.substringAfterLast('/')?.uppercase(),
                    channelCount = f.channelCount.takeIf { it > 0 },
                    sampleRateHz = f.sampleRate.takeIf { it > 0 },
                ),
            )
        }
        // Which side of the HDMI cable is decoding, and whether the safety net has already fired. This is
        // the only way to verify a surround setup without a receiver that shows its own input format:
        // "passthrough" means the TV/receiver is decoding, "decoded" means OwnTV is and the sink gets PCM.
        out += StreamInfoRow(
            StreamInfoLabel.AUDIO_OUTPUT,
            StreamInfoValue.AudioOutput(
                kind = if (audioWatchdog().passthrough) AudioOutputKind.PASSTHROUGH else AudioOutputKind.DECODED_IN_APP,
                multichannelAllowed = AudioOutputPolicy.allowsMultichannel(surroundMode()),
                fallbackReason = AudioOutputPolicy.latchReason,
            ),
        )
        bufferRow(p, dropsBaseline)?.let { out += it }
        // The settings that shaped the buffer above, as this player was ACTUALLY built with them — the only
        // way to tell "Live latency / Pre-buffer didn't apply" from "it applied and the buffer filled that
        // fast" without a working logcat. Worded as an amount of video, never as a wait: "start after 10s"
        // read as a ten-second countdown and made a working setting look broken.
        builtLoadControl()?.let { lc ->
            val preroll = effectivePrerollSecs()
            out += StreamInfoRow(
                StreamInfoLabel.LIVE_BUFFER,
                StreamInfoValue.LiveBuffer(
                    prerollEnabled = preroll > 0,
                    prerollSeconds = preroll.toDouble(),
                    depthSeconds = lc.minBufferMs / 1000.0,
                    playlistOverride = prerollOverrideSecs() != null,
                ),
            )
        }
        currentUrl()?.let { out += StreamInfoRow(StreamInfoLabel.SOURCE, StreamInfoValue.Source(HttpClient.redactUrl(it))) }
        return out
    }

    /** Recompute the preview's mini chips (aspect · resolution · fps · audio · bitrate) from the active
     *  formats. Bitrate is the declared [Format.bitrate] only — measuring live throughput on every
     *  preview stream drags 4K playback, so the chip stays blank for raw MPEG-TS (the debug overlay
     *  still shows a measured value when opened). */
    fun updateStreamChips() {
        val p = player() ?: run { streamChips().value = emptyList(); videoFps().value = null; return }
        streamChips().value = buildStreamChips(p.videoFormat, p.audioFormat)
        // Publish the frame rate for the auto-frame-rate switcher too (mpv's OwnTVPlayer has its own
        // videoFps flow; this is the ExoPlayer live equivalent). Declared Format.frameRate when the
        // stream carries one, otherwise the measured sample.
        videoFps().value = p.videoFormat?.let { displayFps(it) }?.takeIf { it > 0f }
    }

    fun buildStreamChips(videoFormat: Format?, audioFormat: Format?): List<String> {
        val chips = ArrayList<String>(5)
        videoFormat?.let { f ->
            if (f.width > 0 && f.height > 0) aspectLabel(f.width, f.height)?.let { chips += it }
            qualityLabel(f.width, f.height)?.let { chips += it }
            badgeFps(f)?.let { chips += "${Math.round(it)} FPS" }
            f.bitrate.takeIf { it > 0 }?.let { chips += "%.1f Mbps".format(Locale.ROOT, it / 1_000_000.0) }
        }
        audioFormat?.let { f ->
            (when (f.channelCount) { 1 -> "MONO"; 2 -> "STEREO"; 6 -> "5.1"; 8 -> "7.1"; else -> null })?.let { chips += it }
        }
        return chips
    }

    fun displayFps(f: Format) = f.frameRate.takeIf { it > 0 } ?: fpsSample.lastFps

    /** [displayFps], or the early whole-number rate until that one is measured. For texts only: the display
     *  mode follows [videoFps], which waits for the exact rate. */
    private fun badgeFps(f: Format) = displayFps(f) ?: ptsRate.quickRate()

    fun ensureFpsMeasurement() {
        // Always measured, whatever "Measured stream stats" says: raw MPEG-TS almost never declares
        // Format.frameRate, and that setting starts off on a low-memory TV, so the player's FPS badge never
        // appeared there. The frame timestamps are collected anyway and reading them is cheap and bounded
        // (FPS_GIVE_UP_ATTEMPTS); only the continuous bitrate tracking follows the setting.
        if ((player()?.videoFormat?.frameRate ?: 0f) <= 0f) restartFpsMeasurement()
    }

    /**
     * Dump the shape of the live playlist Media3 is actually working from — the one piece of evidence
     * that separates "the provider won't serve its newest segments" from an app-side URL/identity bug.
     * Read from the in-memory snapshot ([Player.getCurrentManifest]); costs no extra request. Segment
     * hosts are kept (they are the point), paths are truncated and credential-redacted.
     */
    fun logHlsPlaylist(reason: String) {
        if (!LiveDiagnosticsLog.enabled) return
        val p = player() ?: return
        val manifest = p.currentManifest as? androidx.media3.exoplayer.hls.HlsManifest ?: return
        val playlist = manifest.mediaPlaylist
        val base = playlist.baseUri
        val hosts = playlist.segments
            .map { LiveStreamQuirks.hostKey(androidx.media3.common.util.UriUtil.resolveToUri(base, it.url).toString()) }
        val tail = playlist.segments.takeLast(3).mapIndexed { i, seg ->
            val abs = androidx.media3.common.util.UriUtil.resolveToUri(base, seg.url).toString()
            val idx = playlist.mediaSequence + playlist.segments.size - minOf(3, playlist.segments.size) + i
            "$idx@${LiveStreamQuirks.hostKey(abs)}${HttpClient.redactUrl(abs.substringAfter("://").substringAfter('/')).takeLast(28)}"
        }
        hlsShape()?.let { LiveDiagnosticsLog.event("hls_shape $it") }
        LiveDiagnosticsLog.event(
            "hls_playlist ($reason) mediaSeq=${playlist.mediaSequence} segs=${playlist.segments.size} " +
                "targetDurSec=${playlist.targetDurationUs / 1_000_000.0} windowSec=${playlist.durationUs / 1_000_000.0} " +
                "pdt=${playlist.hasProgramDateTime} startOffsetUs=${playlist.startOffsetUs} " +
                "liveOffsetMs=${p.currentLiveOffset.takeUnless { it == C.TIME_UNSET } ?: -1} " +
                "hosts=${hosts.groupingBy { it }.eachCount()} newest=$tail",
        )
    }

    /**
     * How the live HLS presentation is put together, or null if this isn't HLS. Decides whether a stuck
     * open can even *be* a shared-timestamp-adjuster deadlock: that needs a separate audio or subtitle
     * rendition, which loads on its own thread and waits to be aligned with the primary one. A single
     * playlist of muxed audio+video has one loader and cannot deadlock that way, which would point the
     * finger at the renderers (no usable keyframe, a decoder emitting nothing) instead.
     */
    fun hlsShape(): String? = hlsShape(player()?.currentManifest)

    companion object {
        /**
         * The rate to publish now, or null to keep measuring. [exact] comes from the timestamps and wins at
         * once. [counted] is the fallback after [FPS_MAX_ATTEMPTS], because it reads 59.94 as 60 and would
         * switch the display wrongly, and only when two windows in a row agree on a standard rate
         * ([confident]): a stall makes one window read 28 on a 25 fps channel.
         */
        fun settledFps(exact: Float?, counted: Float?, confident: Boolean, attempts: Int): Float? = when {
            exact != null -> exact
            confident && attempts >= FPS_MAX_ATTEMPTS -> counted
            else -> null
        }

        fun mimeName(m: String) = when (m.lowercase()) {
            "hevc" -> "HEVC"; "avc" -> "H.264"; "av01" -> "AV1"; "x-vnd.on2.vp9", "vp9" -> "VP9"
            "mp4v-es" -> "MPEG-4"; "mpeg2" -> "MPEG-2"; else -> m.uppercase()
        }

        fun codecDetail(kind: String, e: Exception): String {
            (e as? android.media.MediaCodec.CodecException)?.let { return "$kind codec: ${it.diagnosticInfo}" }
            return "$kind codec: ${e.message ?: e.javaClass.simpleName}"
        }

        fun aspectLabel(w: Int, h: Int): String? {
            if (w <= 0 || h <= 0) return null
            val r = w.toFloat() / h
            return when {
                r in 1.72f..1.82f -> "16:9"
                r in 1.28f..1.40f -> "4:3"
                r >= 2.15f -> "21:9"
                r in 1.55f..1.66f -> "16:10"
                else -> "%.2f:1".format(Locale.ROOT, r)
            }
        }

        fun qualityLabel(w: Int, h: Int): String? = classifyResolution(w, h)

        fun hlsShape(currentManifest: Any?): String? {
            val manifest = currentManifest as? androidx.media3.exoplayer.hls.HlsManifest ?: return null
            val mv = manifest.multivariantPlaylist
            return "variants=${mv.variants.size} audios=${mv.audios.size} subs=${mv.subtitles.size} " +
                "videos=${mv.videos.size} muxedAudio=${mv.muxedAudioFormat != null} " +
                "muxedCaptions=${mv.muxedCaptionFormats?.size ?: 0} " +
                "discontinuitySeq=${manifest.mediaPlaylist.discontinuitySequence}"
        }
    }
}
