package tv.own.owntv.player

import android.content.Context
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.player.MpvCodecPolicy.hwdecCovers
import tv.own.owntv.player.MpvStreamInfo.Companion.videoDemuxFps
import tv.own.owntv.player.MpvTimings.DECODE_CHECK_MS
import tv.own.owntv.player.MpvTimings.FRAME_COUNTERS_EVERY_MS
import tv.own.owntv.player.MpvTimings.LIVE_FPS_PROBE_EVERY_MS
import tv.own.owntv.player.MpvTimings.LIVE_FPS_PROBE_MS
import tv.own.owntv.player.MpvTimings.LIVE_FPS_PROBE_TRIES
import tv.own.owntv.player.MpvTimings.SURROUND_CHECK_MS
import tv.own.owntv.player.MpvTimings.SURROUND_SILENCE_CHECK_MS

internal class MpvPostOpenChecks(
    private val context: Context,
    private val scope: CoroutineScope,
    private val settingsBinder: MpvSettingsBinder,
    private val mpvStreamInfo: MpvStreamInfo,
    private val toastRenderer: PlayerToastRenderer,
    private val directRender: StateFlow<Boolean>,
    private val isPlaying: MutableStateFlow<Boolean>,
    private val position: StateFlow<Long>,
    private val buffering: MutableStateFlow<Boolean>,
    private val error: MutableStateFlow<PlaybackFailure?>,
    private val videoFps: MutableStateFlow<Float?>,
    private val isLiveContent: () -> Boolean,
    private val currentUrl: () -> String?,
    private val loadGeneration: () -> Int,
    private val bumpLoadGeneration: () -> Unit,
    private val load: () -> LoadState,
    private val item: () -> ItemState,
    private val exoActive: () -> Boolean,
    private val videoChainFailed: () -> CompletableDeferred<Unit>,
    private val mpvLoadCount: () -> Int,
    private val usedFreshSurface: () -> Boolean,
    private val currentMetaSnapshot: () -> MediaMeta,
    private val androidDisplayHz: () -> String,
    private val resolutionLabel: (Int, Int) -> String?,
    private val hardwareCannotDecodeCurrent: () -> Boolean,
    private val tryArchiveSoftwareRescue: (String) -> Boolean,
    private val trySoftwareRescue: (String) -> Boolean,
    private val tryDecodeRescue: (String) -> Boolean,
    private val fallbackToExoVod: (PlaybackFailure, Boolean) -> Boolean,
    private val vodErrorMessage: (PlaybackFailure) -> PlaybackFailure,
    private val maxRetries: () -> Int,
    private val backoffMs: (Int) -> Long,
    private val toast: (String) -> Unit,
    private val cancelErrorCheck: () -> Unit,
    private val clearPendingUrl: () -> Unit,
    private val resetConsecutiveHardResets: () -> Unit,
    private val loadUrl: (
        url: String,
        meta: MediaMeta,
        isLive: Boolean,
        startPositionMs: Long,
        resetRetries: Boolean,
    ) -> Unit,
    private val mpvAsync: (MpvCore.() -> Unit) -> Unit,
    private val stopWithStopClassification: MpvCore.(String) -> Unit,
) {
    fun startAll() {
        startSurroundCheck()
        startLiveFpsProbe()
        startFrameCounterLog()
        startDecodeCheck()
    }

    /**
     * Abort playback when a >1080p video lands on the SOFTWARE decoder (hwdec-current == "no"):
     * TV CPUs can't sustain it — it stutters for a few seconds, then the memory/thermal pressure
     * gets the whole app killed. ≤1080p software decoding stays allowed (viable, and the rescue
     * path for streams the hardware decoder mangles), and so is any height once the user has allowed
     * software decoding above 1080p for a device with the CPU for it.
     */
    fun enforceDecodeGuard() {
        val currentLoad = load()
        if (currentLoad.decodeGuardTripped || settingsBinder.softwareAbove1080p) return
        val hw = currentLoad.currentHwdec ?: return
        val h = currentLoad.currentHeightPx
        if (h <= 1080 || (hw != "no" && hw.isNotEmpty())) return
        android.util.Log.w(OwnTVPlayer.TAG, "Decode guard TRIPPED: ${h}px on software decoder")
        currentLoad.decodeGuardTripped = true
        val res = resolutionLabel(h, currentLoad.currentWidthPx) ?: "${h}p"
        val msg: PlaybackFailure = if (settingsBinder.hwDecoding) {
            PlaybackFailure.HardwareFallback(res)
        } else {
            PlaybackFailure.HardwareDisabled(res)
        }
        // A VOD that mpv can only software-decode may still hardware-decode on ExoPlayer's MediaCodec
        // path (different codec selection/negotiation) — retry it there before giving up. The fallback
        // stops mpv itself; if Exo also lands without hardware decode it fails → combined error.
        if (!isLiveContent() && fallbackToExoVod(msg, false)) return
        // Halt decoding but KEEP currentUrl so the HUD's Retry works (e.g. after the user flips the
        // hardware-decoding setting, which applies live).
        bumpLoadGeneration()
        currentLoad.expectingPlayback = false
        cancelErrorCheck()
        clearPendingUrl()
        mpvAsync { stopWithStopClassification("decodeGuard") }
        scope.launch {
            isPlaying.value = false
            buffering.value = false
            error.value = vodErrorMessage(msg)
        }
    }

    // Surround-output failsafe: some sinks claim multichannel PCM support but mis-play it —
    // the audio drains ~2× fast, so mpv's audio-master clock (and the video) runs ~2× and the
    // sound is silent. mpv sees the output as fine (audio-params == audio-out-params, avsync ≈ 0),
    // so the only tell is the video running away: estimated-vf-fps ≈ 2× the file's container-fps.
    // Checked in the 5–15 s window (past the start-up burst, before long drift) and skipped while
    // seeking (a seek bursts frames to catch up and would false-trip). On a hit, latch surround off
    // for the session and reload this item in stereo.
    fun startSurroundCheck() {
        val sgen = loadGeneration()
        scope.launch {
            delay(SURROUND_CHECK_MS)
            if (sgen != loadGeneration() || !settingsBinder.multichannelAllowed()) return@launch
            // Two independent tells, because the two ways an output fails look nothing alike:
            //
            //  1. RUNAWAY — the sink drains multichannel PCM ~2× fast, so mpv's audio-master
            //     clock (and with it the video) runs away while the room stays silent.
            //     estimated-vf-fps ≈ 2× container-fps is the only visible symptom. Skipped
            //     while seeking (a seek bursts frames to catch up and would false-trip), and
            //     skipped entirely when container-fps is unknown — common on live TS, and a
            //     guess there would be a false positive on a perfectly good channel.
            //
            //  2. SILENCE — the sink accepts the format and simply never plays it. The clock
            //     keeps time (mpv falls back to the video clock), so nothing is "wrong" except
            //     that audio-pts is frozen while time-pos advances. This is the live failure
            //     the runaway check cannot see, and the one reported as "picture, no sound".
            val baseline = CompletableDeferred<Pair<Double?, Double?>>()
            mpvAsync {
                baseline.complete(
                    getPropertyString("audio-pts")?.toDoubleOrNull() to
                        getPropertyString("time-pos")?.toDoubleOrNull(),
                )
            }
            val (startAudioPts, startTimePos) =
                withTimeoutOrNull(1_000) { baseline.await() } ?: (null to null)
            delay(SURROUND_SILENCE_CHECK_MS)
            if (sgen != loadGeneration() || !settingsBinder.multichannelAllowed()) return@launch
            mpvAsync {
                if (getPropertyString("seeking") == "yes") return@mpvAsync // catching up — not a real runaway
                if (getPropertyString("pause") == "yes") return@mpvAsync    // paused audio is not stalled audio
                val cfps = getPropertyString("container-fps")?.toDoubleOrNull() ?: 0.0
                val vfps = getPropertyString("estimated-vf-fps")?.toDoubleOrNull() ?: 0.0
                val runaway = SurroundRunaway.factor(cfps, vfps, getPropertyString("deinterlace-active") == "yes")

                val nowAudioPts = getPropertyString("audio-pts")?.toDoubleOrNull()
                val nowTimePos = getPropertyString("time-pos")?.toDoubleOrNull()
                // Only meaningful when an audio track is actually selected and the clock moved.
                val hasAudio = getPropertyString("aid").let { it != null && it != "no" && it != "false" }
                val videoMoved = startTimePos != null && nowTimePos != null &&
                    nowTimePos - startTimePos > SURROUND_SILENCE_CHECK_MS / 2000.0
                val audioFrozen = hasAudio && videoMoved && startAudioPts != null &&
                    nowAudioPts != null && kotlin.math.abs(nowAudioPts - startAudioPts) < 0.25

                val reason = when {
                    runaway != null -> "audio drained ${"%.1f".format(runaway)}× too fast"
                    audioFrozen -> "audio output produced no sound"
                    else -> return@mpvAsync
                }
                android.util.Log.w(OwnTVPlayer.TAG, "surround failsafe: $reason (est-vf-fps=$vfps container-fps=$cfps) — falling back to stereo")
                AudioOutputPolicy.latchStereo("mpv: $reason")
                PlaybackErrorLog.event(context, "mpv", isLiveContent(), PlayerFailureReason.STEREO_FALLBACK, reason)
                with(settingsBinder) { applyAudioChannels() } // latched → stereo (the 16-bit pin stays — see the surround observer)
                setPropertyString("audio-samplerate", "0")
                toast(toastRenderer.render(PlaybackFailure.Surround))
                // Back on the main thread: loadUrl replaces state that only that thread may touch.
                scope.launch {
                    val stereoUrl = currentUrl()
                    if (sgen == loadGeneration() && stereoUrl != null) {
                        loadUrl(stereoUrl, currentMetaSnapshot(), isLiveContent(), position.value, false)
                    }
                }
            }
        }
    }

    // Frame rate for a stream that never declares one. Live MPEG-TS usually has no
    // `container-fps`, which is the ONLY thing that feeds [_videoFps] — so on mpv live the
    // fps stayed null, AutoFrameRateEffect got null, and Auto frame rate silently did
    // nothing on exactly the content it exists for (25fps broadcast on a 60Hz panel).
    // Measure it instead: once playback has settled, sample the renderer's own rate and
    // publish it when two samples in a row agree on a broadcast rate ([MeasuredFps]). A few
    // tries, because a reading can be missing early on (mpv's direct path needs a run of
    // frames before it has one) and giving up on the first empty one left the rate unset.
    // Only when something consumes the result: Auto frame rate (the display-mode switch) or
    // the measured-stats escape hatch (the fps chip). With both off nobody reads _videoFps,
    // and the probe was still waking the mpv worker three times per open for nothing.
    fun startLiveFpsProbe() {
        if ((if (isLiveContent()) settingsBinder.autoFrameRateLive else settingsBinder.autoFrameRateFilms) || settingsBinder.measuredStreamStats) {
            val fgen = loadGeneration()
            scope.launch {
                delay(LIVE_FPS_PROBE_MS)
                var previous: Float? = null
                repeat(LIVE_FPS_PROBE_TRIES) { attempt ->
                    if (attempt > 0) delay(LIVE_FPS_PROBE_EVERY_MS)
                    if (fgen != loadGeneration() || videoFps.value != null) return@launch
                    val current = mpvStreamInfo.readVfFps()
                    val snapped = MeasuredFps.settle(previous, current)
                    if (snapped != null) {
                        android.util.Log.i(OwnTVPlayer.TAG, "measured fps: est-vf-fps=$current -> ${snapped}fps (no container-fps)")
                        videoFps.value = snapped
                        mpvStreamInfo.updateStreamChips()
                        return@launch
                    }
                    previous = current
                }
            }
        }
    }

    // mpv's frame counters reached Logcat once per load, so a judder report exported from the
    // app carried no mpv evidence at all. With Detailed logging on they go into the diagnostics
    // ring every 10 s for as long as this load plays.
    fun startFrameCounterLog() {
        if (LiveDiagnosticsLog.enabled) {
            val cgen = loadGeneration()
            scope.launch {
                while (true) {
                    delay(FRAME_COUNTERS_EVERY_MS)
                    if (cgen != loadGeneration() || exoActive()) return@launch
                    val line = mpvStreamInfo.readOnMpv { m ->
                        "mpv frames: est-vf-fps=${m.getPropertyString("estimated-vf-fps")} " +
                            "drops=${m.getPropertyString("frame-drop-count")} " +
                            "decoder-drops=${m.getPropertyString("decoder-frame-drop-count")} " +
                            "mistimed=${m.getPropertyString("mistimed-frame-count")} " +
                            "vo-delayed=${m.getPropertyString("vo-delayed-frame-count")} " +
                            "cache=${m.getPropertyString("demuxer-cache-duration")}s"
                    } ?: continue
                    LiveDiagnosticsLog.event(line)
                }
            }
        }
    }

    // Decode watchdog, polled: the decoder is chosen a few seconds AFTER the file loads,
    // so read it directly once it has settled (the observed event also runs enforceDecodeGuard).
    fun startDecodeCheck() {
        val gen = loadGeneration()
        val chainFailed = videoChainFailed()
        scope.launch {
            withTimeoutOrNull(DECODE_CHECK_MS) { chainFailed.await() }
            if (gen != loadGeneration()) return@launch
            mpvAsync {
                val currentLoad = load()
                val currentItem = item()
                val hw = getPropertyString("hwdec-current") ?: ""
                val h = getPropertyInt("height") ?: 0
                android.util.Log.i(OwnTVPlayer.TAG, "decode check: hwdec-current='$hw' height=${h}px direct=${directRender.value}")
                val codec = getPropertyString("video-codec")
                val w = getPropertyInt("width") ?: 0
                val fps = getPropertyString("container-fps")
                val vo = getPropertyString("vo")
                LiveDiagnosticsLog.event(
                    "mpv decode check: hwdec-current='$hw' codec=$codec size=${w}x$h fps=$fps vo=$vo " +
                        "direct=${directRender.value} archive=${currentItem.archiveThisItem}",
                )
                // Diagnostics for "video plays like a slideshow": is mpv dropping frames (timing),
                // is the decoder dropping (too slow), or is the network cache underrunning?
                android.util.Log.i(
                    OwnTVPlayer.TAG,
                    "playback stats: container-fps=${getPropertyString("container-fps")} " +
                        "demux-fps=${videoDemuxFps(this)} " +
                        "est-vf-fps=${getPropertyString("estimated-vf-fps")} " +
                        "frame-drops=${getPropertyString("frame-drop-count")} " +
                        "decoder-drops=${getPropertyString("decoder-frame-drop-count")} " +
                        "cache=${getPropertyString("demuxer-cache-duration")}s " +
                        "paused-for-cache=${getPropertyString("paused-for-cache")} " +
                        "video-bitrate=${getPropertyString("video-bitrate")}",
                )
                // Display-timing readout. The mpv core is REUSED across channels while
                // FrameRateController switches the panel's refresh rate underneath it (60↔30Hz),
                // so a stale display-fps belief here would explain judder that only appears from
                // the SECOND mpv load onward. Compared against what Android reports right now.
                android.util.Log.i(
                    OwnTVPlayer.TAG,
                    "display timing: mpv display-fps=${getPropertyString("display-fps")} " +
                        "estimated-display-fps=${getPropertyString("estimated-display-fps")} " +
                        "vsync-jitter=${getPropertyString("vsync-jitter")} " +
                        "video-sync=${getPropertyString("video-sync")} " +
                        "vo=${getPropertyString("vo")} " +
                        "mistimed=${getPropertyString("mistimed-frame-count")} " +
                        "vo-delayed=${getPropertyString("vo-delayed-frame-count")} " +
                        "android-display=${androidDisplayHz()} " +
                        "load#=${mpvLoadCount()} freshSurface=${usedFreshSurface()}",
                )
                // The direct surface can only display hardware frames. If the direct decoder
                // didn't engage (cold-boot decoder-busy, etc.), retry direct a few times (it
                // usually frees within seconds), then fall back to software decode, then error.
                if (directRender.value && (hw.isEmpty() || hw == "no")) {
                    val pos = if (isLiveContent()) 0L else position.value
                    // If the codec list says no hardware decoder covers this codec at this size,
                    // retrying the direct path is guaranteed to fail again — go straight to the
                    // rescue ladder and say so, instead of burning retries on a known-no.
                    // A catch-up archive skips the retry ladder: the hardware decoder not engaging
                    // on a mid-GOP stream repeats identically on every retry.
                    if (tryArchiveSoftwareRescue("direct decoder never engaged on archive")) return@mpvAsync
                    // A codec mpv is not allowed to hardware-decode (outside HWDEC_CODECS) fails the
                    // direct path identically on every retry, and the copy rung is hardware too —
                    // straight to software.
                    if (hwdecCovers(currentLoad.currentVideoCodec) == false &&
                        trySoftwareRescue("${currentLoad.currentVideoCodec} is outside hwdec-codecs")
                    ) return@mpvAsync
                    if (hardwareCannotDecodeCurrent() &&
                        tryDecodeRescue("hardware can't decode ${currentLoad.currentVideoCodec} at ${currentLoad.currentWidthPx}x${currentLoad.currentHeightPx}")
                    ) {
                        val resolution = resolutionLabel(currentLoad.currentHeightPx, currentLoad.currentWidthPx) ?: "${currentLoad.currentWidthPx}x${currentLoad.currentHeightPx}"
                        toast(toastRenderer.render(PlaybackFailure.HardwareFallback(resolution)))
                        return@mpvAsync
                    }
                    if (currentItem.autoRetries < maxRetries()) {
                        currentItem.autoRetries++
                        // The trimmed fast-zap probe is only for the FIRST attempt. If the hardware
                        // decoder failed to engage, the probe may have under-read this stream's
                        // config (e.g. a 4K HEVC/HDR channel needs more than 1 MB to get its VPS/SPS
                        // + HDR metadata, or MediaCodec errors 0x80001000) — so re-probe in FULL.
                        currentItem.forceFullProbe = true
                        android.util.Log.w(OwnTVPlayer.TAG, "direct failed — retry ${currentItem.autoRetries}/${maxRetries()} (full probe)")
                        buffering.value = true
                        scope.launch {
                            delay(backoffMs(currentItem.autoRetries))
                            if (gen == loadGeneration()) loadUrl(currentUrl() ?: return@launch, currentMetaSnapshot(), isLiveContent(), pos, false)
                        }
                    } else if (tryDecodeRescue("direct failed after retries")) {
                        // The shared ladder picks the rung: the copy rescue between direct and
                        // software — still hardware decoding, GL compositing, and with no
                        // resolution gate the ONLY rescue a 4K file the direct path can't open ever
                        // gets — then pure software decode for weak decoders that mangle the stream.
                        // Both are skipped on emulators (translated GL crashes) and software above
                        // 1080p (it can't sustain it — the guard would trip; a clean error is better).
                    } else {
                        android.util.Log.w(OwnTVPlayer.TAG, "direct failed — retries exhausted, showing error")
                        scope.launch { buffering.value = false; error.value = PlaybackFailure.DecoderBusy }
                    }
                    return@mpvAsync
                }
                currentLoad.currentHwdec = hw.ifEmpty { null }
                if (h > 0) {
                    currentLoad.currentHeightPx = h
                    // A frame decoded on mpv is as much proof the core is healthy as one decoded on
                    // ExoPlayer, which is the only place this counter was ever cleared. Left
                    // uncleared, three resets spread across an evening's zapping eventually tripped
                    // the thrash guard on a channel that was playing perfectly.
                    resetConsecutiveHardResets()
                }
                enforceDecodeGuard()
            }
        }
    }
}
