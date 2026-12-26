package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.settings.LiveBuffer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import java.util.Locale
import tv.own.owntv.core.drm.toMediaDrmConfiguration
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.home.mono.LiveQualityRecorder
import tv.own.owntv.player.LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS
import tv.own.owntv.player.LivePreviewPolicies.CLIP_SIGNATURES
import tv.own.owntv.player.LivePreviewPolicies.HLS_TIMESTAMP_ALIGN_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.LIVE_CONNECT_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.MAX_VOLUME
import tv.own.owntv.player.LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS
import tv.own.owntv.player.LivePreviewPolicies.RECENT_BYTES_MS
import tv.own.owntv.player.LivePreviewPolicies.edgeRefusalRetryDelayMs
import tv.own.owntv.player.LivePreviewPolicies.isDashResponse
import tv.own.owntv.player.LivePreviewPolicies.isHlsResponse
import tv.own.owntv.player.LivePreviewPolicies.retriesOutageForever
import tv.own.owntv.player.LivePreviewPolicies.retryAfterSecs
import tv.own.owntv.player.LivePreviewPolicies.routeFor

/**
 * ExoPlayer (Media3) that drives the muted **in-pane Live preview**. ExoPlayer starts HLS far faster than
 * mpv (which full-probes ~5 s before the first frame), so scrolling the channel list feels responsive.
 *
 * Full-screen Live TV also runs on this engine, unless the Live TV engine setting (global or per
 * playlist) or the fallback ladder puts the channel on mpv — then going fullscreen [stop]s this engine
 * and hands the channel to mpv. Preview and fullscreen use separate SurfaceViews on
 * separate screens, so the two decoders never share a surface. Historically one long-lived
 * instance, like [OwnTVPlayer]; it's [stop]ped (not released) whenever the preview isn't on screen.
 *
 * **Multiview needs several at once, and several is safe.** Every field of this class is
 * per-instance — the 25 `@Volatile`s included, which are marked for cross-thread visibility and not
 * for sharing — and the companion holds only constants and pure functions. What genuinely is
 * process-wide is shared on purpose and stays that way: [LiveDiagnosticsLog] (one log for the
 * device, and its `init` is idempotent), [AudioOutputPolicy]'s stereo latch (a fact about the
 * hardware, not about one stream) and the injected [PlayerDiagnostics]. [LiveEnginePool] is what
 * owns more than one of these, and what keeps exactly one of them audible.
 *
 * All calls must be on the main thread (ExoPlayer is single-threaded): the VM invokes [play]/[stop]/
 * [setMuted] from the UI thread and the Compose surface invokes [setSurface] from the holder callback.
 */
@UnstableApi
class LivePreviewEngine(
    private val context: Context,
    private val streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    private val diagnostics: PlayerDiagnostics,
    settings: tv.own.owntv.core.settings.SettingsRepository,
    connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    private val playbackPrefs: tv.own.owntv.core.player.PlaybackPrefsStore,
    /** Start a channel on half the default buffer ([LiveStartBuffer]). */
    fastStart: Boolean = false,
    /** Stores the real quality of the channels played here; null = nobody asks. */
    liveQuality: LiveQualityRecorder? = null,
) : LiveEngineSlot {

    /**
     * The OS reported critical memory pressure. A built LoadControl cannot shrink, so the next tune
     * rebuilds the player with the low-RAM byte target (the same check that rebuilds on a changed
     * buffer setting); the channel playing now is left alone rather than cut. Lasts for the life of
     * this engine — a device that hit critical pressure once is likely to again.
     */
    fun onMemoryPressure() = settingsAndAudio.onMemoryPressure()

    override fun onMemoryPressure(critical: Boolean) {
        if (critical) onMemoryPressure()
    }

    /** The pre-roll the current tune is waiting on, in seconds. A caller timing the open has to add this:
     *  a 10 s pre-buffer legitimately delays the first frame by ~10 s before anything is wrong. */
    override val activePrerollSecs: Int get() = settingsAndAudio.activePrerollSecs
    enum class State { IDLE, LOADING, PLAYING, ERROR }

    init { LiveDiagnosticsLog.init(context) }

    private val flows = LiveEngineFlows()
    private val session = LiveSessionState()

    override val videoQualities: StateFlow<List<Int>> = flows.videoQualities.asStateFlow()
    override val videoQualityPick: StateFlow<Int?> = flows.videoQualityPick.asStateFlow()
    val state: StateFlow<State> = flows.state.asStateFlow()
    override val playbackState: StateFlow<PlaybackState> = DerivedStateFlow(state) { it.toPlaybackState() }
    override val playbackStarted: StateFlow<Boolean> = DerivedStateFlow(state) { it == State.PLAYING || session.tune.hasPlayed }
    // PAR-corrected display aspect (w/h) + native pixel (w, h), used by ExoPreviewSurface's zoom/letterbox
    // sizing (see Modifier.videoZoom). Mirrors OwnTVPlayer._videoAspect/_videoSize so live-on-ExoPlayer
    // zooms identically to live-on-mpv / VOD.
    override val videoAspect: StateFlow<Float?> = flows.videoAspect.asStateFlow()
    override val videoSize: StateFlow<Pair<Int, Int>?> = flows.videoSize.asStateFlow()
    // Up-to-4 mini stream chips for the preview pane / player top bar: aspect · resolution · fps · audio.
    override val streamChips: StateFlow<List<String>> = flows.streamChips.asStateFlow()
    // This engine IS ExoPlayer — static first chip for the fullscreen top bar.
    override val backendLabel: StateFlow<String?> = MutableStateFlow("EXO")

    // --- PlaybackEngine: lets the full-screen HUD drive a promoted preview (play/pause, state, volume) ---
    override val isPlaying: StateFlow<Boolean> = flows.isPlaying.asStateFlow()
    override val buffering: StateFlow<Boolean> = flows.buffering.asStateFlow()
    override val error: StateFlow<PlaybackFailure?> = flows.error.asStateFlow()
    override val errorInfo: StateFlow<ErrorInfo?> = flows.errorInfo.asStateFlow()
    override val videoRes: StateFlow<String?> = flows.videoRes.asStateFlow()
    override val volume: StateFlow<Int> = flows.volume.asStateFlow()
    override val audioDelayMs: StateFlow<Int> = flows.audioDelayMs.asStateFlow()
    override val audioDelayTunneled = flows.audioDelayTunneled.asStateFlow()
    override val audioDelayRemembered: StateFlow<Boolean> = flows.audioDelayRemembered.asStateFlow()
    override val zoomMode: StateFlow<ZoomMode> = flows.zoomMode.asStateFlow()
    override val audioCount: StateFlow<Int> = flows.audioCount.asStateFlow()
    override val subCount: StateFlow<Int> = flows.subCount.asStateFlow()
    // Subtitle cues + an "on" flag. The Compose surface mounts a SubtitleView ONLY while [subtitleOn] (else
    // any overlaid view knocks the SurfaceView off the hardware-overlay path and stutters 4K — same as VOD).
    val cues: StateFlow<List<androidx.media3.common.text.Cue>> = flows.cues.asStateFlow()
    val subtitleOn: StateFlow<Boolean> = flows.subtitleOn.asStateFlow()
    override val subtitleOutput: StateFlow<SubtitleOutput> = liveSubtitleOutput(flows.subtitleOn, flows.cues)
    // True when the stream HAS audio but ExoPlayer can decode NONE of it (e.g. AC3/E-AC3/DTS on a device
    // without that decoder) — the VM hands such a stream to mpv (FFmpeg decodes everything) so it isn't silent.
    override val audioUnsupported: StateFlow<Boolean> = flows.audioUnsupported.asStateFlow()
    /** With [audioUnsupported]: the device has a decoder for the sound, only its advertised limits are exceeded. */
    override val audioBeyondLimitsOnly: Boolean get() = trackControls.audioBeyondLimitsOnly
    /** This tune's sound has really been played by the audio output. */
    override val audioRuns: StateFlow<Boolean> = flows.audioRuns.asStateFlow()
    // One-shot per load: audio/position is progressing normally and a video track exists, but ExoPlayer has
    // never rendered a single frame of it — the "audio plays, no picture" case the freeze/frame watchdogs
    // below can't see (they only catch a freeze AFTER frames were once seen, or a total position stall).
    // The VM observes this to try the existing mpv fallback once; legitimate audio-only streams never have
    // a video track, so they never set this.
    override val noVideoDetected: StateFlow<Boolean> = flows.noVideoDetected.asStateFlow()
    /** See [PlaybackEngine.stalledSinceMs]. Set when a channel that has played stops, cleared when it plays
     *  again, is stopped, or ends in an error. */
    override val stalledSinceMs: StateFlow<Long?> = flows.stalledSinceMs.asStateFlow()
    override val providerBackOff: StateFlow<ProviderBackOff?> = flows.providerBackOff.asStateFlow()
    override val smoothnessHint: StateFlow<Boolean> = flows.smoothnessHint.asStateFlow()
    // --- Audio Mode: keep audio playing, release the video surface ---
    override val audioOnly: StateFlow<Boolean> = flows.audioOnly.asStateFlow()
    /** This channel carries no video track — a radio station. See [PlaybackEngine.audioOnlyMedia]. */
    override val audioOnlyMedia: StateFlow<Boolean> = flows.audioOnlyMedia.asStateFlow()
    /** Bumped whenever the video output surface must be thrown away and rebuilt; [ExoPreviewSurface]
     *  keys its SurfaceView on this, so a new value means a brand-new [Surface]. */
    val surfaceGeneration: StateFlow<Int> = flows.surfaceGeneration
    override val surfaceResetToken: StateFlow<Int> get() = surfaceGeneration
    override val hasAttachedSurface: Boolean get() = lifecycle.surface != null
    override val currentMeta: StateFlow<MediaMeta> = flows.currentMeta.asStateFlow()
    override val isLiveContent: Boolean = true
    /** The provider refuses every one of its own signed segment URLs ([SegmentRefusals]); ExoPlayer cannot recover, mpv can. One-shot
     *  per load, collected by the ViewModel exactly like [noVideoDetected]. */
    override val segmentsRefused: StateFlow<Boolean> = flows.segmentsRefused
    /** Video frame rate of the current live stream, or null while unknown. */
    override val videoFps: StateFlow<Float?> = flows.videoFps.asStateFlow()
    /** The channel playing and the best picture of it this TV can play, for its quality badge. */
    override val livePicture: StateFlow<LivePicture?> = flows.livePicture.asStateFlow()
    override val livePlaying: kotlinx.coroutines.flow.Flow<Boolean> get() = isPlaying

    // Live auto-reconnect: a channel that DID play and then errors/stalls (provider hiccup / Wi-Fi blip)
    // re-fetches from the live edge instead of dead-ending. A channel that NEVER opened keeps the old
    // ERROR (so the VM falls back to mpv). tune.retryCount resets whenever playback goes healthy again.
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Scope for the reconnect URL-provider (awaiting its suspend freshUrl() off-main, then reloading on main). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** URL the preview is currently on (null when stopped) — lets the VM skip a redundant reload. */
    val currentUrl: String? get() = session.currentUrl
    override val hasActiveStream: Boolean get() = session.currentUrl != null
    override val currentMediaUrl: String? get() = session.currentUrl
    override val currentMediaContentKey: String? get() = if (session.currentUrl != null) flows.currentMeta.value.contentKey else null
    /** Actual media-source route for the current load, including runtime `.ts` -> HLS detection. */
    override val isHlsStream: Boolean get() = session.activeIsHls
    /** How many of those waits this tune has been through. The ViewModel's open deadline restarts while
     *  this moves, so the attempt made *after* a wait gets a full deadline of its own instead of
     *  inheriting the seconds left over from the refused one. */
    override val providerBackOffsSpent: Int get() = session.tune.providerBackOffs

    /**
     * Reconnect URL provider — set ONLY when the current item's URL is short-lived and must be
     * re-minted on reconnect (Stalker live). Before a reconnect/HUD-retry reload, the
     * engine awaits this; a null provider or null result → replay [currentUrl] as-is (M3U/Xtream,
     * whose URLs are stable). Installed/cleared by `LiveViewModel` on each tune.
     */
    @Volatile override var reconnectUrlProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null

    private val lifecycle: LiveExoLifecycle = LiveExoLifecycle(
        context = context,
        mainHandler = mainHandler,
        fastStart = fastStart,
        currentUrl = { session.currentUrl },
        currentTune = { session.tune },
        state = { flows.state },
        buffering = { flows.buffering },
        audioOnly = { flows.audioOnly },
        pictureAt = { flows.pictureAt },
        surfaceGeneration = { flows.surfaceGeneration },
        httpStack = { httpStack },
        settingsAndAudio = { settingsAndAudio },
        healthWatchdogs = { healthWatchdogs },
        listener = { observers.listener },
        analytics = { observers.analytics },
        onEnsureFpsMeasurement = { liveStreamInfo.ensureFpsMeasurement() },
        onCancelOpenProgressStall = { healthWatchdogs.cancelOpenProgressStall() },
        onFailTerminally = { reason, failure -> recoveryLadder.failTerminally(reason, failure) },
        onRebuildDecoderAndSurface = { recoveryLadder.rebuildDecoderAndSurface() },
        onSurfaceAttached = { trackControls.onSurfaceAttached() },
    )

    private val liveStreamInfo: LiveStreamInfo = LiveStreamInfo(
        player = { lifecycle.player },
        mainHandler = { mainHandler },
        streamChips = { flows.streamChips },
        videoFps = { flows.videoFps },
        activeRoute = { session.activeRoute },
        tune = { session.tune },
        hwDecodingEnabled = { settingsAndAudio.hwDecodingEnabled },
        audioWatchdog = { healthWatchdogs.audioWatchdog },
        surroundMode = { settingsAndAudio.surroundMode },
        builtLoadControl = { settingsAndAudio.builtLoadControl },
        effectivePrerollSecs = { settingsAndAudio.effectivePrerollSecs() },
        prerollOverrideSecs = { settingsAndAudio.prerollOverrideSecs },
        currentUrl = { session.currentUrl },
        measuredStatsEnabled = { settingsAndAudio.measuredStatsEnabled },
        autoFrameRateEnabled = { lifecycle.autoFrameRateEnabled },
    )

    private val httpStack: LiveHttpStack = LiveHttpStack(
        streamingHttp = streamingHttp,
        mainHandler = { mainHandler },
        currentUrl = { session.currentUrl },
        currentTune = { session.tune },
        currentContentKey = { flows.currentMeta.value.contentKey },
        currentDrm = { session.currentDrm },
        currentManifestType = { session.currentManifestType },
        effectiveLiveBufferSecs = { settingsAndAudio.effectiveLiveBufferSecs() },
        activeRoute = { session.activeRoute },
        setActiveRoute = { session.activeRoute = it },
        isLiveContent = { isLiveContent },
        preferSdr = { settingsAndAudio.preferSdr },
        connections = { lifecycle.connections },
        connectionOwner = { lifecycle.connectionOwner },
        load = { lifecycle.load },
        throughputTracker = { liveStreamInfo.throughputTracker },
        onResponseDeadlineMissed = { recoveryLadder.onResponseDeadlineMissed(it) },
        onFailTerminally = { reason, failure -> recoveryLadder.failTerminally(reason, failure) },
    )

    private val settingsAndAudio: LiveSettingsAndAudio = LiveSettingsAndAudio(
        context = context,
        settingsRepo = settings,
        connectivityNow = connectivity,
        playbackPrefs = playbackPrefs,
        player = { lifecycle.player },
        scope = { scope },
        currentUrl = { session.currentUrl },
        currentMeta = { flows.currentMeta },
        currentTune = { session.tune },
        engineId = { engineId },
        volume = { flows.volume },
        videoQualityPick = { flows.videoQualityPick },
        audioDelayMs = { flows.audioDelayMs },
        audioDelayRemembered = { flows.audioDelayRemembered },
        throughputTracker = { liveStreamInfo.throughputTracker },
        httpStack = { httpStack },
        prefsKey = { trackControls.prefsKey() },
        applyRememberedPrefs = { key, volumeOnly -> trackControls.applyRememberedPrefs(key, volumeOnly) },
        onResetWatchdogsAndReleasePlayer = {
            healthWatchdogs.audioWatchdog.reset()
            healthWatchdogs.cancelStallProgressHealthy()
            lifecycle.letPlayerGo()
        },
        onReplayAfterSettingChange = { url, wasMuted, meta, ua, preroll, headers ->
            play(
                url, wasMuted, meta, ua, preroll, session.tunedLiveBufferOverride, headers, session.tunedDrmConfig,
                session.tunedManifestType, session.tunedDirectSource,
            )
        },
    )

    private val trackControls: LiveTrackControls = LiveTrackControls(
        playbackPrefs = playbackPrefs,
        player = { lifecycle.player },
        surface = { lifecycle.surface },
        mainHandler = { mainHandler },
        scope = { scope },
        currentUrl = { session.currentUrl },
        lastTunedUrl = { session.lastTunedUrl },
        currentMeta = { flows.currentMeta },
        currentTune = { session.tune },
        audioOnly = { flows.audioOnly },
        audioOnlyMedia = { flows.audioOnlyMedia },
        zoomMode = { flows.zoomMode },
        volume = { flows.volume },
        audioDelayRemembered = { flows.audioDelayRemembered },
        audioCount = { flows.audioCount },
        subCount = { flows.subCount },
        cues = { flows.cues },
        subtitleOn = { flows.subtitleOn },
        audioUnsupported = { flows.audioUnsupported },
        videoQualities = { flows.videoQualities },
        audioWatchdog = { healthWatchdogs.audioWatchdog },
        isMuted = { settingsAndAudio.muted },
        builtTunneled = { settingsAndAudio.builtTunneled },
        prefSubLang = { settingsAndAudio.prefSubLang },
        adjustVolume = { settingsAndAudio.adjustVolume(it) },
        applyAudioDelay = { settingsAndAudio.applyAudioDelay(it) },
        applyMute = { settingsAndAudio.applyMute() },
        ensureQualityPick = { settingsAndAudio.ensureQualityPick(it) },
    )

    private val liveProviderBackOff: LiveProviderBackOff = LiveProviderBackOff(
        context = context,
        player = { lifecycle.player },
        mainHandler = { mainHandler },
        currentUrl = { session.currentUrl },
        currentTune = { session.tune },
        state = { flows.state },
        isPlaying = { flows.isPlaying },
        buffering = { flows.buffering },
        error = { flows.error },
        errorInfo = { flows.errorInfo },
        providerBackOff = { flows.providerBackOff },
        onCancelOpenWatchdog = { healthWatchdogs.cancelOpenWatchdog() },
        onShowReopening = { recoveryLadder.showReopening() },
        onReopenLater = { p, url, messageUrl, delayMs -> recoveryLadder.reopenLater(p, url, messageUrl, delayMs) },
        onReopen = { p, url, messageUrl -> recoveryLadder.reopen(p, url, messageUrl) },
    )

    private val healthWatchdogs: LiveHealthWatchdogs = LiveHealthWatchdogs(
        context = context,
        connectivity = connectivity,
        settingsScope = { settingsAndAudio.settingsScope },
        player = { lifecycle.player },
        mainHandler = { mainHandler },
        currentUrl = { session.currentUrl },
        currentMeta = { flows.currentMeta },
        currentTune = { session.tune },
        state = { flows.state },
        buffering = { flows.buffering },
        error = { flows.error },
        errorInfo = { flows.errorInfo },
        stalledSinceMs = { flows.stalledSinceMs },
        audioOnly = { flows.audioOnly },
        noVideoDetected = { flows.noVideoDetected },
        smoothnessHint = { flows.smoothnessHint },
        startBuffer = lifecycle.startBuffer,
        pulse = { lifecycle.pulse },
        liveStreamInfo = { liveStreamInfo },
        settingsAndAudio = { settingsAndAudio },
        onReconnect = { reason, immediate -> recoveryLadder.reconnect(reason, immediate = immediate) },
        onFailLoad = { reason -> recoveryLadder.failLoad(reason) },
        onRebuildDecoderAndRetry = { recoveryLadder.rebuildDecoderAndRetry(it) },
        onRebuildDecoderAndSurface = { recoveryLadder.rebuildDecoderAndSurface() },
    )

    private val recoveryLadder: LiveRecoveryLadder = LiveRecoveryLadder(
        context = context,
        diagnostics = diagnostics,
        mainHandler = mainHandler,
        scope = { scope },
        flows = flows,
        session = session,
        reconnectUrlProvider = { reconnectUrlProvider },
        receivingData = { receivingData },
        lifecycle = { lifecycle },
        liveStreamInfo = { liveStreamInfo },
        httpStack = { httpStack },
        settingsAndAudio = { settingsAndAudio },
        trackControls = { trackControls },
        liveProviderBackOff = { liveProviderBackOff },
        healthWatchdogs = { healthWatchdogs },
    )

    private val observers: LiveExoObservers = LiveExoObservers(
        mainHandler = mainHandler,
        diagnostics = diagnostics,
        flows = flows,
        session = session,
        isLiveContent = isLiveContent,
        lifecycle = { lifecycle },
        liveStreamInfo = { liveStreamInfo },
        httpStack = { httpStack },
        settingsAndAudio = { settingsAndAudio },
        trackControls = { trackControls },
        liveProviderBackOff = { liveProviderBackOff },
        healthWatchdogs = { healthWatchdogs },
        recoveryLadder = { recoveryLadder },
        onUpdateLivePicture = { tuneSession.updateLivePicture() },
    )

    private val tuneSession: LiveTuneSession = LiveTuneSession(
        streamingHttp = streamingHttp,
        diagnostics = diagnostics,
        scope = { scope },
        engineId = { engineId },
        flows = flows,
        session = session,
        reconnectUrlProvider = { reconnectUrlProvider },
        lifecycle = { lifecycle },
        liveStreamInfo = { liveStreamInfo },
        httpStack = { httpStack },
        settingsAndAudio = { settingsAndAudio },
        trackControls = { trackControls },
        liveProviderBackOff = { liveProviderBackOff },
        healthWatchdogs = { healthWatchdogs },
        recoveryLadder = { recoveryLadder },
    )

    init {
        settingsAndAudio.startCollectors()
        healthWatchdogs.startConnectivityObserver()
        if (liveQuality != null) scope.launch { liveQuality.watch(livePicture, flows.isPlaying) }
    }

    /** Technical readout for the stream-info overlay, from the active ExoPlayer formats. */
    override suspend fun streamInfo(): List<StreamInfoRow> = liveStreamInfo.streamInfo()
    override fun refreshStreamChips() = liveStreamInfo.ensureFpsMeasurement()
    override fun setBitrateTrackingEnabled(enabled: Boolean) = liveStreamInfo.throughputTracker.setEnabled(enabled && settingsAndAudio.measuredStatsEnabled)

    /**
     * Turns the fully configured builder into the player, on every (re)build. A unit test replaces it to
     * add Media3's fake clock or to hand back a test player.
     */
    internal var playerFactory: (ExoPlayer.Builder) -> ExoPlayer
        get() = lifecycle.playerFactory
        set(value) { lifecycle.playerFactory = value }

    /** The fallback ladder has given up on this channel — there is no rung left, or the whole tune ran
     *  out of time. Same terminal failure as the engine's own, so the HUD shows an error instead of a
     *  spinner that will never clear. */
    override fun abandon(reason: String) = recoveryLadder.failLoad(reason)

    /** ExoPlayer cannot play this stream's content (see [LivePreviewPolicies.isContentFailure]): the other engine should
     *  have it, whatever the tune's opening budget says. */
    override val contentBroken: Boolean get() = session.tune.contentBroken

    /**
     * A channel that has played is mid-way through this engine's own reconnect ladder: it has not given
     * up and has attempts left. Abandoning it then (see [LiveTuneController]) would cut that ladder off.
     */
    override val stillReconnecting: Boolean
        get() = session.tune.hasPlayed && !session.tune.gaveUp && currentUrl != null &&
            !recoveryLadder.ladderSpent(android.os.SystemClock.elapsedRealtime())

    /**
     * Bytes arrived from the network in the last [RECENT_BYTES_MS]: a stalled stream that is receiving
     * data is coming back, one that is not may be dead.
     */
    override val receivingData: Boolean
        get() = android.os.SystemClock.elapsedRealtime() - liveStreamInfo.throughputTracker.lastBytesAtMs < RECENT_BYTES_MS

    /** The error on screen is final for this tune; only opening the channel again asks afresh. */
    override val terminal: Boolean get() = session.tune.terminal && flows.state.value == State.ERROR

    /** Attach the preview SurfaceView's surface, or null when it's destroyed. */
    fun setSurface(s: Surface?) = lifecycle.setSurface(s)
    override fun attachSurface(surface: Surface) = setSurface(surface)
    override fun detachSurface() = setSurface(null)

    /**
     * Returns once the preview has shown a picture and kept it for a moment, or cannot show one, or after
     * [limitMs]. A decoder that is moved to another surface while it starts can hang for good on some TVs, so
     * the full-screen player opens after that. At once for a picture that is already there.
     */
    override suspend fun awaitPicture(limitMs: Long) = lifecycle.awaitPicture(limitMs)

    /** Whether the preview shows a picture; only for the log. */
    override val hasPicture: Boolean get() = lifecycle.hasPicture

    /** For tests: how long a player may stay silent. */
    internal var stuckAfterMs: Long
        get() = lifecycle.stuckAfterMs
        set(value) { lifecycle.stuckAfterMs = value }

    /** Enable/disable Media3's own Surface.setFrameRate mechanism. This is separate from the window-level
     *  [FrameRateController], so both must follow the same user setting. */
    override fun setAutoFrameRateEnabled(enabled: Boolean) = lifecycle.setAutoFrameRateEnabled(enabled)

    /** Detach [surface] only if it's still the surface in use. A surface-generation bump swaps one SurfaceView
     *  for another, and the outgoing view's `surfaceDestroyed` can land after the incoming view's
     *  `surfaceCreated` — a plain `setSurface(null)` would then throw away the good new surface. */
    override fun detachSurface(surface: Surface) = lifecycle.detachSurface(surface)

    /** Fully release the ExoPlayer instance (and its MediaCodec) — used when leaving a UHD channel so the
     *  4K hardware decoder is handed back cleanly instead of parked/reused, and recreate the surface with
     *  it (see [LiveExoLifecycle.recreateSurface]). */
    override fun releaseDecoderForUhd() = lifecycle.releaseDecoderForUhd()

    override fun play(request: PlaybackRequest) = play(
        request.url, request.muted, request.meta, request.userAgent, request.livePrerollSecsOverride,
        request.liveBufferOverride, request.httpHeaders, request.drmConfig, request.manifestType, request.directSource,
    )

    /** Start (or switch to) [url] as a muted/unmuted preview. Never throws — a stream ExoPlayer can't set
     *  up just falls back to the channel logo (the full mpv player can still play it). [meta] populates the
     *  full-screen HUD title when this preview is promoted. [userAgent] is the per-source custom UA.
     *  [prerollSecsOverride] = the tuned channel's playlist "Pre-buffer" override in seconds; null follows
     *  the global setting. */
    fun play(
        url: String,
        muted: Boolean,
        meta: MediaMeta = MediaMeta(),
        userAgent: String? = null,
        prerollSecsOverride: Int? = null,
        liveBufferOverride: LiveBuffer.Override? = null,
        httpHeaders: String? = null,
        drmConfig: String? = null,
        manifestType: String? = null,
        directSource: String? = null,
    ) = tuneSession.play(
        url, muted, meta, userAgent, prerollSecsOverride, liveBufferOverride, httpHeaders, drmConfig,
        manifestType, directSource,
    )

    /**
     * Notified when the audio watchdog has forced this session to stereo, with a message to show the
     * user. Set by whoever owns the UI; a null callback means the fallback still happens silently
     * (getting sound back matters more than announcing it).
     */
    var onAudioFallback: (() -> Unit)?
        get() = settingsAndAudio.onAudioFallback
        set(value) { settingsAndAudio.onAudioFallback = value }

    /**
     * Cap the video this engine will select, or null for no cap.
     *
     * Multiview's real ceiling is the device's hardware decoders, not the provider: four 1080p tiles
     * ask more of cheap TV silicon than it has. Asking a tile for a lower HLS variant is one of only
     * two mitigations left open (the other is failing that tile honestly), so this exists to be
     * set per tile — harder on the tiles that do not have the sound.
     *
     * Applied immediately and re-applied after every player rebuild.
     */
    override fun setMaxVideoHeight(maxHeightPx: Int?) = settingsAndAudio.setMaxVideoHeight(maxHeightPx)

    /** The Quality menu: [height] for this channel, or null for Auto (the Settings limit). */
    override fun selectVideoQuality(height: Int?) = settingsAndAudio.selectVideoQuality(height)

    /** Multiview tiles never tunnel (several tunneled decoders at once is what cheap TVs fail at). */
    fun setTunnelingAllowed(allowed: Boolean) = settingsAndAudio.setTunnelingAllowed(allowed)

    /** Which instance this is, so several engines' lines can be told apart in one log. */
    private val engineId: String get() = Integer.toHexString(System.identityHashCode(this))

    override fun setMuted(muted: Boolean) = settingsAndAudio.setMuted(muted)
    override fun onAppBackgrounded() = tuneSession.onAppBackgrounded()
    override fun onAppForegrounded() = tuneSession.onAppForegrounded()
    override fun discardBackgroundRestore() = tuneSession.discardBackgroundRestore()
    override fun livePositionMs(): Long = lifecycle.player?.currentPosition?.coerceAtLeast(0L) ?: 0L
    override fun stop() = tuneSession.stop()
    override fun release() = tuneSession.release()

    /** Decoder rebuilds this load has started; a new one is the tune still trying (see [LiveExoWatchdog]). */
    override val decoderRebuildsSpent: Int get() = session.tune.decoderRebuilds

    // --- Audio Mode: keep audio playing, release the video surface ---
    override fun enterAudioOnly() = trackControls.enterAudioOnly()
    override fun exitAudioOnly() = trackControls.exitAudioOnly()

    // --- PlaybackEngine controls (full-screen HUD) ---
    override fun togglePlayPause() = tuneSession.togglePlayPause()
    override fun setZoomMode(mode: ZoomMode) = trackControls.setZoomMode(mode)
    override fun adjustVolume(delta: Int) = settingsAndAudio.adjustVolume(delta)
    override fun audioDelayAvailable() = settingsAndAudio.audioDelayAvailable()
    override fun adjustAudioDelay(deltaMs: Int) = settingsAndAudio.adjustAudioDelay(deltaMs)
    override fun toggleRememberAudioDelay() = settingsAndAudio.toggleRememberAudioDelay()
    override fun setZoomModeByUser(mode: ZoomMode) = trackControls.setZoomModeByUser(mode)
    override fun adjustVolumeByUser(delta: Int) = settingsAndAudio.adjustVolumeByUser(delta)
    override fun toggleMute() = settingsAndAudio.toggleMute()
    override fun retry() = tuneSession.retry()
    override fun selectAudio(id: Int) = trackControls.selectAudio(id)
    override fun selectSubtitle(id: Int) = trackControls.selectSubtitle(id)
    override fun disableSubtitles() = trackControls.disableSubtitles()
    override fun audioTracks(): List<TrackOption> = trackControls.audioTracks()
    override fun textTracks(): List<TrackOption> = trackControls.textTracks()
}
