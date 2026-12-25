package tv.own.owntv.player

import java.util.Locale
import java.util.concurrent.Executor
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.player.MpvCodecPolicy.aspectLabel
import tv.own.owntv.player.MpvTimings.MPV_READ_TIMEOUT_MS

internal class MpvStreamInfo(
    private val mpv: () -> MpvCore?,
    private val mpvExecutor: Executor,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val streamChips: MutableStateFlow<List<String>>,
    private val videoRes: StateFlow<String?>,
    private val videoFps: StateFlow<Float?>,
    private val directRender: StateFlow<Boolean>,
    private val exoActive: () -> Boolean,
    private val exoCurrentFps: () -> Float?,
    private val exoCurrentBitrateMbps: () -> Double?,
    private val exoStreamInfo: () -> List<StreamInfoRow>,
    private val currentUrl: () -> String?,
    private val isLiveContent: () -> Boolean,
    private val prerollOverrideSecs: () -> Int?,
    private val multichannelAllowed: () -> Boolean,
) {
    /**
     * The renderer's measured output rate right now, or null if it can't be trusted — the core is gone,
     * playback is paused/seeking (both distort the measurement), or mpv has no estimate yet.
     */
    suspend fun readVfFps(): Float? = readOnMpv { m ->
        val usable = m.getPropertyString("pause") != "yes" && m.getPropertyString("seeking") != "yes"
        if (usable) m.getPropertyString("estimated-vf-fps")?.toFloatOrNull() else null
    }?.takeIf { it > 1f }

    /**
     * Read from libmpv on [mpvExecutor] and suspend for the answer, instead of blocking the caller's
     * thread across the JNI call.
     *
     * Null when the core is gone, the read threw, or it did not come back promptly — a statistic is
     * never worth a stalled UI, and every caller here has a sane "unknown" rendering.
     */
    suspend fun <T> readOnMpv(block: (MpvCore) -> T): T? {
        val m = mpv() ?: return null
        val out = kotlinx.coroutines.CompletableDeferred<T?>()
        mpvExecutor.execute { out.complete(if (mpv() === m) runCatching { block(m) }.getOrNull() else null) }
        return kotlinx.coroutines.withTimeoutOrNull(MPV_READ_TIMEOUT_MS) { out.await() }
    }

    /** One property, read off the caller's thread. See [readOnMpv]. */
    suspend fun readProperty(name: String): String? = readOnMpv { it.getPropertyString(name) }

    fun updateStreamChips() {
        val currentLoad = load()
        val w = currentLoad.currentWidthPx; val h = currentLoad.currentHeightPx
        if (w <= 0 || h <= 0) { streamChips.value = emptyList(); return }
        val base = ArrayList<String>(5)
        // The shape as Fit draws it ([displayAspect]), so the chip and the picture never disagree.
        val shown = currentLoad.displayWidthPx > 0 && currentLoad.displayHeightPx > 0
        (if (shown) aspectLabel(currentLoad.displayWidthPx, currentLoad.displayHeightPx) else aspectLabel(w, h))?.let { base += it }
        videoRes.value?.let { base += it }
        val knownFps = videoFps.value
        val m = mpv()
        // mpv stays alive (just stopped/surfaceless) during a handoff, so check exoActive, not m == null.
        if (exoActive() || m == null) {
            (knownFps ?: exoCurrentFps())?.let { if (it > 0) base += "${Math.round(it)} FPS" }
            exoCurrentBitrateMbps()?.let { base += "%.1f Mbps".format(Locale.ROOT, it) }
            streamChips.value = base
            return
        }
        // Synchronous libmpv reads can block for seconds while the core is stuck in a stalling network
        // read (same reason all writes go through mpvExecutor) — never issue them from the UI thread.
        // runCatching also covers a rejected execute() after release() shut the executor down.
        runCatching {
            mpvExecutor.execute {
                if (mpv() !== m) return@execute
                val chips = ArrayList<String>(5).apply { addAll(base) }
                runCatching {
                    (knownFps ?: m.getPropertyString("container-fps")?.toFloatOrNull())
                        ?.let { if (it > 0) chips += "${Math.round(it)} FPS" }
                    m.getPropertyString("video-bitrate")?.toLongOrNull()
                        ?.let { if (it > 0) chips += "%.1f Mbps".format(Locale.ROOT, it / 1_000_000.0) }
                    when (m.getPropertyInt("audio-params/channel-count")) {
                        1 -> "MONO"; 2 -> "STEREO"; 6 -> "5.1"; 8 -> "7.1"; else -> null
                    }?.let { chips += it }
                }
                streamChips.value = chips
            }
        }
    }

    /** Technical readout for the stream-info overlay, read live from whichever engine owns playback —
     *  mpv (libmpv get_property is thread-safe) or ExoPlayer (image-sub handoff / engine fallback /
     *  ExoPlayer-preferred; the overlay polls from composition, i.e. the main thread Exo requires). */
    suspend fun streamInfo(): List<StreamInfoRow> {
        if (exoActive()) {
            val currentItem = item()
            val mode = when {
                currentItem.exoPrimaryThisItem -> StreamEngineMode.PREFERRED
                currentItem.exoVodFallback -> StreamEngineMode.FALLBACK
                else -> StreamEngineMode.IMAGE_SUBTITLE_HANDOFF
            }
            val out = ArrayList<StreamInfoRow>()
            out += StreamInfoRow(StreamInfoLabel.ENGINE, StreamInfoValue.Engine(StreamEngine.EXOPLAYER, mode))
            out += exoStreamInfo()
            currentUrl()?.let { out += StreamInfoRow(StreamInfoLabel.SOURCE, StreamInfoValue.Source(HttpClient.redactUrl(it))) }
            return out
        }
        return readOnMpv { mpvStreamInfo(it) } ?: emptyList()
    }

    /** The mpv half of [streamInfo]: ~25 property reads, which is why it runs on [mpvExecutor] and never
     *  on the caller's thread (the overlay polls this once a second from composition). */
    fun mpvStreamInfo(m: MpvCore): List<StreamInfoRow> {
        val currentLoad = load()
        fun str(p: String) = m.getPropertyString(p)?.takeIf { it.isNotBlank() }
        val out = ArrayList<StreamInfoRow>()
        out += StreamInfoRow(StreamInfoLabel.ENGINE, StreamInfoValue.Engine(StreamEngine.MPV))
        (str("file-format") ?: str("demuxer"))?.lowercase()?.let { d ->
            // FFmpeg's own name for a film is `mov,mp4,m4a,3gp,3g2,mj2`, which is true but unreadable
            // and disagrees with what ExoPlayer shows for the same file. Recognised containers go
            // through the shared vocabulary; anything else keeps the raw name, which beats a gap.
            val fmt = StreamFormatLabels.ofContainerName(d) ?: d.uppercase()
            out += StreamInfoRow(StreamInfoLabel.FORMAT, StreamInfoValue.Format(fmt))
        }
        // Video
        val vw = m.getPropertyInt("video-params/w") ?: m.getPropertyInt("width")
        val vh = m.getPropertyInt("video-params/h") ?: m.getPropertyInt("height")
        val pix = str("video-params/pixelformat").orEmpty()
        val depth = when { "10" in pix -> 10; "12" in pix -> 12; pix.isNotEmpty() -> 8; else -> null }
        if (currentLoad.currentVideoCodec != null || str("video-codec") != null || vw != null || vh != null || str("container-fps") != null) {
            out += StreamInfoRow(
                StreamInfoLabel.VIDEO,
                StreamInfoValue.Video(
                    codec = currentLoad.currentVideoCodec ?: str("video-codec"),
                    width = vw?.takeIf { it > 0 },
                    height = vh?.takeIf { it > 0 },
                    fps = str("container-fps")?.toDoubleOrNull(),
                    bitDepth = depth,
                ),
            )
        }
        when (str("video-params/gamma")?.lowercase()) {
            "pq" -> StreamHdrMode.HDR10_PQ
            "hlg" -> StreamHdrMode.HLG
            null -> null
            else -> StreamHdrMode.SDR
        }?.let { out += StreamInfoRow(StreamInfoLabel.HDR, StreamInfoValue.Hdr(it)) }
        // Interlacing: from the last decoded frame's flag. On the direct path frames never pass through
        // mpv, so the flag is often unknown there — then no row rather than a guess.
        when (str("video-frame-info/interlaced")) {
            "no" -> InterlaceState.PROGRESSIVE
            "yes" -> when {
                directRender.value -> InterlaceState.DEINTERLACED_BY_DEVICE
                str("deinterlace-active") == "yes" -> InterlaceState.DEINTERLACED_BY_PLAYER
                else -> InterlaceState.NOT_DEINTERLACED
            }
            else -> null
        }?.let { out += StreamInfoRow(StreamInfoLabel.INTERLACING, StreamInfoValue.Interlacing(it)) }
        str("video-bitrate")?.toLongOrNull()?.takeIf { it > 0 }?.let {
            out += StreamInfoRow(StreamInfoLabel.BITRATE, StreamInfoValue.Bitrate(it))
        }
        val hw = str("hwdec-current")
        out += StreamInfoRow(
            StreamInfoLabel.DECODER,
            if (hw != null && hw != "no") {
                StreamInfoValue.Decoder(DecoderKind.NAMED, name = hw, direct = directRender.value, hardware = true)
            } else {
                StreamInfoValue.Decoder(
                    kind = DecoderKind.SOFTWARE,
                    direct = false,
                    gpu = !directRender.value,
                )
            },
        )
        val channelCount = m.getPropertyInt("audio-params/channel-count")
        val sampleRate = m.getPropertyInt("audio-params/samplerate")
        val audioBitrate = str("audio-bitrate")?.toLongOrNull()?.takeIf { it > 0 }
        if (str("audio-codec-name") != null || channelCount != null || sampleRate != null || audioBitrate != null) {
            out += StreamInfoRow(
                StreamInfoLabel.AUDIO,
                StreamInfoValue.Audio(
                    codec = str("audio-codec-name")?.uppercase(),
                    channelCount = channelCount,
                    sampleRateHz = sampleRate,
                    bitsPerSecond = audioBitrate,
                ),
            )
        }
        val buffered = str("demuxer-cache-duration")?.toDoubleOrNull()?.let { (it * 1000).toLong() }
        val drops = str("frame-drop-count")?.toLongOrNull()
        if (buffered != null || drops != null) {
            out += StreamInfoRow(StreamInfoLabel.BUFFER, StreamInfoValue.Buffer(buffered, drops))
        }
        // What actually left the device, versus what the file contains. mpv never bitstreams (see
        // audio-channels), so the interesting part is the layout the sink accepted and whether the
        // session's stereo safety net has already fired.
        out += StreamInfoRow(
            StreamInfoLabel.AUDIO_OUTPUT,
            StreamInfoValue.AudioOutput(
                kind = AudioOutputKind.PCM,
                channelCount = m.getPropertyInt("audio-out-params/channel-count"),
                multichannelAllowed = multichannelAllowed(),
                fallbackReason = AudioOutputPolicy.latchReason,
            ),
        )
        // What the live buffering settings resolved to for THIS stream, read back from mpv itself — proof
        // that "Pre-buffer" reached the engine, independent of Logcat. Worded as an amount of video, never
        // as a wait — "start after 10s" read as a countdown and made a working setting look broken.
        if (isLiveContent()) {
            out += StreamInfoRow(
                StreamInfoLabel.LIVE_BUFFER,
                StreamInfoValue.LiveBuffer(
                    prerollEnabled = str("cache-pause-initial") == "yes",
                    prerollSeconds = str("cache-pause-wait")?.toDoubleOrNull(),
                    readaheadSeconds = str("demuxer-readahead-secs")?.toDoubleOrNull(),
                    playlistOverride = prerollOverrideSecs() != null,
                ),
            )
        }
        currentUrl()?.let { out += StreamInfoRow(StreamInfoLabel.SOURCE, StreamInfoValue.Source(HttpClient.redactUrl(it))) }
        return out
    }

    companion object {
        /**
         * The selected video track's `demux-fps`, or null when there isn't one.
         *
         * Diagnostic only — do NOT reach for this as "the honest frame rate". It was added to test exactly
         * that idea, and the test failed.
         *
         * The chip can disagree with reality: measured on a TCL TV against beIN Sports 1, mpv reported 60
         * while the hardware decoder was rendering a steady 50/s and ExoPlayer measured 50 with zero dropped
         * frames. The hope was that `container-fps` (ffmpeg's declared/guessed `r_frame_rate`) was the liar
         * and that `demux-fps`, averaged from the packets' own timestamps, would give the true 50. It does
         * not: on that stream all three of `container-fps`, `demux-fps` and `estimated-vf-fps` read 60.0.
         * The provider's re-mux stamps the TS at a 60 rate while carrying 50 frames, so every piece of
         * metadata agrees and is wrong together.
         *
         * There is therefore no trustworthy mpv-side frame rate under `vo=mediacodec_embed`: the only thing
         * that can count frames reaching the screen is MediaCodec, which ExoPlayer exposes (see [FpsSample])
         * and libmpv keeps to itself. Logging all three is what makes the next case like this recognisable
         * in one line instead of an evening.
         *
         * Synchronous mpv read — only call off the main thread.
         */
        fun videoDemuxFps(m: MpvCore): Float? {
            val count = m.getPropertyInt("track-list/count") ?: 0
            for (i in 0 until count) {
                if (m.getPropertyString("track-list/$i/type") != "video") continue
                if (m.getPropertyBoolean("track-list/$i/selected") != true) continue
                return m.getPropertyString("track-list/$i/demux-fps")?.toFloatOrNull()?.takeIf { it > 1f }
            }
            return null
        }
    }
}
