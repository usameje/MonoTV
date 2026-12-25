package tv.own.owntv.player

import android.content.Context
import android.os.Handler
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.player.LivePreviewPolicies.FRESH_SURFACE_WAIT_MS
import tv.own.owntv.player.LivePreviewPolicies.HANGING_ON_SURFACE_MS
import tv.own.owntv.player.LivePreviewPolicies.LOW_RAM_TARGET_BYTES
import tv.own.owntv.player.LivePreviewPolicies.MAX_RETIRED
import tv.own.owntv.player.LivePreviewPolicies.PICTURE_SETTLE_MS
import tv.own.owntv.player.LivePreviewPolicies.SURFACE_WAIT_MS
import tv.own.owntv.player.LivePreviewPolicies.TARGET_BUFFER_BYTES

@UnstableApi
internal class LiveExoLifecycle(
    private val context: Context,
    private val mainHandler: Handler,
    fastStart: Boolean,
    private val currentUrl: () -> String?,
    private val currentTune: () -> TuneState,
    private val state: () -> MutableStateFlow<LivePreviewEngine.State>,
    private val buffering: () -> MutableStateFlow<Boolean>,
    private val audioOnly: () -> MutableStateFlow<Boolean>,
    private val pictureAt: () -> MutableStateFlow<Long?>,
    private val surfaceGeneration: () -> MutableStateFlow<Int>,
    private val httpStack: () -> LiveHttpStack,
    private val settingsAndAudio: () -> LiveSettingsAndAudio,
    private val healthWatchdogs: () -> LiveHealthWatchdogs,
    private val listener: () -> Player.Listener,
    private val analytics: () -> androidx.media3.exoplayer.analytics.AnalyticsListener,
    private val onEnsureFpsMeasurement: () -> Unit,
    private val onCancelOpenProgressStall: () -> Unit,
    private val onFailTerminally: (reason: String, failure: PlaybackFailure) -> Unit,
    private val onRebuildDecoderAndSurface: () -> Unit,
    private val onSurfaceAttached: () -> Unit = {},
) {
    val startBuffer = LiveStartBuffer(fastStart)

    var player: ExoPlayer? = null
    /** Media3 independently sends Surface.setFrameRate hints unless explicitly disabled. Keep that path
     *  tied to OwnTV's AFR toggle too; the default preview/in-pane state must never switch the display. */
    @Volatile var autoFrameRateEnabled = false
        private set
    /** Device memory budget, resolved once and reused across player rebuilds (see [build]). */
    private var playerBudget: PlayerBudget? = null
    @JvmField var surface: Surface? = null

    // Set true once this tune is observed to be UHD (>1080p). Cheap panels (e.g. some Hisense) leak the 4K
    // hardware decoder if it's merely parked/reused (ExoPlayer's normal stop) instead of fully released —
    // every later channel then waits ~20 s for a decoder slot until the TV reboots. So when we LEAVE a UHD
    // channel via stop() (Back / exit fullscreen / background / leaving the list) we fully release+rebuild
    // the ExoPlayer so its MediaCodec is handed back cleanly. Deliberately NOT triggered from play(): that
    // path is also the preview-pane re-tune on every focus, and rebuilding there churns 4K previews and
    // pushes borderline streams into the mpv fallback. Scoped to UHD only — SD/HD keeps the fast reuse path.
    @Volatile var sawUhd = false

    /**
     * Turns the fully configured builder into the player, on every (re)build. A unit test replaces it to
     * add Media3's fake clock or to hand back a test player.
     */
    var playerFactory: (ExoPlayer.Builder) -> ExoPlayer = { it.build() }

    private var videoRenderer: Renderer? = null

    /**
     * The one way this engine puts a URL into the live player — the first tune and every retry alike.
     *
     * There were eight copies of these four lines, and [LiveHealthWatchdogs.armOpenWatchdog] was the line that kept getting
     * left off a new retry path: v4.2.1 had to add it back to four of them by hand. Routing every load
     * through here makes the watchdog's own promise — *every* attempt gets an open deadline — true by
     * construction rather than by review.
     *
     * Always via [LiveHttpStack.mediaSourceFor], never `setMediaItem`: a bare MediaItem drops the TS caption-descriptor
     * override (CC1) and the live target offset, so a channel silently lost its captions on reload.
     *
     * Callers keep their own `runCatching`, because what a failure *means* differs per path (a refused
     * retry is a channel error, a failed reconnect is a lost connection).
     */
    fun reprepare(p: ExoPlayer, url: String) {
        load = LiveConnections.Load() // every opening its own: the first request closes what the last one left
        p.setMediaSource(httpStack().mediaSourceFor(url))
        p.prepare()
        p.playWhenReady = true
        // Delivered on the playback thread after it has applied the source above (it handles commands in
        // order), so only frames rendered from here on can be this tune's first frame.
        val gen = healthWatchdogs().firstFrameGate.current
        runCatching { p.createMessage { _, _ -> healthWatchdogs().firstFrameGate.open(gen) }.send() }
        pulse.ask(p, "the channel", report = true)
        healthWatchdogs().armOpenWatchdog()
    }

    /** Attach the preview SurfaceView's surface, or null when it's destroyed. */
    fun setSurface(s: Surface?) {
        // A decoder moved between surfaces is where some devices stop showing frames, so every change is
        // in the export, with the surface's identity to tell a replacement from a re-attach.
        val previous = surface
        if (s !== previous) {
            val id = { x: Surface -> Integer.toHexString(System.identityHashCode(x)) }
            LiveDiagnosticsLog.event(
                when {
                    s == null -> "video surface detached (${id(previous!!)})"
                    previous == null -> "video surface attached (${id(s)}), decoder ${if (player == null) "not built" else "running"}"
                    else -> "video surface replaced (${id(previous)} -> ${id(s)})"
                },
            )
        }
        surface = s
        if (s == null) { surfaceGone(); return }
        android.os.SystemClock.elapsedRealtime().let { now ->
            startBuffer.onOwnChange(now)
            ZapTiming.okPress.claim(now)?.let { fullScreenAskedMs = it }
        }
        player?.let {
            it.setVideoSurface(s)
            onSurfaceAttached()
            pulse.ask(it, "the new surface", report = true)
        }
        awaitingFreshSurface = false
        prepareOnSurface?.let { start -> mainHandler.removeCallbacks(start); start.run() }
    }

    /** The OK that opened full screen, until its first picture there. Only for the log. */
    var fullScreenAskedMs: Long? = null

    /**
     * Returns once the preview has shown a picture and kept it for a moment, or cannot show one, or after
     * [limitMs]. A decoder that is moved to another surface while it starts can hang for good on some TVs, so
     * the full-screen player opens after that. At once for a picture that is already there.
     */
    suspend fun awaitPicture(limitMs: Long) {
        if (surface == null || currentUrl() == null || !currentTune().hasVideoTrack || audioOnly().value) return
        if (pictureAt().value == null) kotlinx.coroutines.withTimeoutOrNull(limitMs) {
            kotlinx.coroutines.flow.combine(pictureAt(), state()) { shown, now -> shown != null || now == LivePreviewEngine.State.ERROR || now == LivePreviewEngine.State.IDLE }
                .first { it }
        }
        val shown = pictureAt().value ?: return
        val left = shown + PICTURE_SETTLE_MS - android.os.SystemClock.elapsedRealtime()
        if (left > 0) kotlinx.coroutines.delay(left)
    }

    /** Whether the preview shows a picture; only for the log. */
    val hasPicture: Boolean get() = pictureAt().value != null

    /**
     * The surface is gone. A playing decoder moves on to the next one without a pause. One that has not shown
     * a picture yet is not moved: it lets go, and the channel starts again on the surface that comes, so the
     * decoder begins there. The old connection is closed before the new request ([LiveConnections]).
     */
    private fun surfaceGone() {
        val p = player ?: return
        val url = currentUrl()
        if (pulse.silentMs(p) >= HANGING_ON_SURFACE_MS) { onPlayerHangs(p); return }
        val tune = currentTune()
        val starting = url != null && pictureAt().value == null && tune.hasVideoTrack && !audioOnly().value && !tune.gaveUp &&
            !awaitingFreshSurface && (state().value == LivePreviewEngine.State.LOADING || state().value == LivePreviewEngine.State.PLAYING)
        if (!starting) { p.clearVideoSurface(); return }
        LiveDiagnosticsLog.event("surface changed before the first picture — the channel starts on the next surface")
        decoderReleaseAsked("surface change")
        tune.hasPlayed = false
        tune.stoppingIntentionally = p.playbackState != Player.STATE_IDLE
        p.stop()
        tune.stoppingIntentionally = false
        p.clearVideoSurface()
        onCancelOpenProgressStall()
        state().value = LivePreviewEngine.State.LOADING; buffering().value = true
        awaitingFreshSurface = true
        prepareOnFreshSurface(p, url!!)
    }

    // --- A player that hangs -------------------------------------------------------------------------

    val connections = LiveConnections(LiveDiagnosticsLog::event, android.os.SystemClock::elapsedRealtime)
    var connectionOwner = LiveConnections.Owner()

    /** This opening of the channel, for its connections; renewed by every [reprepare]. */
    @Volatile var load = LiveConnections.Load()
    val pulse = PlayerPulse(mainHandler, android.os.SystemClock::elapsedRealtime, LiveDiagnosticsLog::event, ::onPlayerHangs)

    /** Players that hang and were given up; each is released as soon as its thread answers again. */
    val retired = ArrayList<ExoPlayer>()

    /** For tests: how long a player may stay silent. */
    var stuckAfterMs: Long by pulse::stuckAfterMs

    var decoderReleaseAskedMs = 0L

    private fun decoderReleaseAsked(why: String) {
        decoderReleaseAskedMs = android.os.SystemClock.elapsedRealtime()
        LiveDiagnosticsLog.event("video decoder release asked: $why")
    }

    /** The player is not needed any more. One that hangs is not waited for. */
    fun letPlayerGo() {
        val p = player ?: return
        if (pulse.silentMs(p) >= HANGING_ON_SURFACE_MS) { retirePlayer("released while it hangs"); return }
        decoderReleaseAsked("player released")
        pulse.forget()
        p.removeListener(listener())
        p.release()
        player = null
        videoRenderer = null
    }

    /**
     * Gives the player up without waiting for it: its connection is closed first, it can never open another
     * one, and it is released later, when its own thread comes back, so the hung decoder never blocks the
     * main thread.
     */
    fun retirePlayer(why: String) {
        val p = player ?: return
        LiveDiagnosticsLog.event("player given up: $why")
        pulse.forget()
        p.removeListener(listener())
        player = null
        videoRenderer = null
        connections.retire(connectionOwner)
        retired += p
        // The hung decoder keeps its surface, so the next player gets one of its own.
        surface = null
        awaitingFreshSurface = true
        recreateSurface()
        val from = android.os.SystemClock.elapsedRealtime()
        runCatching {
            p.createMessage { _, _ ->
                mainHandler.post {
                    if (!retired.remove(p)) return@post
                    LiveDiagnosticsLog.event("the given-up player answered after ${android.os.SystemClock.elapsedRealtime() - from}ms — released")
                    p.release()
                }
            }.send()
        }
    }

    /**
     * [p] does not react any more. The channel it was on gets a new player and a new surface, once; if that one
     * hangs as well, the TV's decoder is not to be had and the screen says so.
     */
    fun onPlayerHangs(p: ExoPlayer) {
        if (player !== p) return
        retirePlayer("it does not react")
        if (currentUrl() == null) return
        val tune = currentTune()
        if (tune.hangRecovered || retired.size >= MAX_RETIRED) {
            onFailTerminally("the player hung again", PlaybackFailure.DecoderBusy)
            return
        }
        tune.hangRecovered = true
        LiveDiagnosticsLog.event("recovery: a new player for this channel")
        onRebuildDecoderAndSurface()
    }

    /** Set by [releaseDecoderForUhd] until the replacement surface arrives: a decoder started before
     *  then would run on Media3's placeholder and die when moved to the real one (see [LivePreviewEngine.play]). */
    var awaitingFreshSurface = false

    /** A [LivePreviewEngine.play] holding its prepare for that surface; runs on its arrival, or after [FRESH_SURFACE_WAIT_MS]. */
    private var prepareOnSurface: Runnable? = null

    /** [reprepare], held until the replacement surface arrives while one is awaited. */
    fun prepareOnFreshSurface(p: ExoPlayer, url: String) {
        if (!awaitingFreshSurface) { reprepare(p, url); return }
        // Just after a decoder and surface release: start the decoder on the new surface, not on a
        // placeholder that it would have to leave (see [releaseDecoderForUhd]). Bounded, so a screen that
        // never supplies one still plays as before.
        LiveDiagnosticsLog.event("waiting for the new video surface before starting the decoder")
        val start = Runnable {
            prepareOnSurface = null
            awaitingFreshSurface = false
            if (player === p && currentUrl() == url) reprepare(p, url)
        }
        prepareOnSurface = start
        mainHandler.postDelayed(start, FRESH_SURFACE_WAIT_MS)
    }

    fun cancelPrepareOnSurface() {
        prepareOnSurface?.let { mainHandler.removeCallbacks(it) }
        prepareOnSurface = null
    }

    /** Enable/disable Media3's own Surface.setFrameRate mechanism. This is separate from the window-level
     *  [FrameRateController], so both must follow the same user setting. */
    fun setAutoFrameRateEnabled(enabled: Boolean) {
        val turnedOn = enabled && !autoFrameRateEnabled
        autoFrameRateEnabled = enabled
        player?.setVideoChangeFrameRateStrategy(
            if (enabled) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
            else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF,
        )
        // Switching AFR on mid-channel has to start the fps measurement it needs — otherwise it only
        // takes effect on the next tune, and only if "Measured stream stats" happens to be on.
        if (turnedOn) onEnsureFpsMeasurement()
    }

    /** Detach [s] only if it's still the surface in use. A surface-generation bump swaps one SurfaceView
     *  for another, and the outgoing view's `surfaceDestroyed` can land after the incoming view's
     *  `surfaceCreated` — a plain `setSurface(null)` would then throw away the good new surface. */
    fun detachSurface(s: Surface) {
        if (surface !== s) return
        setSurface(null)
    }

    /** Force the preview SurfaceView to be destroyed and recreated, so the next codec is configured
     *  against a pristine native window.
     *
     *  Some hardware decoders — measured on Realtek (`OMX.realtek.video.decoder`) — can only ever run
     *  ONE 4K instance per Surface. Releasing a 4K codec leaves the native window unusable
     *  (`freeAllBuffers: N buffers were freed while being dequeued!`), and every later codec configured
     *  against it dies ~1s after start with `ERROR(0x80001000)` → `IllegalStateException` out of
     *  `native_dequeueOutputBuffer`, which the live engine reports as a decode failure and falls back to
     *  mpv. Waiting longer does not help (a failing tune had a 885ms gap, a succeeding one 857ms) and
     *  neither does a fresh ExoPlayer/codec — only a fresh Surface does. That is exactly why toggling to
     *  mpv and back "fixed" such a channel: the engine swap recreates the SurfaceView. */
    fun recreateSurface() {
        surfaceGeneration().value++
    }

    /** Fully release the ExoPlayer instance (and its MediaCodec) — used when leaving a UHD channel so the
     *  4K hardware decoder is handed back cleanly instead of parked/reused, and recreate the surface with
     *  it (see [recreateSurface]). The next [LivePreviewEngine.play] lazily rebuilds via `player ?: build()`; it may run
     *  before the replacement surface arrives, so the old surface is forgotten here — that window cannot
     *  take another 4K codec, and one started on it and then moved to the new surface never shows a
     *  second frame (measured on the TCL: Realtek's HEVC decoder logs "surface changed" and stops). With
     *  no surface Media3 starts the codec on a placeholder and moves it the same way, so [LivePreviewEngine.play] also holds
     *  its prepare until the replacement arrives through [setSurface]. */
    fun releaseDecoderForUhd() {
        if (!sawUhd) return // only pay the rebuild when leaving a genuine UHD stream
        sawUhd = false
        if (player == null) return
        android.util.Log.i(LiveDiagnosticsLog.TAG, "releaseDecoderForUhd(): releasing the 4K decoder + surface")
        LiveDiagnosticsLog.event("UHD channel left — full decoder release+rebuild")
        letPlayerGo()
        surface = null
        awaitingFreshSurface = true
        recreateSurface()
    }

    fun build(): ExoPlayer {
        val settingsAndAudio = settingsAndAudio()
        val httpStack = httpStack()
        val healthWatchdogs = healthWatchdogs()
        // Tuned for raw MPEG-TS live (Xtream `.ts`, no HLS manifest): ONE long-lived HTTP response, where
        // ExoPlayer stops reading the socket once the buffer is full and resumes only after it drains back
        // to minBufferMs. Provider restreamers/proxies cull a connection that sits idle that long, and EOF
        // on a duration-less source surfaces as STATE_ENDED/IO error — a reconnect (visible glitch) every
        // few seconds on a channel that is otherwise healthy. HLS never hit this: each segment is its own
        // short request, so a pause between segments costs nothing.
        //
        // DefaultLoadControl (prioritizeTimeOverSizeThresholds = false, the default) resolves to:
        //     isLoading = !targetBytesReached && (buffered < min || (buffered < max && isLoading))
        // so the socket's idle window is (max − min) in wall-clock time, NOT the buffer depth. Hence a
        // NARROW window — buffering deeper would only park the socket longer, and a deep buffer cannot
        // hide the cull anyway (the EOF still forces a re-prepare).
        //
        // The byte cap does the same job for high-bitrate streams: on a ~25 Mbps UHD TS, TARGET_BUFFER_BYTES
        // is reached at under MIN_BUFFER_MS of media, so loading resumes on every drain — effectively a
        // continuous read. It also bounds what a 4K channel pins on the app heap.
        //
        // The start thresholds stay tiny (1s to first play, 2s after a rebuffer): they, not the buffer
        // depth, are what tuning and preview scrolling cost.
        val budget = playerBudget ?: PlayerBudget.of(context).also { playerBudget = it }
        //
        // Those numbers used to be hardcoded, which is why the **Live latency** setting did
        // nothing at all for raw-TS live — it only ever set a `MediaItem.LiveConfiguration` offset, and
        // Media3 honours that for HLS/DASH only. The preset now drives the depth (keeping the 2 s idle
        // window at every setting), and the new "Pre-buffer" drives the start thresholds.
        // Balanced + Off reproduces the previous constants exactly.
        val lc = LiveBuffer.loadControlFor(settingsAndAudio.effectiveLiveBufferSecs(), settingsAndAudio.effectivePrerollSecs()).also { settingsAndAudio.builtLoadControl = it }
        val lowRam = budget.lowSpec || settingsAndAudio.memoryPressure
        settingsAndAudio.builtLowRam = lowRam
        val defaultBytes = if (lowRam) LOW_RAM_TARGET_BYTES else TARGET_BUFFER_BYTES
        LiveDiagnosticsLog.event(
            "load_control min=${lc.minBufferMs} max=${lc.maxBufferMs} start=${lc.bufferForPlaybackMs} " +
                "restart=${lc.bufferForPlaybackAfterRebufferMs} preroll=${settingsAndAudio.effectivePrerollSecs()}s " +
                "latencySec=${settingsAndAudio.liveBufferSecs ?: -1}",
        )
        // Also to Logcat unconditionally: the diagnostics log is off in a release build, and these numbers
        // are the only way to tell "the setting didn't apply" from "the buffer filled that fast".
        android.util.Log.i(
            LiveDiagnosticsLog.TAG,
            "live_buffer preroll=${settingsAndAudio.effectivePrerollSecs()}s start=${lc.bufferForPlaybackMs}ms " +
                "min=${lc.minBufferMs}ms max=${lc.maxBufferMs}ms latency=${settingsAndAudio.liveBufferSecs ?: -1}",
        )
        val loadControl = startBuffer.loadControl(
            lc, LiveBuffer.targetBufferBytes(settingsAndAudio.effectiveLiveBufferSecs(), settingsAndAudio.effectivePrerollSecs(), defaultBytes, lowSpec = budget.lowSpec),
        )
        // Decode-path config is shared with the other ExoPlayer engines — see [ownTVRenderers].
        // The audio sink is pinned to stereo PCM when the user asked for "Stereo only" or when the
        // session latch has tripped. This is the half of the surround setting that never existed:
        // the old boolean only reached mpv, while Live TV's default engine is this one, so a TV that
        // mis-plays Dolby got exactly the same treatment however the switch was set.
        val renderers = ownTVRenderers(
            context,
            forceStereo = !AudioOutputPolicy.allowsMultichannel(settingsAndAudio.surroundMode),
            softwareFirst = !settingsAndAudio.hwDecodingEnabled.also { settingsAndAudio.builtHwDecoding = it },
            audioDelay = settingsAndAudio.audioDelayClock,
            passthrough = settingsAndAudio.passthroughAllowed,
            onSurfaceOnly = true,
        )
        val tunneled = settingsAndAudio.wantTunneling().also { settingsAndAudio.builtTunneled = it }
        if (tunneled) LiveDiagnosticsLog.event("building tunneled player (N19)")
        val trackSelector = androidx.media3.exoplayer.trackselection.DefaultTrackSelector(context).apply {
            // A soundbar waking up or ARC renegotiating mid-channel changes what the output takes; let
            // the selector re-pick passthrough vs decode instead of staying silent until the latch trips.
            // Part of the FFmpeg audio path: with that setting off, the audio decoder stays as first picked.
            setParameters(
                buildUponParameters()
                    .setTunnelingEnabled(tunneled)
                    .setAllowInvalidateSelectionsOnRendererCapabilitiesChange(FfmpegAudio.switchedOn),
            )
        }
        connectionOwner = LiveConnections.Owner()
        val builder = ExoPlayer.Builder(context)
            .setRenderersFactory(renderers)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(httpStack.httpDataSourceFor(httpStack.currentUa)))
            .setLoadControl(loadControl)
            .setAudioAttributes(OWNTV_MEDIA_AUDIO, false)
            // How long the main thread waits for a decoder to let a surface go. Past it the player hangs.
            .setDetachSurfaceTimeoutMs(SURFACE_WAIT_MS)
        // A new player gets a new DRM provider, and the media-source factories are rebuilt around it on
        // the next load (they are otherwise kept across players, keyed only on the UA and headers).
        httpStack.resetDrmProvider()
        return playerFactory(builder)
            .apply {
                setWakeMode(if (settingsAndAudio.backgroundPlayback) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE)
                // Media3's default ONLY_IF_SEAMLESS still issues Surface.setFrameRate() requests. Some
                // vendor stacks advertise a seamless switch but visibly re-handshake HDMI, so Off must
                // explicitly disable this second AFR mechanism as well as FrameRateController.
                setVideoChangeFrameRateStrategy(
                    if (autoFrameRateEnabled) C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS
                    else C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF,
                )
                addListener(listener()); addAnalyticsListener(analytics()); addAnalyticsListener(healthWatchdogs.audioWatchdog)
                // Wire the per-frame tick to the video renderer so the health watchdog can tell a frozen
                // PICTURE (clock still running — invisible to a position-only check) from real playback.
                // Best-effort: if the renderer isn't found / doesn't accept the message, the position and
                // error/stall watchdogs still cover total freezes, so this can't make things worse.
                videoRenderer = (0 until rendererCount).map { getRenderer(it) }
                    .firstOrNull { it.trackType == C.TRACK_TYPE_VIDEO }
                if (videoRenderer == null) {
                    android.util.Log.w(LiveDiagnosticsLog.TAG, "frame hook NOT wired — no video renderer found; picture-freeze detection falls back to the no-progress backstop")
                }
                videoRenderer?.let { r ->
                    runCatching {
                        createMessage(r)
                            .setType(MediaCodecVideoRenderer.MSG_SET_VIDEO_FRAME_METADATA_LISTENER)
                            .setPayload(healthWatchdogs.frameListener)
                            .send()
                    }.onFailure {
                        android.util.Log.w(LiveDiagnosticsLog.TAG, "frame hook send FAILED (${it.message}) — picture-freeze detection falls back to the no-progress backstop")
                    }
                }
            }
    }
}
