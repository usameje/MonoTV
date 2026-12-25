package tv.own.owntv.player

import android.content.Context
import android.os.Handler
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.player.LivePreviewPolicies.FLAP_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.FLAP_MIN_PROGRESS_MS
import tv.own.owntv.player.LivePreviewPolicies.FLAP_WINDOW_MS
import tv.own.owntv.player.LivePreviewPolicies.FREEZE_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.FROZEN_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.HEALTHY_MS
import tv.own.owntv.player.LivePreviewPolicies.HEALTH_LOG_EVERY
import tv.own.owntv.player.LivePreviewPolicies.NO_VIDEO_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.OPEN_STUCK_POLLS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_MIN_GROWTH_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_OPEN_GRACE_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_POLL_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_STUCK_POLLS
import tv.own.owntv.player.LivePreviewPolicies.PROGRESS_CHECK_MS
import tv.own.owntv.player.LivePreviewPolicies.STALL_MS

@UnstableApi
internal class LiveHealthWatchdogs(
    private val context: Context,
    private val connectivity: ConnectivityObserver,
    private val settingsScope: () -> CoroutineScope,
    private val player: () -> ExoPlayer?,
    private val mainHandler: () -> Handler,
    private val currentUrl: () -> String?,
    private val currentMeta: () -> MutableStateFlow<MediaMeta>,
    private val currentTune: () -> TuneState,
    private val state: () -> MutableStateFlow<LivePreviewEngine.State>,
    private val buffering: () -> MutableStateFlow<Boolean>,
    private val error: () -> MutableStateFlow<PlaybackFailure?>,
    private val errorInfo: () -> MutableStateFlow<ErrorInfo?>,
    private val stalledSinceMs: () -> MutableStateFlow<Long?>,
    private val audioOnly: () -> MutableStateFlow<Boolean>,
    private val noVideoDetected: () -> MutableStateFlow<Boolean>,
    private val smoothnessHint: () -> MutableStateFlow<Boolean>,
    private val startBuffer: LiveStartBuffer,
    private val pulse: () -> PlayerPulse,
    private val liveStreamInfo: () -> LiveStreamInfo,
    private val settingsAndAudio: () -> LiveSettingsAndAudio,
    private val onReconnect: (reason: String, immediate: Boolean) -> Unit,
    private val onFailLoad: (reason: String) -> Unit,
    private val onRebuildDecoderAndRetry: (why: String) -> Unit,
    private val onRebuildDecoderAndSurface: () -> Unit,
) {
    /**
     * Watches this engine's audio output for "accepted the format then played silence" and for a sink
     * that keeps underrunning. Polled from [progressWatchdog] — the tick that already runs whenever a
     * channel is up — so it adds no timer and cannot outlive the engine.
     */
    val audioWatchdog = AudioWatchdog()

    /** "Dropping more frames than it shows", also polled from [progressWatchdog]. */
    private val dropWatch = FrameDropWatch()
    private val smoothWatch = SmoothnessWatch()

    /** rendererIndex -> (C.TrackType, ready). Written from analytics callbacks, read by [rendererReadiness]. */
    private val rendererReady = java.util.concurrent.ConcurrentHashMap<Int, Pair<Int, Boolean>>()

    fun onRendererReadyChanged(rendererIndex: Int, rendererTrackType: Int, isRendererReady: Boolean) {
        rendererReady[rendererIndex] = rendererTrackType to isRendererReady
    }

    /** A one-line "video=false audio=true" summary of [rendererReady], for the stuck-open diagnostics. */
    private fun rendererReadiness(): String {
        if (rendererReady.isEmpty()) return "renderers=unreported"
        return rendererReady.entries.sortedBy { it.key }.joinToString(" ") { (_, v) ->
            val name = when (v.first) {
                C.TRACK_TYPE_VIDEO -> "video"; C.TRACK_TYPE_AUDIO -> "audio"; C.TRACK_TYPE_TEXT -> "text"
                else -> "type${v.first}"
            }
            "$name=${v.second}"
        }
    }

    /** Whether a video renderer is ready, from [rendererReady]; null when none has reported. */
    private fun videoRendererReady(): Boolean? {
        val video = rendererReady.values.filter { it.first == C.TRACK_TYPE_VIDEO }
        return if (video.isEmpty()) null else video.any { it.second }
    }

    private val stallWatchdog = Runnable { onReconnect("buffering stalled", false) }

    // A STATE_READY on its own is not recovery — a feed that flaps READY→stall→READY every few seconds
    // used to zero tune.retryCount on each blip, so the ladder never advanced and never gave up. The count is
    // only cleared once playback has held for [HEALTHY_MS]; any reconnect cancels this.
    private val healthyReset = Runnable {
        val tune = currentTune()
        if (tune.retryCount > 0) LiveDiagnosticsLog.event("playback healthy for ${HEALTHY_MS}ms — reconnect ladder reset")
        tune.retryCount = 0
        tune.failingSinceMs = 0L
        tune.contentFailures = 0
        tune.frozenHits = 0
    }

    // Auto-resume after the ladder is spent. The ladder covers ~2 minutes of blind retrying, which is as
    // far as guessing usefully goes — a longer ladder would only make a genuinely dead provider take
    // longer to report. Past that we stop guessing and wait to be told: when the network comes back,
    // resume the channel we were parked on. An outage of any length then recovers by itself, while a
    // provider outage (network never dropped, so nothing fires here) still surfaces its error.
    // "Network dropped" includes an outage beyond the local link: with the cable in but the uplink gone,
    // Android's own validation fails after ~90s (measured) and passes again when the uplink returns, so a
    // channel parked on "Lost connection" by a long upstream outage resumes here too.
    fun startConnectivityObserver() {
        connectivity.isOnline
            .onEach { online -> if (online) onNetworkRestored() }
            .launchIn(settingsScope())
    }

    /**
     * The network came back. Only act when a live channel is sitting on the terminal "Lost connection"
     * state — anything else is either already playing, already recovering, or was stopped on purpose,
     * and must not be restarted behind the user's back.
     */
    private fun onNetworkRestored() {
        val tune = currentTune()
        // Still reconnecting rather than given up: the attempt in flight may be stuck behind a connect or
        // DNS lookup that began while the network was down. Start a fresh one now instead of waiting for
        // it to time out. (Android only marks a network unvalidated after its own probes fail — ~90s
        // measured on an upstream outage — so this only ever helps a long one.)
        if (!tune.gaveUp && tune.hasPlayed && currentUrl() != null && !tune.stoppingIntentionally &&
            stalledSinceMs().value != null && !tune.reconnectPending
        ) {
            LiveDiagnosticsLog.event("network re-validated while reconnecting — retrying now")
            onReconnect("network revalidated", true)
            return
        }
        if (!tune.gaveUp || tune.terminal || currentUrl() == null || !tune.hasPlayed || tune.stoppingIntentionally) return
        LiveDiagnosticsLog.event("network restored — resuming the channel the ladder gave up on")
        tune.gaveUp = false
        tune.retryCount = 0
        tune.failingSinceMs = 0L // a fresh ladder, timed from this resume — not from the outage that spent the last one
        error().value = null; errorInfo().value = null
        state().value = LivePreviewEngine.State.LOADING; buffering().value = true
        onReconnect("network restored", false)
    }

    // Silent-freeze watchdog. A live HLS feed can keep ExoPlayer in STATE_READY with the playback CLOCK
    // still advancing — no buffering event, no onPlayerError — while the video renderer has stopped
    // producing frames (a provider encoder/codec hiccup, a stale/empty segment, a mid-stream codec change).
    // That looks exactly like a frozen channel with "nothing happening", and a position-only watchdog misses
    // it because currentPosition keeps marching with the timeline. So we also tick a counter on every frame
    // actually rendered to the surface (VideoFrameMetadataListener, wired in build()); if frames stop while
    // ExoPlayer insists it's playing, the feed is dead → reconnect. Position-stall (a fully dead feed where
    // even the clock stopped) is kept as a second trigger; audio-only channels have no video frames, so they
    // rely on that position trigger alone.
    val frameCounter = java.util.concurrent.atomic.AtomicInteger(0)

    // The first rendered frame of a load is also the answer to "how long did this tune take?", so it is
    // logged with the elapsed time since play(). It is the number the Happy Eyeballs measurement reads.
    val firstFrameGate = FirstFrameGate()

    val frameListener = VideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
        frameCounter.incrementAndGet()
        liveStreamInfo().ptsRate.add(presentationTimeUs)
        // Latched per tune by the gate, not on the counter: the counter is reset again by the surface-reset
        // and decoder-rebuild paths within one tune, which logged the same tune twice. The gate also skips
        // the previous channel's frames that still arrive right after play() on the reused player.
        firstFrameGate.take()?.let { t ->
            val now = android.os.SystemClock.elapsedRealtime()
            // A CH+/− press that led here adds the whole wait the user saw, including the app's zap delay.
            val sincePress = ZapTiming.sincePress(t.pressAtMs, now)
            LiveDiagnosticsLog.event("first frame after ${now - t.startedMs}ms${ZapTiming.pressSuffix(sincePress)}")
        }
    }

    private val progressWatchdog = object : Runnable {
        override fun run() {
            val p = player()
            val tune = currentTune()
            val sa = settingsAndAudio()
            val streamInfo = liveStreamInfo()
            // Gate on INTENT to play (playWhenReady && STATE_READY), NOT isPlaying. isPlaying drops to false
            // during transient playback suppression and brief internal stalls WITHOUT entering STATE_BUFFERING
            // or STATE_ERROR — and the old gate then reset the freeze counter every poll, so a real frozen-
            // but-"ready" channel was never caught (no spinner / reconnect / error). playWhenReady stays true
            // through those flickers, which is exactly the "should be advancing but isn't" condition we want.
            if (p != null && tune.hasPlayed && p.playWhenReady && p.playbackState == Player.STATE_READY) {
                val now = android.os.SystemClock.elapsedRealtime()
                val frames = frameCounter.get()
                val hasVideo = p.videoFormat != null
                if (frames > 0 || (sa.tunneledNow && tune.firstFrameRendered)) tune.everRendered = true
                val pos = p.currentPosition
                val posAdvanced = pos > 0 && pos != tune.lastProgressPos
                if (posAdvanced) { tune.lastProgressPos = pos; tune.lastProgressWallMs = now }
                else if (tune.lastProgressWallMs == 0L) tune.lastProgressWallMs = now // seed on the first ready poll
                pulse().ask(p, "a check")
                // Now and then, and whenever the picture stands still: that is when the numbers matter.
                if (LiveDiagnosticsLog.enabled && (tune.healthPolls++ % HEALTH_LOG_EVERY == 0 || (hasVideo && frames == tune.lastFrameCount))) {
                    val liveOffset = p.currentLiveOffset.takeUnless { it == C.TIME_UNSET }
                    val dropped = (currentDroppedFrames(p) - streamInfo.dropsBaseline).coerceAtLeast(0)
                    LiveDiagnosticsLog.event(
                        "health posMs=$pos bufferMs=${p.totalBufferedDuration} liveOffsetMs=${liveOffset ?: -1} " +
                            "frames=$frames dropped=$dropped isPlaying=${p.isPlaying}",
                    )
                }
                // Audio output health. Runs in EVERY surround mode including "Surround" — a user who asked
                // for 5.1 did not ask for silence — and cannot be turned off. On a hit the session latches
                // to stereo (which every engine reads) and this channel is rebuilt on a stereo-only sink.
                // A muted preview deselects the audio track (applyMute), so nothing plays out by design: that is
                // not "no sound". Measured: a preview left on for ~10s rebuilt its player as the user opened it
                // full screen. Unmuting re-selects the track, whose format change re-arms the watchdog.
                audioWatchdog.poll(p.isPlaying && !sa.audioTrackDisabled)?.let { reason ->
                    // Already plain stereo PCM: the latch cannot change this output, and would only take
                    // surround away from every later stream. Measured: a decoded 2ch AAC stream whose
                    // AudioTrack never started latched the session; the rebuilt player played at once.
                    if (audioWatchdog.outputWasStereoPcm) {
                        LiveDiagnosticsLog.event("audioWatchdog: $reason — already stereo PCM, rebuilding without the stereo latch")
                        sa.rebuildForSettingChange()
                        return
                    }
                    LiveDiagnosticsLog.event("audioWatchdog: $reason — forcing stereo for this session")
                    AudioOutputPolicy.latchStereo("exo/live: $reason")
                    PlaybackErrorLog.event(context, "ExoPlayer", live = true, reason = PlayerFailureReason.STEREO_FALLBACK, detail = reason)
                    sa.onAudioFallback?.invoke()
                    sa.rebuildForSettingChange()
                    return
                }
                // Audio-plays-no-video: a video track exists but has never rendered a single frame, even
                // though we're not in the total-freeze case above (position/audio clock IS advancing). Only
                // fires once per load so the VM's one-shot mpv fallback isn't retriggered after it acts.
                if (!audioOnly().value && !tune.noVideoTriggered && hasVideo && !tune.everRendered && now - tune.readySinceMs >= NO_VIDEO_TIMEOUT_MS) {
                    tune.noVideoTriggered = true
                    if (sa.tunneledNow) { sa.tunnelingFailed("no picture after ${now - tune.readySinceMs}ms"); return }
                    LiveDiagnosticsLog.event("progressWatchdog: no video frame after ${now - tune.readySinceMs}ms (pos=$pos advancing, video track present)")
                    noVideoDetected().value = true
                }
                // Backstop: zero forward progress for the whole window while we intend to play == a dead feed.
                // Wall-clock based, so it CAN'T be missed by isPlaying flicker or a non-functional frame hook.
                val noProgressMs = now - tune.lastProgressWallMs
                if (noProgressMs >= FREEZE_TIMEOUT_MS) {
                    LiveDiagnosticsLog.event("progressWatchdog: no-progress detected for ${noProgressMs}ms (pos=$pos, state=READY, frameHook=${tune.everRendered})")
                    tune.frozenChecks = 0
                    onReconnect("stream frozen — no progress ${noProgressMs}ms", false); return
                }
                // Picture frozen but the live clock still advances (position moving) — only the rendered-frame
                // count can see this. Guarded by tune.everRendered so a non-functional frame hook can't false-fire.
                // In Audio Mode the surface is intentionally detached, so no frames render and the count
                // sits still — that's expected, not a frozen picture. Skip the frame-based freeze check;
                // the position/no-progress backstop above still catches a genuinely dead feed.
                // A tunneled decoder never calls the frame hook: there the position backstop is all.
                val framesStuck = !sa.tunneledNow && !audioOnly().value && tune.everRendered && hasVideo && frames == tune.lastFrameCount
                tune.lastFrameCount = frames
                if (framesStuck) {
                    if (++tune.frozenChecks >= FROZEN_LIMIT) {
                        LiveDiagnosticsLog.event("progressWatchdog: picture frozen, frames stuck at $frames for ${tune.frozenChecks} polls (pos still advancing)")
                        tune.frozenChecks = 0
                        when (FrozenPictureLadder.rungFor(++tune.frozenHits)) {
                            FrozenPictureLadder.Rung.RECONNECT -> onReconnect("picture frozen", false)
                            FrozenPictureLadder.Rung.FRESH_DECODER -> {
                                LiveDiagnosticsLog.event("picture frozen again — new decoder and surface")
                                onRebuildDecoderAndSurface()
                            }
                            FrozenPictureLadder.Rung.OTHER_ENGINE -> {
                                LiveDiagnosticsLog.event("picture frozen a third time — giving up on ExoPlayer for this stream")
                                onFailLoad("picture frozen")
                            }
                        }
                        return
                    }
                } else {
                    tune.frozenChecks = 0
                }
                // A slideshow: the decoder hands back frames ExoPlayer discards faster than it shows any.
                // Same frame-hook guards as above; a tunneled decoder reports no frames to compare with.
                if (!sa.tunneledNow && !audioOnly().value && tune.everRendered && hasVideo) {
                    val dropped = (currentDroppedFrames(p) - streamInfo.dropsBaseline).coerceAtLeast(0).toLong()
                    if (dropWatch.poll(frames.toLong(), dropped)) {
                        LiveDiagnosticsLog.event("progressWatchdog: dropping more frames than it shows (frames=$frames dropped=$dropped) — giving up on ExoPlayer for this stream")
                        onFailLoad("frames dropped faster than shown"); return
                    }
                    if (smoothWatch.poll(frames.toLong(), dropped) &&
                        smoothnessHinted.add(currentMeta().value.contentKey ?: currentUrl().orEmpty())
                    ) {
                        LiveDiagnosticsLog.event("progressWatchdog: over 20% of frames dropped for 30 s (frames=$frames dropped=$dropped) — hinting the other engine")
                        smoothnessHint().value = true
                    }
                } else {
                    dropWatch.reset(); smoothWatch.reset()
                }
            } else {
                tune.frozenChecks = 0; tune.lastProgressPos = -1L; tune.lastProgressWallMs = 0L
                dropWatch.reset(); smoothWatch.reset()
            }
            mainHandler().postDelayed(this, PROGRESS_CHECK_MS)
        }
    }

    private var openStartMs = 0L
    private var openStuckPolls = 0
    private var prerollBufferedMs = 0L
    private var prerollStuckPolls = 0

    /**
     * Watch the *first* open of a live channel and separate the two ways it can fail to start, which look
     * identical from outside (a spinner that never clears) and which nothing else here can see — every
     * other watchdog arms at the first frame, which is exactly what never arrives.
     *
     * **1. The buffer is full and playback still won't start.** `DefaultLoadControl` has released it and
     * the load control is satisfied, so what is missing is a *renderer*: one of them has no sample it can
     * play at the current position. That is a broken stream, not a slow one — a mux whose audio and video
     * timestamps disagree, or an HLS rendition whose loading thread is blocked waiting for a timestamp
     * adjuster that never initialises (Media3 waits for that one forever by default). Traced on a 4K
     * channel that reported *twenty* seconds buffered and never produced a frame, whose `.ts` variant plays
     * — with audible A/V sync drift, the same defect from the other side. Nothing in ExoPlayer will rescue
     * it, so fail the load at once and let the ViewModel retry it in TS / hand it to mpv, instead of
     * holding a dead spinner until its open timeout.
     *
     * **2. The pre-roll can't be reached.** "Pre-buffer = 10s of video" is a threshold on the buffer, not a
     * wait, and a live stream can only be loaded as far ahead as its provider publishes. If the buffer has
     * stopped growing *short of* the threshold there is nothing left to wait for: drop the pre-roll for
     * that one stream and reopen it. A healthy stream keeps filling (at the live edge, roughly a second of
     * media per second) and is left alone, and so is one that has not delivered its first sample yet.
     * [PREROLL_OPEN_GRACE_MS] past the requested amount is the backstop for one that dribbles rather than
     * stalls outright, or never starts.
     */
    private val openWatchdog = object : Runnable {
        override fun run() {
            val p = player()
            val url = currentUrl()
            val tune = currentTune()
            if (p == null || url == null || tune.hasPlayed || tune.gaveUp || tune.prerollRetunePending) return
            val sa = settingsAndAudio()
            val streamInfo = liveStreamInfo()
            val buffered = p.totalBufferedDuration
            val startMs = startBuffer.thresholdMs(sa.builtLoadControl?.bufferForPlaybackMs ?: LiveBuffer.DEFAULT_START_MS).toLong()
            val waitedMs = android.os.SystemClock.elapsedRealtime() - openStartMs
            // (1) enough buffered to start, and it isn't starting.
            if (buffered >= startMs && buffered > 0L) {
                if (++openStuckPolls >= OPEN_STUCK_POLLS) {
                    streamInfo.logHlsPlaylist("open stalled")
                    val detail = "${buffered}ms buffered (needs ${startMs}ms) after ${waitedMs}ms, no frame, " +
                        rendererReadiness()
                    LiveDiagnosticsLog.event("open stalled: $detail — the stream is buffered but unplayable here")
                    android.util.Log.i(
                        LiveDiagnosticsLog.TAG,
                        "open stalled — $detail" + (streamInfo.hlsShape()?.let { ", $it" } ?: ""),
                    )
                    val decoderStall = LiveStartRungs.stalledOpenIsDecoder(tune.decoderRebuilds > 0, videoRendererReady())
                    // Audio Mode disables the video track on purpose, so a video renderer not ready there is no verdict.
                    if (decoderStall && !audioOnly().value && LiveStartRungs.decoderRebuildDelayMs(tune.decoderRebuilds) != null) {
                        onRebuildDecoderAndRetry("rebuilt decoder never started, video=false")
                        return
                    }
                    onFailLoad("buffered but never started playing ($detail)")
                    return
                }
            } else {
                openStuckPolls = 0
            }
            // (2) a pre-roll the stream can't fill.
            val targetMs = sa.effectivePrerollSecs() * 1000L
            if (targetMs > 0L && buffered < targetMs) {
                val grew = buffered - prerollBufferedMs
                // Nothing buffered yet is not "stopped growing": the redirect, the first byte and the first
                // keyframe all come first. Measured on a 4K raw-TS channel: first response 2.3 s after
                // play(), the check reopened the stream at 3.5 s, first frame at 7.0 s. A stream that never
                // delivers anything is still caught by `tooLong`.
                if (buffered == 0L || grew >= PREROLL_MIN_GROWTH_MS) prerollStuckPolls = 0 else prerollStuckPolls++
                val stuck = prerollStuckPolls >= PREROLL_STUCK_POLLS
                val tooLong = waitedMs >= targetMs + PREROLL_OPEN_GRACE_MS
                if (stuck || tooLong) {
                    val why = if (stuck) "buffer stopped growing at ${buffered}ms" else "still ${buffered}ms after ${waitedMs}ms"
                    LiveDiagnosticsLog.event("pre-buffer unreachable ($why of ${targetMs}ms) — reopening this stream without one")
                    android.util.Log.i(LiveDiagnosticsLog.TAG, "preroll defeated — $why of ${targetMs}ms, reopening without pre-buffer")
                    dropPrerollAndReopen(url)
                    return
                }
            } else {
                prerollStuckPolls = 0
            }
            prerollBufferedMs = buffered
            mainHandler().postDelayed(this, PREROLL_POLL_MS)
        }
    }

    /** Start the open deadline for the load that was just prepared. Every attempt gets its own — a retry
     *  after a provider wait is as entitled to the "buffered but never started" check as the first try. */
    fun armOpenWatchdog() {
        openStartMs = android.os.SystemClock.elapsedRealtime()
        openStuckPolls = 0; prerollBufferedMs = 0L; prerollStuckPolls = 0
        rendererReady.clear()
        mainHandler().removeCallbacks(openWatchdog)
        mainHandler().postDelayed(openWatchdog, PREROLL_POLL_MS)
    }

    /** Remember that [url] can't hold a pre-roll and reopen it without one. Posted rather than run inline:
     *  the reopen releases the player, and a caller may be inside that player's own listener callback. */
    private fun dropPrerollAndReopen(url: String) {
        LiveStreamQuirks.rememberPrerollDefeated(url)
        currentTune().prerollRetunePending = true
        mainHandler().removeCallbacks(openWatchdog)
        mainHandler().post { if (currentUrl() == url) settingsAndAudio().rebuildForSettingChange() else currentTune().prerollRetunePending = false }
    }

    /**
     * Catch a stream that oscillates `READY ↔ BUFFERING` several times a second instead of playing.
     *
     * Traced on a 4K live channel with "Pre-buffer = 10s of video": `DefaultLoadControl` starts and
     * resumes playback on **either** threshold — the requested media duration *or* the byte cap — and on
     * a feed that dense the byte cap is reached at well under 10 s of media, so the time threshold can
     * never be met. Playback starts on the byte rule, plays a few frames, falls back under the cap and
     * re-buffers at once: measured at ~8 transitions a second, indefinitely. To the user that is a frozen
     * picture behind a flickering spinner.
     *
     * Nothing else in this class could see it. [stallWatchdog] is cancelled by every `STATE_READY`, and
     * [progressWatchdog] only samples while `STATE_READY` is current and resets its counters whenever a
     * poll misses one — so a flap this fast resets both faster than either can arm.
     *
     * The response is graded: first drop the pre-roll for this stream and reopen it (which is the actual
     * cause, and keeps the channel on ExoPlayer with its captions and audio tracks intact); if it still
     * flaps with no pre-roll, the stream simply cannot sustain playback here, so fail the load and let
     * the ViewModel's ladder retry it in TS / hand it to mpv.
     */
    fun noteRebufferFlap() {
        val tune = currentTune()
        if (tune.prerollRetunePending) return
        val now = android.os.SystemClock.elapsedRealtime()
        val pos = player()?.currentPosition ?: 0L
        if (now - tune.flapWindowStartMs > FLAP_WINDOW_MS) { tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos }
        if (++tune.flapCount < FLAP_LIMIT) return
        // A channel that re-buffers often but still moves forward is merely choppy — that's the reconnect
        // ladder's business, not this. Only "many re-buffers, almost no playback" counts as a flap.
        val advancedMs = pos - tune.flapWindowStartPos
        if (advancedMs >= FLAP_MIN_PROGRESS_MS) { tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos; return }
        val url = currentUrl()
        val detail = "${tune.flapCount} re-buffers in ${now - tune.flapWindowStartMs}ms, position advanced ${advancedMs}ms"
        tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos
        if (url != null && settingsAndAudio().effectivePrerollSecs() > 0) {
            LiveDiagnosticsLog.event("re-buffer flap ($detail) — this stream can't reach its pre-buffer, reopening without one")
            android.util.Log.i(LiveDiagnosticsLog.TAG, "preroll defeated — reopening without pre-buffer ($detail)")
            dropPrerollAndReopen(url)
            return
        }
        LiveDiagnosticsLog.event("re-buffer flap ($detail) with no pre-buffer — giving up on ExoPlayer for this stream")
        onFailLoad("playback kept re-buffering ($detail)")
    }

    fun armStallWatchdog() {
        mainHandler().removeCallbacks(stallWatchdog)
        mainHandler().postDelayed(stallWatchdog, STALL_MS)
    }

    fun cancelStallWatchdog() {
        mainHandler().removeCallbacks(stallWatchdog)
    }

    fun armHealthyReset() {
        mainHandler().removeCallbacks(healthyReset)
        mainHandler().postDelayed(healthyReset, HEALTHY_MS)
    }

    fun armProgressWatchdog() {
        mainHandler().removeCallbacks(progressWatchdog)
        mainHandler().postDelayed(progressWatchdog, PROGRESS_CHECK_MS)
    }

    fun cancelOpenWatchdog() {
        mainHandler().removeCallbacks(openWatchdog)
    }

    fun cancelStallProgressHealthy() {
        mainHandler().removeCallbacks(stallWatchdog)
        mainHandler().removeCallbacks(progressWatchdog)
        mainHandler().removeCallbacks(healthyReset)
    }

    fun cancelOpenProgressStall() {
        mainHandler().removeCallbacks(openWatchdog)
        mainHandler().removeCallbacks(progressWatchdog)
        mainHandler().removeCallbacks(stallWatchdog)
    }

    fun cancelAll() {
        mainHandler().removeCallbacks(stallWatchdog)
        mainHandler().removeCallbacks(progressWatchdog)
        mainHandler().removeCallbacks(openWatchdog)
        mainHandler().removeCallbacks(healthyReset)
    }

    fun resetWatchersForNewTune() {
        frameCounter.set(0)
        dropWatch.reset()
        smoothWatch.reset()
        audioWatchdog.reset()
    }

    companion object {
        /** Channels already hinted this app session (main thread); the hint is shown once per channel. */
        private val smoothnessHinted = HashSet<String>()
    }
}
