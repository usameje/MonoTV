package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.datasource.okhttp.OkHttpDataSource
import tv.own.owntv.core.player.PlayerBudget
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.settings.LiveBuffer
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.Renderer
import androidx.media3.exoplayer.hls.DefaultHlsExtractorFactory
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.video.MediaCodecVideoRenderer
import androidx.media3.exoplayer.video.VideoFrameMetadataListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import tv.own.owntv.core.network.HttpClient
import java.util.Locale
import tv.own.owntv.core.drm.toMediaDrmConfiguration
import tv.own.owntv.core.network.StreamHeaders
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.home.mono.LiveQualityRecorder
import tv.own.owntv.core.timeshift.TimeshiftServer
import tv.own.owntv.player.LivePreviewPolicies.AUDIO_ONLY_CONFIRM_MS
import tv.own.owntv.player.LivePreviewPolicies.CLIP_SIGNATURES
import tv.own.owntv.player.LivePreviewPolicies.CONTENT_FAILURE_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.DECODER_EXHAUSTED_REASON
import tv.own.owntv.player.LivePreviewPolicies.DECODER_REBUILD_DELAY_MS
import tv.own.owntv.player.LivePreviewPolicies.FAIRPLAY_REASON
import tv.own.owntv.player.LivePreviewPolicies.FLAP_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.FLAP_MIN_PROGRESS_MS
import tv.own.owntv.player.LivePreviewPolicies.FLAP_WINDOW_MS
import tv.own.owntv.player.LivePreviewPolicies.FREEZE_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.FRESH_SURFACE_WAIT_MS
import tv.own.owntv.player.LivePreviewPolicies.FROZEN_LIMIT
import tv.own.owntv.player.LivePreviewPolicies.HANGING_ON_SURFACE_MS
import tv.own.owntv.player.LivePreviewPolicies.HANGING_ON_ZAP_MS
import tv.own.owntv.player.LivePreviewPolicies.HEALTHY_MS
import tv.own.owntv.player.LivePreviewPolicies.HEALTH_LOG_EVERY
import tv.own.owntv.player.LivePreviewPolicies.HLS_DEADLINE_MISSES_TO_RECONNECT
import tv.own.owntv.player.LivePreviewPolicies.HLS_TIMESTAMP_ALIGN_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.HTTP_TOO_MANY_REQUESTS
import tv.own.owntv.player.LivePreviewPolicies.LIVE_CONNECT_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.LOW_RAM_TARGET_BYTES
import tv.own.owntv.player.LivePreviewPolicies.MAX_PROVIDER_BACKOFFS
import tv.own.owntv.player.LivePreviewPolicies.MAX_RECONNECTS
import tv.own.owntv.player.LivePreviewPolicies.MAX_RETIRED
import tv.own.owntv.player.LivePreviewPolicies.MAX_VOLUME
import tv.own.owntv.player.LivePreviewPolicies.MIN_PROVIDER_SENTENCE
import tv.own.owntv.player.LivePreviewPolicies.NO_VIDEO_TIMEOUT_MS
import tv.own.owntv.player.LivePreviewPolicies.OPEN_STUCK_POLLS
import tv.own.owntv.player.LivePreviewPolicies.PICTURE_SETTLE_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_MIN_GROWTH_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_OPEN_GRACE_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_POLL_MS
import tv.own.owntv.player.LivePreviewPolicies.PREROLL_STUCK_POLLS
import tv.own.owntv.player.LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS
import tv.own.owntv.player.LivePreviewPolicies.PROGRESS_CHECK_MS
import tv.own.owntv.player.LivePreviewPolicies.RECENT_BYTES_MS
import tv.own.owntv.player.LivePreviewPolicies.RECONNECT_GIVE_UP_MS
import tv.own.owntv.player.LivePreviewPolicies.RESPONSE_DEADLINE_MS
import tv.own.owntv.player.LivePreviewPolicies.SESSION_BUSY_RETRY_MS
import tv.own.owntv.player.LivePreviewPolicies.SESSION_RELEASE_MS
import tv.own.owntv.player.LivePreviewPolicies.STALL_MS
import tv.own.owntv.player.LivePreviewPolicies.SURFACE_WAIT_MS
import tv.own.owntv.player.LivePreviewPolicies.TARGET_BUFFER_BYTES
import tv.own.owntv.player.LivePreviewPolicies.TUNNEL_FAILURE_CODES
import tv.own.owntv.player.LivePreviewPolicies.edgeRefusalRetryDelayMs
import tv.own.owntv.player.LivePreviewPolicies.hlsHttpReconnectDelayMs
import tv.own.owntv.player.LivePreviewPolicies.httpStatusOf
import tv.own.owntv.player.LivePreviewPolicies.isAnswerAfterOutage
import tv.own.owntv.player.LivePreviewPolicies.isContentFailure
import tv.own.owntv.player.LivePreviewPolicies.isDashResponse
import tv.own.owntv.player.LivePreviewPolicies.isDecoderExhausted
import tv.own.owntv.player.LivePreviewPolicies.isDecoderFailure
import tv.own.owntv.player.LivePreviewPolicies.isFormatFailure
import tv.own.owntv.player.LivePreviewPolicies.isHlsResponse
import tv.own.owntv.player.LivePreviewPolicies.reconnectDelayMs
import tv.own.owntv.player.LivePreviewPolicies.retriesOutageForever
import tv.own.owntv.player.LivePreviewPolicies.retryAfterSecs
import tv.own.owntv.player.LivePreviewPolicies.routeFor
import tv.own.owntv.player.LivePreviewPolicies.shouldTryDirectSource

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
) : PlaybackEngine {

    private val startBuffer = LiveStartBuffer(fastStart)

    /** Everything this tune must forget when the next channel starts — see [TuneState]. One assignment
     *  in [play] resets the lot, which is what stops a field being left out of the reset by accident. */
    @Volatile private var tune = TuneState()

    /**
     * The OS reported critical memory pressure. A built LoadControl cannot shrink, so the next tune
     * rebuilds the player with the low-RAM byte target (the same check that rebuilds on a changed
     * buffer setting); the channel playing now is left alone rather than cut. Lasts for the life of
     * this engine — a device that hit critical pressure once is likely to again.
     */
    fun onMemoryPressure() = settingsAndAudio.onMemoryPressure()

    /** The pre-roll the current tune is waiting on, in seconds. A caller timing the open has to add this:
     *  a 10 s pre-buffer legitimately delays the first frame by ~10 s before anything is wrong. */
    val activePrerollSecs: Int get() = settingsAndAudio.activePrerollSecs
    enum class State { IDLE, LOADING, PLAYING, ERROR }

    init { LiveDiagnosticsLog.init(context) }

    private var player: ExoPlayer? = null
    /** Media3 independently sends Surface.setFrameRate hints unless explicitly disabled. Keep that path
     *  tied to OwnTV's AFR toggle too; the default preview/in-pane state must never switch the display. */
    @Volatile private var autoFrameRateEnabled = false
    private val _videoQualities = MutableStateFlow<List<Int>>(emptyList())
    override val videoQualities: StateFlow<List<Int>> = _videoQualities.asStateFlow()
    private val _videoQualityPick = MutableStateFlow<Int?>(null)
    override val videoQualityPick: StateFlow<Int?> = _videoQualityPick.asStateFlow()
    /** Device memory budget, resolved once and reused across player rebuilds (see [build]). */
    private var playerBudget: PlayerBudget? = null
    private var surface: Surface? = null

    private val _state = MutableStateFlow(State.IDLE)
    val state: StateFlow<State> = _state.asStateFlow()
    // PAR-corrected display aspect (w/h) + native pixel (w, h), used by ExoPreviewSurface's zoom/letterbox
    // sizing (see Modifier.videoZoom). Mirrors OwnTVPlayer._videoAspect/_videoSize so live-on-ExoPlayer
    // zooms identically to live-on-mpv / VOD.
    private val _videoAspect = MutableStateFlow<Float?>(null)
    val videoAspect: StateFlow<Float?> = _videoAspect.asStateFlow()
    private val _videoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    val videoSize: StateFlow<Pair<Int, Int>?> = _videoSize.asStateFlow()
    // Up-to-4 mini stream chips for the preview pane / player top bar: aspect · resolution · fps · audio.
    private val _streamChips = MutableStateFlow<List<String>>(emptyList())
    override val streamChips: StateFlow<List<String>> = _streamChips.asStateFlow()
    // This engine IS ExoPlayer — static first chip for the fullscreen top bar.
    override val engineChip: StateFlow<String?> = MutableStateFlow("EXO")

    // --- PlaybackEngine: lets the full-screen HUD drive a promoted preview (play/pause, state, volume) ---
    private val _isPlaying = MutableStateFlow(false)
    override val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()
    private val _buffering = MutableStateFlow(false)
    override val buffering: StateFlow<Boolean> = _buffering.asStateFlow()
    private val _error = MutableStateFlow<PlaybackFailure?>(null)
    override val error: StateFlow<PlaybackFailure?> = _error.asStateFlow()
    private val _errorInfo = MutableStateFlow<ErrorInfo?>(null)
    override val errorInfo: StateFlow<ErrorInfo?> = _errorInfo.asStateFlow()
    private val _videoRes = MutableStateFlow<String?>(null)
    override val videoRes: StateFlow<String?> = _videoRes.asStateFlow()
    private val _volume = MutableStateFlow(100)
    override val volume: StateFlow<Int> = _volume.asStateFlow()
    private val _audioDelayMs = MutableStateFlow(0)
    override val audioDelayMs: StateFlow<Int> = _audioDelayMs.asStateFlow()
    private val _audioDelayTunneled = MutableStateFlow(false)
    override val audioDelayTunneled = _audioDelayTunneled.asStateFlow()
    private val _audioDelayRemembered = MutableStateFlow(false)
    override val audioDelayRemembered: StateFlow<Boolean> = _audioDelayRemembered.asStateFlow()
    private val _zoomMode = MutableStateFlow(ZoomMode.FIT)
    override val zoomMode: StateFlow<ZoomMode> = _zoomMode.asStateFlow()
    private val _audioCount = MutableStateFlow(0)
    override val audioCount: StateFlow<Int> = _audioCount.asStateFlow()
    private val _subCount = MutableStateFlow(0)
    override val subCount: StateFlow<Int> = _subCount.asStateFlow()
    // Subtitle cues + an "on" flag. The Compose surface mounts a SubtitleView ONLY while [subtitleOn] (else
    // any overlaid view knocks the SurfaceView off the hardware-overlay path and stutters 4K — same as VOD).
    private val _cues = MutableStateFlow<List<androidx.media3.common.text.Cue>>(emptyList())
    val cues: StateFlow<List<androidx.media3.common.text.Cue>> = _cues.asStateFlow()
    private val _subtitleOn = MutableStateFlow(false)
    val subtitleOn: StateFlow<Boolean> = _subtitleOn.asStateFlow()
    // True when the stream HAS audio but ExoPlayer can decode NONE of it (e.g. AC3/E-AC3/DTS on a device
    // without that decoder) — the VM hands such a stream to mpv (FFmpeg decodes everything) so it isn't silent.
    private val _audioUnsupported = MutableStateFlow(false)
    val audioUnsupported: StateFlow<Boolean> = _audioUnsupported.asStateFlow()
    /** With [audioUnsupported]: the device has a decoder for the sound, only its advertised limits are exceeded. */
    val audioBeyondLimitsOnly: Boolean get() = trackControls.audioBeyondLimitsOnly
    private val _audioRuns = MutableStateFlow(false)
    /** This tune's sound has really been played by the audio output. */
    val audioRuns: StateFlow<Boolean> = _audioRuns.asStateFlow()
    // One-shot per load: audio/position is progressing normally and a video track exists, but ExoPlayer has
    // never rendered a single frame of it — the "audio plays, no picture" case the freeze/frame watchdogs
    // below can't see (they only catch a freeze AFTER frames were once seen, or a total position stall).
    // The VM observes this to try the existing mpv fallback once; legitimate audio-only streams never have
    // a video track, so they never set this.
    private val _noVideoDetected = MutableStateFlow(false)
    val noVideoDetected: StateFlow<Boolean> = _noVideoDetected.asStateFlow()
    // --- Audio Mode: keep audio playing, release the video surface ---
    private val _audioOnly = MutableStateFlow(false)
    override val audioOnly: StateFlow<Boolean> = _audioOnly.asStateFlow()
    private val _audioOnlyMedia = MutableStateFlow(false)
    /** This channel carries no video track — a radio station. See [PlaybackEngine.audioOnlyMedia]. */
    override val audioOnlyMedia: StateFlow<Boolean> = _audioOnlyMedia.asStateFlow()
    // Set true once this tune is observed to be UHD (>1080p). Cheap panels (e.g. some Hisense) leak the 4K
    // hardware decoder if it's merely parked/reused (ExoPlayer's normal stop) instead of fully released —
    // every later channel then waits ~20 s for a decoder slot until the TV reboots. So when we LEAVE a UHD
    // channel via stop() (Back / exit fullscreen / background / leaving the list) we fully release+rebuild
    // the ExoPlayer so its MediaCodec is handed back cleanly. Deliberately NOT triggered from play(): that
    // path is also the preview-pane re-tune on every focus, and rebuilding there churns 4K previews and
    // pushes borderline streams into the mpv fallback. Scoped to UHD only — SD/HD keeps the fast reuse path.
    @Volatile private var sawUhd = false

    private val _currentMeta = MutableStateFlow(MediaMeta())
    override val currentMeta: StateFlow<MediaMeta> = _currentMeta.asStateFlow()
    override val isLiveContent: Boolean = true

    /** URL the preview is currently on (null when stopped) — lets the VM skip a redundant reload. */
    var currentUrl: String? = null
        private set

    private val liveStreamInfo: LiveStreamInfo = LiveStreamInfo(
        player = { player },
        mainHandler = { mainHandler },
        streamChips = { _streamChips },
        videoFps = { _videoFps },
        activeRoute = { activeRoute },
        tune = { tune },
        hwDecodingEnabled = { settingsAndAudio.hwDecodingEnabled },
        audioWatchdog = { audioWatchdog },
        surroundMode = { settingsAndAudio.surroundMode },
        builtLoadControl = { settingsAndAudio.builtLoadControl },
        effectivePrerollSecs = { settingsAndAudio.effectivePrerollSecs() },
        prerollOverrideSecs = { settingsAndAudio.prerollOverrideSecs },
        currentUrl = { currentUrl },
        measuredStatsEnabled = { settingsAndAudio.measuredStatsEnabled },
        autoFrameRateEnabled = { autoFrameRateEnabled },
    )

    private val httpStack: LiveHttpStack = LiveHttpStack(
        streamingHttp = streamingHttp,
        mainHandler = { mainHandler },
        currentUrl = { currentUrl },
        currentTune = { tune },
        currentContentKey = { _currentMeta.value.contentKey },
        currentDrm = { currentDrm },
        currentManifestType = { currentManifestType },
        effectiveLiveBufferSecs = { settingsAndAudio.effectiveLiveBufferSecs() },
        activeRoute = { activeRoute },
        setActiveRoute = { activeRoute = it },
        isLiveContent = { isLiveContent },
        preferSdr = { settingsAndAudio.preferSdr },
        connections = { connections },
        connectionOwner = { connectionOwner },
        load = { load },
        throughputTracker = { liveStreamInfo.throughputTracker },
        onResponseDeadlineMissed = ::onResponseDeadlineMissed,
        onFailTerminally = ::failTerminally,
    )

    private val settingsAndAudio: LiveSettingsAndAudio = LiveSettingsAndAudio(
        context = context,
        settingsRepo = settings,
        connectivityNow = connectivity,
        playbackPrefs = playbackPrefs,
        player = { player },
        scope = { scope },
        currentUrl = { currentUrl },
        currentMeta = { _currentMeta },
        currentTune = { tune },
        engineId = { engineId },
        volume = { _volume },
        videoQualityPick = { _videoQualityPick },
        audioDelayMs = { _audioDelayMs },
        audioDelayRemembered = { _audioDelayRemembered },
        throughputTracker = { liveStreamInfo.throughputTracker },
        httpStack = { httpStack },
        prefsKey = { trackControls.prefsKey() },
        applyRememberedPrefs = { key, volumeOnly -> trackControls.applyRememberedPrefs(key, volumeOnly) },
        onResetWatchdogsAndReleasePlayer = {
            audioWatchdog.reset()
            mainHandler.removeCallbacks(stallWatchdog)
            mainHandler.removeCallbacks(progressWatchdog)
            mainHandler.removeCallbacks(healthyReset)
            letPlayerGo()
        },
        onReplayAfterSettingChange = { url, wasMuted, meta, ua, preroll, headers ->
            play(
                url, wasMuted, meta, ua, preroll, tunedLiveBufferOverride, headers, tunedDrmConfig,
                tunedManifestType, tunedDirectSource,
            )
        },
    )

    private val trackControls: LiveTrackControls = LiveTrackControls(
        playbackPrefs = playbackPrefs,
        player = { player },
        surface = { surface },
        mainHandler = { mainHandler },
        scope = { scope },
        currentUrl = { currentUrl },
        lastTunedUrl = { lastTunedUrl },
        currentMeta = { _currentMeta },
        currentTune = { tune },
        audioOnly = { _audioOnly },
        audioOnlyMedia = { _audioOnlyMedia },
        zoomMode = { _zoomMode },
        volume = { _volume },
        audioDelayRemembered = { _audioDelayRemembered },
        audioCount = { _audioCount },
        subCount = { _subCount },
        cues = { _cues },
        subtitleOn = { _subtitleOn },
        audioUnsupported = { _audioUnsupported },
        videoQualities = { _videoQualities },
        audioWatchdog = { audioWatchdog },
        isMuted = { settingsAndAudio.muted },
        builtTunneled = { settingsAndAudio.builtTunneled },
        prefSubLang = { settingsAndAudio.prefSubLang },
        adjustVolume = { settingsAndAudio.adjustVolume(it) },
        applyAudioDelay = { settingsAndAudio.applyAudioDelay(it) },
        applyMute = { settingsAndAudio.applyMute() },
        ensureQualityPick = { settingsAndAudio.ensureQualityPick(it) },
    )

    init {
        settingsAndAudio.startCollectors()
    }

    /**
     * Watches this engine's audio output for "accepted the format then played silence" and for a sink
     * that keeps underrunning. Polled from [progressWatchdog] — the tick that already runs whenever a
     * channel is up — so it adds no timer and cannot outlive the engine.
     */
    private val audioWatchdog = AudioWatchdog()
    /** "Dropping more frames than it shows", also polled from [progressWatchdog]. */
    private val dropWatch = FrameDropWatch()
    private val smoothWatch = SmoothnessWatch()
    private val _smoothnessHint = MutableStateFlow(false)
    override val smoothnessHint: StateFlow<Boolean> = _smoothnessHint.asStateFlow()
    /** rendererIndex -> (C.TrackType, ready). Written from analytics callbacks, read by [rendererReadiness]. */
    private val rendererReady = java.util.concurrent.ConcurrentHashMap<Int, Pair<Int, Boolean>>()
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
    private val analytics = object : androidx.media3.exoplayer.analytics.AnalyticsListener {
        override fun onVideoCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, videoCodecError: Exception) {
            tune.lastCodecError = LiveStreamInfo.codecDetail("video", videoCodecError)
        }
        override fun onAudioCodecError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioCodecError: Exception) {
            tune.lastCodecError = LiveStreamInfo.codecDetail("audio", audioCodecError)
        }
        override fun onAudioSinkError(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, audioSinkError: Exception) {
            tune.lastCodecError = "audio: ${audioSinkError.message ?: audioSinkError.javaClass.simpleName}"
        }
        // "Software decoding above 1080p" is off: a 4K channel on a software decoder stutters on TV silicon, so
        // the load fails and the ladder tries mpv (which obeys the same setting) or says so honestly, instead of
        // a slideshow nobody asked for. Checked here, not at decoder init: Media3 reports the decoder before the
        // format it was opened for, so the height is not known yet there.
        override fun onVideoInputFormatChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            format: Format,
            decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?,
        ) {
            if (tune.lastVideoDecoderHardware == false && format.height > 1080 && !settingsAndAudio.softwareAbove1080p && !tune.gaveUp) {
                LiveDiagnosticsLog.event("software decoder for ${format.height}p while software decoding above 1080p is off — failing the load")
                val forTune = tune
                mainHandler.post { if (tune === forTune) failLoad("software decoding above 1080p is off") }
            }
        }

        override fun onVideoDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            tune.lastVideoDecoder = decoderName
            val hardware = DecoderNames.isHardware(decoderName)
            tune.lastVideoDecoderHardware = hardware
            LiveDiagnosticsLog.event(
                "video decoder: $decoderName (" +
                    (when (hardware) { true -> "hardware"; false -> "software"; null -> "kind unknown" }) +
                    ", init ${initializationDurationMs}ms)",
            )
            // The silent-fallback signature. `setEnableDecoderFallback` keeps a channel playing when the
            // vendor decoder fails, so this is a rescue working as intended — but on TV silicon software
            // decode is what a viewer reports as a blocky or stuttering picture, with no error anywhere to
            // tie it to. Recorded unconditionally (the ring buffer is exported even with detailed logging
            // off), because a support report that already names it saves a whole round of guessing.
            if (hardware == false && settingsAndAudio.hwDecodingEnabled) {
                val message = "hardware decoding is ON but '$decoderName' is a software decoder — " +
                    "the renderer fell back after the hardware one failed"
                android.util.Log.w(LiveDiagnosticsLog.TAG, message)
                LiveDiagnosticsLog.event(message)
            }
            liveStreamInfo.dropsBaseline = currentDroppedFrames(player) // a new decoder session may start its own counters
        }

        /** Which audio decoder a channel landed on — the device's or the FFmpeg one — goes into the export,
         *  not only Logcat. A decoder that starts while the channel is already playing was not part of a
         *  prepare: Media3 re-selected the tracks, typically because the audio output's abilities changed. */
        override fun onAudioDecoderInitialized(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String, initializedTimestampMs: Long, initializationDurationMs: Long) {
            val p = player
            val midPlayback = p != null && p.playbackState == Player.STATE_READY && p.playWhenReady
            val kind = if (decoderName.startsWith("ffmpeg", ignoreCase = true)) "FFmpeg" else "device"
            LiveDiagnosticsLog.event(
                "audio decoder: $decoderName ($kind, init ${initializationDurationMs}ms)" +
                    (" — tracks re-selected during playback".takeIf { midPlayback }.orEmpty()),
            )
        }

        override fun onAudioPositionAdvancing(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, playoutStartSystemTimeMs: Long) {
            if (tune.hasAudioTrack) _audioRuns.value = true // without a track of this tune, the last one's
        }

        override fun onAudioInputFormatChanged(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, format: androidx.media3.common.Format, decoderReuseEvaluation: androidx.media3.exoplayer.DecoderReuseEvaluation?) {
            LiveDiagnosticsLog.event(
                "audio format: ${format.sampleMimeType} ${format.sampleRate}Hz ${format.channelCount}ch" +
                    format.language?.let { " lang=$it" }.orEmpty(),
            )
        }

        override fun onVideoDecoderReleased(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String) {
            val asked = decoderReleaseAskedMs
            decoderReleaseAskedMs = 0L
            LiveDiagnosticsLog.event(
                "video decoder released: $decoderName" + if (asked > 0L) " ms=${android.os.SystemClock.elapsedRealtime() - asked}" else "",
            )
        }

        override fun onAudioDecoderReleased(eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime, decoderName: String) {
            LiveDiagnosticsLog.event("audio decoder released: $decoderName")
        }

        /** The one signal that says *which* renderer is holding a channel in BUFFERING. ExoPlayer only
         *  reaches READY once the load control is satisfied AND every enabled renderer reports ready, so
         *  when [openWatchdog] finds a full buffer and no picture, this map names the culprit — video
         *  (no usable keyframe / decoder producing nothing) versus audio (no samples at all, which is what
         *  a loader parked on a shared HLS timestamp adjuster looks like from here). */
        override fun onRendererReadyChanged(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            rendererIndex: Int,
            rendererTrackType: Int,
            isRendererReady: Boolean,
        ) {
            rendererReady[rendererIndex] = rendererTrackType to isRendererReady
        }

        override fun onLoadCompleted(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
        ) {
            if (mediaLoadData.dataType == C.DATA_TYPE_MEDIA) tune.segments.onDelivered()
        }

        /** Per-chunk failures, which is where a provider that won't serve its own live edge shows up —
         *  [onPlayerError] only sees the aggregate once Media3 has given up on the chunk. */
        override fun onLoadError(
            eventTime: androidx.media3.exoplayer.analytics.AnalyticsListener.EventTime,
            loadEventInfo: androidx.media3.exoplayer.source.LoadEventInfo,
            mediaLoadData: androidx.media3.exoplayer.source.MediaLoadData,
            error: java.io.IOException,
            wasCanceled: Boolean,
        ) {
            val code = httpStatusOf(error)
            LiveDiagnosticsLog.event(
                "load_error status=${code ?: -1} type=${error.javaClass.simpleName} " +
                    "dataType=${mediaLoadData.dataType} canceled=$wasCanceled " +
                    "uri=${HttpClient.redactUrl(loadEventInfo.uri.toString())}",
            )
            if (code == null || wasCanceled) return
            // Checked before the segment filter: the session limit is refused at the *manifest*, because
            // the panel never lets the request through to a stream at all.
            if (LiveStreamQuirks.isSessionLimit(code)) { noteSessionLimit(loadEventInfo.uri.toString()); return }
            if (mediaLoadData.dataType != C.DATA_TYPE_MEDIA) return // a bad manifest is a different failure
            if (!activeIsHls || !LiveStreamQuirks.isEdgeRefusal(code)) return
            noteSegmentRefusal(loadEventInfo.uri.toString(), code)
        }
    }

    private var activeRoute = StreamRoute.PROGRESSIVE
    private val activeIsHls: Boolean get() = activeRoute == StreamRoute.HLS
    /** Actual media-source route for the current load, including runtime `.ts` -> HLS detection. */
    val isHlsStream: Boolean get() = activeIsHls
    private val _segmentsRefused = MutableStateFlow(false)
    /** The provider refuses every one of its own signed segment URLs ([SegmentRefusals]); ExoPlayer cannot recover, mpv can. One-shot
     *  per load, collected by the ViewModel exactly like [noVideoDetected]. */
    val segmentsRefused: StateFlow<Boolean> = _segmentsRefused
    /** How many of those waits this tune has been through. The ViewModel's open deadline restarts while
     *  this moves, so the attempt made *after* a wait gets a full deadline of its own instead of
     *  inheriting the seconds left over from the refused one. */
    val providerBackOffsSpent: Int get() = tune.providerBackOffs
    private val _stalledSinceMs = MutableStateFlow<Long?>(null)
    /** See [PlaybackEngine.stalledSinceMs]. Set when a channel that has played stops, cleared when it plays
     *  again, is stopped, or ends in an error. */
    override val stalledSinceMs: StateFlow<Long?> = _stalledSinceMs.asStateFlow()
    private val _providerBackOff = MutableStateFlow<ProviderBackOff?>(null)
    override val providerBackOff: StateFlow<ProviderBackOff?> = _providerBackOff.asStateFlow()
    /** The tuned channel carries a User-Agent the user configured (per-source or per-channel). An explicit
     *  setting is a decision, so it is never swapped out for the fallback identity below. */
    private var uaIsCustom = false
    /**
     * The identity the current channel was tuned with, exactly as the caller supplied it, so recovery
     * (HUD Retry, background restore) replays the same request instead of re-opening with the URL alone.
     *
     * Kept RAW on purpose. Handing the resolved [currentUa] back would read as a user-configured
     * per-channel UA ([uaIsCustom]) and silently disable the fallback-User-Agent retry rung.
     */
    /** The URL of the previous tune, so [play] can tell a genuine zap from the same channel re-opening
     *  (retry, decoder rebuild, background restore) and keep that channel's volume boost. */
    private var lastTunedUrl: String? = null
    @Volatile private var tunedUserAgent: String? = null
    @Volatile private var tunedPrerollSecs: Int? = null
    @Volatile private var tunedLiveBufferOverride: LiveBuffer.Override? = null
    @Volatile private var tunedHttpHeaders: String? = null
    /** This channel's DRM licence details, decoded once per tune; null for a plain stream. */
    @Volatile private var currentDrm: tv.own.owntv.core.drm.DrmConfig? = null
    @Volatile private var tunedDrmConfig: String? = null
    /** The container this channel DECLARED, decoded once per tune (v43); null = infer from the URL. */
    @Volatile private var currentManifestType: tv.own.owntv.core.player.ManifestType? = null
    @Volatile private var tunedManifestType: String? = null
    /** The panel's own URL for this channel, kept for the last-resort rung only (v43). */
    @Volatile private var tunedDirectSource: String? = null

    /** Technical readout for the stream-info overlay, from the active ExoPlayer formats. */
    override suspend fun streamInfo(): List<StreamInfoRow> = liveStreamInfo.streamInfo()

    private val _videoFps = MutableStateFlow<Float?>(null)
    /** Video frame rate of the current live stream, or null while unknown. */
    val videoFps: StateFlow<Float?> = _videoFps.asStateFlow()

    override fun refreshStreamChips() = liveStreamInfo.ensureFpsMeasurement()
    override fun setBitrateTrackingEnabled(enabled: Boolean) = liveStreamInfo.throughputTracker.setEnabled(enabled && settingsAndAudio.measuredStatsEnabled)

    /**
     * Reconnect URL provider — set ONLY when the current item's URL is short-lived and must be
     * re-minted on reconnect (Stalker live). Before a reconnect/HUD-retry reload, the
     * engine awaits this; a null provider or null result → replay [currentUrl] as-is (M3U/Xtream,
     * whose URLs are stable). Installed/cleared by `LiveViewModel` on each tune.
     */
    @Volatile var reconnectUrlProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null


    // Live auto-reconnect: a channel that DID play and then errors/stalls (provider hiccup / Wi-Fi blip)
    // re-fetches from the live edge instead of dead-ending. A channel that NEVER opened keeps the old
    // ERROR (so the VM falls back to mpv). tune.retryCount resets whenever playback goes healthy again.
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    /**
     * Turns the fully configured builder into the player, on every (re)build. A unit test replaces it to
     * add Media3's fake clock or to hand back a test player.
     */
    internal var playerFactory: (ExoPlayer.Builder) -> ExoPlayer = { it.build() }
    /** Scope for the reconnect URL-provider (awaiting its suspend freshUrl() off-main, then reloading on main). */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    /** The channel playing and the best picture of it this TV can play, for its quality badge. */
    internal val livePicture = MutableStateFlow<LivePicture?>(null)
    init {
        if (liveQuality != null) scope.launch { liveQuality.watch(livePicture, _isPlaying) }
    }

    /** Reads it again; nothing is known of a file with a fixed length (a provider's filler clip). */
    private fun updateLivePicture() {
        val now = livePicture.value ?: return
        val tracks = tune.videoTracks
        val size = if (tracks == null || tune.fixedLength || hasFixedLength()) null else VideoQuality.bestSize(tracks, _videoSize.value)
        livePicture.value = now.copy(size = size)
    }

    private fun hasFixedLength(): Boolean {
        val timeline = player?.currentTimeline?.takeIf { !it.isEmpty } ?: return false
        val window = timeline.getWindow(0, androidx.media3.common.Timeline.Window())
        return !window.isPlaceholder && !window.isLive && !window.isDynamic && window.durationUs != androidx.media3.common.C.TIME_UNSET
    }

    private val stallWatchdog = Runnable { reconnect("buffering stalled") }
    // A STATE_READY on its own is not recovery — a feed that flaps READY→stall→READY every few seconds
    // used to zero tune.retryCount on each blip, so the ladder never advanced and never gave up. The count is
    // only cleared once playback has held for [HEALTHY_MS]; any reconnect cancels this.
    private val healthyReset = Runnable {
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
    init {
        connectivity.isOnline
            .onEach { online -> if (online) onNetworkRestored() }
            .launchIn(settingsAndAudio.settingsScope)
    }

    /**
     * The network came back. Only act when a live channel is sitting on the terminal "Lost connection"
     * state — anything else is either already playing, already recovering, or was stopped on purpose,
     * and must not be restarted behind the user's back.
     */
    private fun onNetworkRestored() {
        // Still reconnecting rather than given up: the attempt in flight may be stuck behind a connect or
        // DNS lookup that began while the network was down. Start a fresh one now instead of waiting for
        // it to time out. (Android only marks a network unvalidated after its own probes fail — ~90s
        // measured on an upstream outage — so this only ever helps a long one.)
        if (!tune.gaveUp && tune.hasPlayed && currentUrl != null && !tune.stoppingIntentionally &&
            _stalledSinceMs.value != null && !tune.reconnectPending
        ) {
            LiveDiagnosticsLog.event("network re-validated while reconnecting — retrying now")
            reconnect("network revalidated", immediate = true)
            return
        }
        if (!tune.gaveUp || tune.terminal || currentUrl == null || !tune.hasPlayed || tune.stoppingIntentionally) return
        LiveDiagnosticsLog.event("network restored — resuming the channel the ladder gave up on")
        tune.gaveUp = false
        tune.retryCount = 0
        tune.failingSinceMs = 0L // a fresh ladder, timed from this resume — not from the outage that spent the last one
        _error.value = null; _errorInfo.value = null
        _state.value = State.LOADING; _buffering.value = true
        reconnect("network restored")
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
    private val frameCounter = java.util.concurrent.atomic.AtomicInteger(0)
    private var videoRenderer: Renderer? = null
    // The first rendered frame of a load is also the answer to "how long did this tune take?", so it is
    // logged with the elapsed time since play(). It is the number the Happy Eyeballs measurement reads.
    private val firstFrameGate = FirstFrameGate()
    private val frameListener = VideoFrameMetadataListener { presentationTimeUs, _, _, _ ->
        frameCounter.incrementAndGet()
        liveStreamInfo.ptsRate.add(presentationTimeUs)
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
            val p = player
            // Gate on INTENT to play (playWhenReady && STATE_READY), NOT isPlaying. isPlaying drops to false
            // during transient playback suppression and brief internal stalls WITHOUT entering STATE_BUFFERING
            // or STATE_ERROR — and the old gate then reset the freeze counter every poll, so a real frozen-
            // but-"ready" channel was never caught (no spinner / reconnect / error). playWhenReady stays true
            // through those flickers, which is exactly the "should be advancing but isn't" condition we want.
            if (p != null && tune.hasPlayed && p.playWhenReady && p.playbackState == Player.STATE_READY) {
                val now = android.os.SystemClock.elapsedRealtime()
                val frames = frameCounter.get()
                val hasVideo = p.videoFormat != null
                if (frames > 0 || (settingsAndAudio.tunneledNow && tune.firstFrameRendered)) tune.everRendered = true
                val pos = p.currentPosition
                val posAdvanced = pos > 0 && pos != tune.lastProgressPos
                if (posAdvanced) { tune.lastProgressPos = pos; tune.lastProgressWallMs = now }
                else if (tune.lastProgressWallMs == 0L) tune.lastProgressWallMs = now // seed on the first ready poll
                pulse.ask(p, "a check")
                // Now and then, and whenever the picture stands still: that is when the numbers matter.
                if (LiveDiagnosticsLog.enabled && (tune.healthPolls++ % HEALTH_LOG_EVERY == 0 || (hasVideo && frames == tune.lastFrameCount))) {
                    val liveOffset = p.currentLiveOffset.takeUnless { it == C.TIME_UNSET }
                    val dropped = (currentDroppedFrames(p) - liveStreamInfo.dropsBaseline).coerceAtLeast(0)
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
                audioWatchdog.poll(p.isPlaying && !settingsAndAudio.audioTrackDisabled)?.let { reason ->
                    // Already plain stereo PCM: the latch cannot change this output, and would only take
                    // surround away from every later stream. Measured: a decoded 2ch AAC stream whose
                    // AudioTrack never started latched the session; the rebuilt player played at once.
                    if (audioWatchdog.outputWasStereoPcm) {
                        LiveDiagnosticsLog.event("audioWatchdog: $reason — already stereo PCM, rebuilding without the stereo latch")
                        settingsAndAudio.rebuildForSettingChange()
                        return
                    }
                    LiveDiagnosticsLog.event("audioWatchdog: $reason — forcing stereo for this session")
                    AudioOutputPolicy.latchStereo("exo/live: $reason")
                    PlaybackErrorLog.event(context, "ExoPlayer", live = true, reason = PlayerFailureReason.STEREO_FALLBACK, detail = reason)
                    settingsAndAudio.onAudioFallback?.invoke()
                    settingsAndAudio.rebuildForSettingChange()
                    return
                }
                // Audio-plays-no-video: a video track exists but has never rendered a single frame, even
                // though we're not in the total-freeze case above (position/audio clock IS advancing). Only
                // fires once per load so the VM's one-shot mpv fallback isn't retriggered after it acts.
                if (!_audioOnly.value && !tune.noVideoTriggered && hasVideo && !tune.everRendered && now - tune.readySinceMs >= NO_VIDEO_TIMEOUT_MS) {
                    tune.noVideoTriggered = true
                    if (settingsAndAudio.tunneledNow) { settingsAndAudio.tunnelingFailed("no picture after ${now - tune.readySinceMs}ms"); return }
                    LiveDiagnosticsLog.event("progressWatchdog: no video frame after ${now - tune.readySinceMs}ms (pos=$pos advancing, video track present)")
                    _noVideoDetected.value = true
                }
                // Backstop: zero forward progress for the whole window while we intend to play == a dead feed.
                // Wall-clock based, so it CAN'T be missed by isPlaying flicker or a non-functional frame hook.
                val noProgressMs = now - tune.lastProgressWallMs
                if (noProgressMs >= FREEZE_TIMEOUT_MS) {
                    LiveDiagnosticsLog.event("progressWatchdog: no-progress detected for ${noProgressMs}ms (pos=$pos, state=READY, frameHook=${tune.everRendered})")
                    tune.frozenChecks = 0
                    reconnect("stream frozen — no progress ${noProgressMs}ms"); return
                }
                // Picture frozen but the live clock still advances (position moving) — only the rendered-frame
                // count can see this. Guarded by tune.everRendered so a non-functional frame hook can't false-fire.
                // In Audio Mode the surface is intentionally detached, so no frames render and the count
                // sits still — that's expected, not a frozen picture. Skip the frame-based freeze check;
                // the position/no-progress backstop above still catches a genuinely dead feed.
                // A tunneled decoder never calls the frame hook: there the position backstop is all.
                val framesStuck = !settingsAndAudio.tunneledNow && !_audioOnly.value && tune.everRendered && hasVideo && frames == tune.lastFrameCount
                tune.lastFrameCount = frames
                if (framesStuck) {
                    if (++tune.frozenChecks >= FROZEN_LIMIT) {
                        LiveDiagnosticsLog.event("progressWatchdog: picture frozen, frames stuck at $frames for ${tune.frozenChecks} polls (pos still advancing)")
                        tune.frozenChecks = 0
                        when (FrozenPictureLadder.rungFor(++tune.frozenHits)) {
                            FrozenPictureLadder.Rung.RECONNECT -> reconnect("picture frozen")
                            FrozenPictureLadder.Rung.FRESH_DECODER -> {
                                LiveDiagnosticsLog.event("picture frozen again — new decoder and surface")
                                rebuildDecoderAndSurface()
                            }
                            FrozenPictureLadder.Rung.OTHER_ENGINE -> {
                                LiveDiagnosticsLog.event("picture frozen a third time — giving up on ExoPlayer for this stream")
                                failLoad("picture frozen")
                            }
                        }
                        return
                    }
                } else {
                    tune.frozenChecks = 0
                }
                // A slideshow: the decoder hands back frames ExoPlayer discards faster than it shows any.
                // Same frame-hook guards as above; a tunneled decoder reports no frames to compare with.
                if (!settingsAndAudio.tunneledNow && !_audioOnly.value && tune.everRendered && hasVideo) {
                    val dropped = (currentDroppedFrames(p) - liveStreamInfo.dropsBaseline).coerceAtLeast(0).toLong()
                    if (dropWatch.poll(frames.toLong(), dropped)) {
                        LiveDiagnosticsLog.event("progressWatchdog: dropping more frames than it shows (frames=$frames dropped=$dropped) — giving up on ExoPlayer for this stream")
                        failLoad("frames dropped faster than shown"); return
                    }
                    if (smoothWatch.poll(frames.toLong(), dropped) &&
                        smoothnessHinted.add(_currentMeta.value.contentKey ?: currentUrl.orEmpty())
                    ) {
                        LiveDiagnosticsLog.event("progressWatchdog: over 20% of frames dropped for 30 s (frames=$frames dropped=$dropped) — hinting the other engine")
                        _smoothnessHint.value = true
                    }
                } else {
                    dropWatch.reset(); smoothWatch.reset()
                }
            } else {
                tune.frozenChecks = 0; tune.lastProgressPos = -1L; tune.lastProgressWallMs = 0L
                dropWatch.reset(); smoothWatch.reset()
            }
            mainHandler.postDelayed(this, PROGRESS_CHECK_MS)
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
            val p = player
            val url = currentUrl
            if (p == null || url == null || tune.hasPlayed || tune.gaveUp || tune.prerollRetunePending) return
            val buffered = p.totalBufferedDuration
            val startMs = startBuffer.thresholdMs(settingsAndAudio.builtLoadControl?.bufferForPlaybackMs ?: LiveBuffer.DEFAULT_START_MS).toLong()
            val waitedMs = android.os.SystemClock.elapsedRealtime() - openStartMs
            // (1) enough buffered to start, and it isn't starting.
            if (buffered >= startMs && buffered > 0L) {
                if (++openStuckPolls >= OPEN_STUCK_POLLS) {
                    liveStreamInfo.logHlsPlaylist("open stalled")
                    val detail = "${buffered}ms buffered (needs ${startMs}ms) after ${waitedMs}ms, no frame, " +
                        rendererReadiness()
                    LiveDiagnosticsLog.event("open stalled: $detail — the stream is buffered but unplayable here")
                    android.util.Log.i(
                        LiveDiagnosticsLog.TAG,
                        "open stalled — $detail" + (liveStreamInfo.hlsShape()?.let { ", $it" } ?: ""),
                    )
                    val decoderStall = LiveStartRungs.stalledOpenIsDecoder(tune.decoderRebuilds > 0, videoRendererReady())
                    // Audio Mode disables the video track on purpose, so a video renderer not ready there is no verdict.
                    if (decoderStall && !_audioOnly.value && LiveStartRungs.decoderRebuildDelayMs(tune.decoderRebuilds) != null) {
                        rebuildDecoderAndRetry("rebuilt decoder never started, video=false")
                        return
                    }
                    failLoad("buffered but never started playing ($detail)")
                    return
                }
            } else {
                openStuckPolls = 0
            }
            // (2) a pre-roll the stream can't fill.
            val targetMs = settingsAndAudio.effectivePrerollSecs() * 1000L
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
            mainHandler.postDelayed(this, PREROLL_POLL_MS)
        }
    }

    /** Start the open deadline for the load that was just prepared. Every attempt gets its own — a retry
     *  after a provider wait is as entitled to the "buffered but never started" check as the first try. */
    private fun armOpenWatchdog() {
        openStartMs = android.os.SystemClock.elapsedRealtime()
        openStuckPolls = 0; prerollBufferedMs = 0L; prerollStuckPolls = 0
        rendererReady.clear()
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.postDelayed(openWatchdog, PREROLL_POLL_MS)
    }

    /**
     * The one way this engine puts a URL into the live player — the first tune and every retry alike.
     *
     * There were eight copies of these four lines, and [armOpenWatchdog] was the line that kept getting
     * left off a new retry path: v4.2.1 had to add it back to four of them by hand. Routing every load
     * through here makes the watchdog's own promise — *every* attempt gets an open deadline — true by
     * construction rather than by review.
     *
     * Always via [mediaSourceFor], never `setMediaItem`: a bare MediaItem drops the TS caption-descriptor
     * override (CC1) and the live target offset, so a channel silently lost its captions on reload.
     *
     * Callers keep their own `runCatching`, because what a failure *means* differs per path (a refused
     * retry is a channel error, a failed reconnect is a lost connection).
     */
    private fun reprepare(p: ExoPlayer, url: String) {
        load = LiveConnections.Load() // every opening its own: the first request closes what the last one left
        p.setMediaSource(httpStack.mediaSourceFor(url))
        p.prepare()
        p.playWhenReady = true
        // Delivered on the playback thread after it has applied the source above (it handles commands in
        // order), so only frames rendered from here on can be this tune's first frame.
        val gen = firstFrameGate.current
        runCatching { p.createMessage { _, _ -> firstFrameGate.open(gen) }.send() }
        pulse.ask(p, "the channel", report = true)
        armOpenWatchdog()
    }

    /** Remember that [url] can't hold a pre-roll and reopen it without one. Posted rather than run inline:
     *  the reopen releases the player, and a caller may be inside that player's own listener callback. */
    private fun dropPrerollAndReopen(url: String) {
        LiveStreamQuirks.rememberPrerollDefeated(url)
        tune.prerollRetunePending = true
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.post { if (currentUrl == url) settingsAndAudio.rebuildForSettingChange() else tune.prerollRetunePending = false }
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
    private fun noteRebufferFlap() {
        if (tune.prerollRetunePending) return
        val now = android.os.SystemClock.elapsedRealtime()
        val pos = player?.currentPosition ?: 0L
        if (now - tune.flapWindowStartMs > FLAP_WINDOW_MS) { tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos }
        if (++tune.flapCount < FLAP_LIMIT) return
        // A channel that re-buffers often but still moves forward is merely choppy — that's the reconnect
        // ladder's business, not this. Only "many re-buffers, almost no playback" counts as a flap.
        val advancedMs = pos - tune.flapWindowStartPos
        if (advancedMs >= FLAP_MIN_PROGRESS_MS) { tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos; return }
        val url = currentUrl
        val detail = "${tune.flapCount} re-buffers in ${now - tune.flapWindowStartMs}ms, position advanced ${advancedMs}ms"
        tune.flapWindowStartMs = now; tune.flapCount = 0; tune.flapWindowStartPos = pos
        if (url != null && settingsAndAudio.effectivePrerollSecs() > 0) {
            LiveDiagnosticsLog.event("re-buffer flap ($detail) — this stream can't reach its pre-buffer, reopening without one")
            android.util.Log.i(LiveDiagnosticsLog.TAG, "preroll defeated — reopening without pre-buffer ($detail)")
            dropPrerollAndReopen(url)
            return
        }
        LiveDiagnosticsLog.event("re-buffer flap ($detail) with no pre-buffer — giving up on ExoPlayer for this stream")
        failLoad("playback kept re-buffering ($detail)")
    }

    /** The fallback ladder has given up on this channel — there is no rung left, or the whole tune ran
     *  out of time. Same terminal failure as the engine's own, so the HUD shows an error instead of a
     *  spinner that will never clear. */
    fun abandon(reason: String) = failLoad(reason)

    /** ExoPlayer cannot play this stream's content (see [isContentFailure]): the other engine should
     *  have it, whatever the tune's opening budget says. */
    val contentBroken: Boolean get() = tune.contentBroken

    /**
     * A channel that has played is mid-way through this engine's own reconnect ladder: it has not given
     * up and has attempts left. Abandoning it then (see [LiveTuneController]) would cut that ladder off.
     */
    val stillReconnecting: Boolean
        get() = tune.hasPlayed && !tune.gaveUp && currentUrl != null &&
            !ladderSpent(android.os.SystemClock.elapsedRealtime())

    /**
     * Whether the reconnect ladder is finished: [MAX_RECONNECTS] attempts, or [RECONNECT_GIVE_UP_MS] of
     * reconnecting since the picture last played, whichever comes first. The count alone assumed attempts
     * fail promptly; the time bound is what keeps "~2 minutes" true when they don't.
     */
    private fun ladderSpent(nowMs: Long): Boolean =
        tune.retryCount >= MAX_RECONNECTS ||
            (tune.failingSinceMs > 0L && nowMs - tune.failingSinceMs >= RECONNECT_GIVE_UP_MS)

    /**
     * Bytes arrived from the network in the last [RECENT_BYTES_MS]: a stalled stream that is receiving
     * data is coming back, one that is not may be dead.
     */
    val receivingData: Boolean
        get() = android.os.SystemClock.elapsedRealtime() - liveStreamInfo.throughputTracker.lastBytesAtMs < RECENT_BYTES_MS

    /** Terminal failure of the current load that is NOT worth another reconnect: stand the watchdogs down
     *  and surface an error so the ViewModel can retry elsewhere (TS variant / mpv) immediately. */
    private fun failLoad(
        reason: String,
        /** What the screen says; by default worked out from [reason]. */
        failure: PlaybackFailure = PlayerErrors.visibleFailure(
            reason, currentUrl,
            // Not one answer came: that is all there is to say about this channel.
            if (tune.answered || TimeshiftServer.isLocal(currentUrl)) PlaybackFailure.Channel else PlaybackFailure.LostConnection,
        ),
    ) {
        mainHandler.removeCallbacks(stallWatchdog)
        mainHandler.removeCallbacks(progressWatchdog)
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(healthyReset)
        // A panel's "wait N s" counting down would otherwise re-open the channel after this error is on screen.
        cancelProviderBackOff()
        tune.gaveUp = true
        _stalledSinceMs.value = null
        _isPlaying.value = false; _buffering.value = false
        // A FairPlay channel keeps its own message through the ladder's give-up, which fails it again.
        _error.value = if (currentDrm?.scheme == tv.own.owntv.core.drm.DrmConfig.Scheme.FAIRPLAY) PlaybackFailure.FairPlay
            else failure
        _errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(reason), liveStreamInfo.exoSpec(), reason)
        _state.value = State.ERROR
        // A load can fail while the picture is still running (a stall verdict, a watchdog). When the
        // ladder has no other rung, the channel would keep playing and sounding under the error screen.
        // Retry re-tunes through play(), which prepares again.
        player?.takeIf { it.playbackState != Player.STATE_IDLE }?.let {
            tune.stoppingIntentionally = true
            it.stop()
        }
    }

    /** [failLoad] with the last word: neither another format nor the other player is tried (see [terminal]). */
    private fun failTerminally(reason: String, failure: PlaybackFailure) {
        tune.terminal = true
        failLoad(reason, failure)
    }

    /** The error on screen is final for this tune; only opening the channel again asks afresh. */
    val terminal: Boolean get() = tune.terminal && _state.value == State.ERROR

    /** One diagnostic line per ExoPlayer state transition — never includes the stream URL. */
    private fun logStateChange(playbackState: Int) {
        val name = when (playbackState) {
            Player.STATE_IDLE -> "IDLE"; Player.STATE_BUFFERING -> "BUFFERING"
            Player.STATE_READY -> "READY"; Player.STATE_ENDED -> "ENDED"; else -> "UNKNOWN($playbackState)"
        }
        val p = player
        LiveDiagnosticsLog.event(
            "state_changed state=$name playWhenReady=${p?.playWhenReady} isPlaying=${p?.isPlaying} " +
                "pos=${p?.currentPosition} buffered=${p?.bufferedPosition} hasPlayed=${tune.hasPlayed} " +
                "isLiveContent=$isLiveContent buffering=${_buffering.value} reconnect=${tune.retryCount}/$MAX_RECONNECTS"
        )
    }

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) {
            _audioDelayTunneled.value = settingsAndAudio.tunneledNow
        }

        override fun onTrackSelectionParametersChanged(parameters: androidx.media3.common.TrackSelectionParameters) {
            startBuffer.onOwnChange(android.os.SystemClock.elapsedRealtime())
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            logStateChange(playbackState)
            when (playbackState) {
                Player.STATE_BUFFERING -> {
                    _state.value = State.LOADING; _buffering.value = true
                    // After it has played, a long buffer == a dropped feed → reconnect (live streams don't
                    // resume on their own here). Before first play, leave initial load alone.
                    if (tune.hasPlayed && !tune.gaveUp) {
                        if (_stalledSinceMs.value == null) _stalledSinceMs.value = android.os.SystemClock.elapsedRealtime()
                        LiveDiagnosticsLog.event("stallWatchdog armed (${STALL_MS}ms)")
                        mainHandler.removeCallbacks(stallWatchdog); mainHandler.postDelayed(stallWatchdog, STALL_MS)
                        // …and the watchdog above can only fire if this state LASTS. A stream that bounces
                        // straight back to READY re-arms it forever instead — see [noteRebufferFlap].
                        if (!tune.reconnectPending) {
                            if (startBuffer.onStall(android.os.SystemClock.elapsedRealtime())) {
                                LiveDiagnosticsLog.event("stalled early — this channel starts on ${LiveBuffer.DEFAULT_START_MS}ms for the rest of the session")
                            }
                            noteRebufferFlap()
                        }
                    }
                }
                Player.STATE_READY -> {
                    val resumed = tune.hasPlayed // a READY after first play == recovered from a buffer/stall
                    // A late recovery: the ladder called this channel dead (failLoad) while the reconnect it
                    // had already started was still opening, and that reconnect has now produced a picture.
                    // Leaving gaveUp set would keep the error over a playing channel AND disarm the stall
                    // watchdog for the rest of the tune, so a later stall would never reconnect.
                    _stalledSinceMs.value = null
                    if (tune.gaveUp && !tune.stoppingIntentionally) {
                        LiveDiagnosticsLog.event("recovered after the ladder gave up — clearing the error")
                        tune.gaveUp = false
                        _error.value = null; _errorInfo.value = null
                    }
                _state.value = State.PLAYING; _buffering.value = false
                tune.hasPlayed = true; httpStack.deadlineArmed = true; mainHandler.removeCallbacks(stallWatchdog)
                trackControls.updateAudioOnlyClassification()
                if (activeIsHls && !tune.playlistLogged) { tune.playlistLogged = true; liveStreamInfo.logHlsPlaylist("ready") }
                    // Recovery is measured, not assumed: arm the ladder reset and let it fire only if this
                    // READY actually holds (see [healthyReset]).
                    mainHandler.removeCallbacks(healthyReset); mainHandler.postDelayed(healthyReset, HEALTHY_MS)
                    // The picture is back, so the "2 minutes without recovering" clock restarts; the reconnect
                    // count still waits for [healthyReset]. Measured: after an outage a channel recovered, then
                    // re-buffered every few seconds on a busy device, never held 60s, and a routine
                    // BEHIND_LIVE_WINDOW 5 minutes later found the ladder "spent" and gave up.
                    if (resumed) tune.failingSinceMs = 0L
                    if (resumed) LiveDiagnosticsLog.event("playing — READY, spinner cleared, stallWatchdog cancelled")
                    // (re)start the silent-freeze poll now that we're actually playing. Reset the frame
                    // baseline so the freeze window is measured from this READY (a healthy stream renders its
                    // first frame well within the grace window; one that never does trips the watchdog).
                    frameCounter.set(0); tune.lastFrameCount = 0; tune.everRendered = false; tune.lastProgressPos = -1L; tune.lastProgressWallMs = 0L; tune.frozenChecks = 0
                    tune.readySinceMs = android.os.SystemClock.elapsedRealtime(); tune.noVideoTriggered = false
                    startBuffer.onReady(tune.readySinceMs)
                    mainHandler.removeCallbacks(progressWatchdog); mainHandler.postDelayed(progressWatchdog, PROGRESS_CHECK_MS)
                    mainHandler.removeCallbacks(openWatchdog) // it opened — the pre-roll was satisfiable
                    liveStreamInfo.ensureFpsMeasurement()
                }
                Player.STATE_ENDED -> {
                    // A live HLS feed shouldn't legitimately "end" — this is a stall/hiccup (e.g. a stray
                    // EXT-X-ENDLIST from a provider glitch, or a momentarily empty playlist), not a real
                    // terminal state. Only react once we've actually been playing; before that, leave it
                    // alone (mirrors the pre-fix behavior so a channel that never opens still falls through
                    // to onPlayerError / the VM's mpv fallback instead of looping reconnects forever).
                    mainHandler.removeCallbacks(stallWatchdog)
                    when {
                        !tune.hasPlayed -> {
                            LiveDiagnosticsLog.event("STATE_ENDED before first play — no action")
                            _buffering.value = false
                        }
                        tune.reconnectPending || tune.gaveUp -> _buffering.value = true
                        else -> {
                            LiveDiagnosticsLog.event("STATE_ENDED mid-live — treating as stall, reconnecting")
                            _buffering.value = true
                            reconnect("ended mid-live")
                        }
                    }
                }
                Player.STATE_IDLE -> {
                    mainHandler.removeCallbacks(stallWatchdog)
                    when {
                        tune.stoppingIntentionally -> {
                            LiveDiagnosticsLog.event("STATE_IDLE — clean cancellation (stop/release/back)")
                            tune.stoppingIntentionally = false
                            _buffering.value = false
                        }
                        // A pending provider back-off is a wait, not a stop: ExoPlayer goes IDLE the moment
                        // the 429 becomes fatal, and clearing the spinner here would leave the countdown
                        // standing on a dead-looking screen.
                        tune.reconnectPending || tune.gaveUp || _providerBackOff.value != null -> _buffering.value = true
                        tune.hasPlayed -> {
                            // Unexpected IDLE while we still intend to be on a live channel — same
                            // dead-end this fix targets, just via STATE_IDLE instead of STATE_ENDED.
                            LiveDiagnosticsLog.event("STATE_IDLE unexpected mid-live — treating as stall, reconnecting")
                            _buffering.value = true
                            reconnect("idle mid-live")
                        }
                        else -> {
                            LiveDiagnosticsLog.event("STATE_IDLE before first play — no action")
                            _buffering.value = false
                        }
                    }
                }
                else -> { _buffering.value = false; mainHandler.removeCallbacks(stallWatchdog) }
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) { _isPlaying.value = isPlaying }

        override fun onRenderedFirstFrame() {
            tune.firstFrameRendered = true
            tune.segments.onDelivered()
            fullScreenAskedMs?.let { at ->
                fullScreenAskedMs = null
                LiveDiagnosticsLog.event("full screen picture ${android.os.SystemClock.elapsedRealtime() - at}ms after OK")
            }
            if (_pictureAt.value == null) _pictureAt.value = android.os.SystemClock.elapsedRealtime()
            // The plain-TS retry played: this channel is TS on a panel that redirects others, so the
            // panel-wide HLS lesson is wrong there. Proved once, then never re-learned this session.
            val url = currentUrl
            if (url != null && LiveStreamQuirks.firstFrameProvesMixed(
                    lessonIgnored = tune.hlsLessonIgnored,
                    progressiveRoute = activeRoute == StreamRoute.PROGRESSIVE,
                )
            ) {
                tune.hlsLessonIgnored = false
                LiveStreamQuirks.forgetHlsRedirect(url)
                LiveDiagnosticsLog.event("panel serves both HLS and plain TS — dropped the HLS lesson")
            }
        }

        override fun onVideoSizeChanged(videoSize: VideoSize) {
            if (videoSize.height > 0) {
                _videoRes.value = "${videoSize.height}p"
                if (videoSize.height > 1080) sawUhd = true // mark UHD → full decoder release on leave
            }
            if (videoSize.width > 0 && videoSize.height > 0) {
                // Aspect for zoom/letterbox sizing (PAR-corrected), + native pixel size for Original (1:1).
                _videoAspect.value =
                    (videoSize.width.toFloat() * videoSize.pixelWidthHeightRatio) / videoSize.height.toFloat()
                _videoSize.value = videoSize.width to videoSize.height
                updateLivePicture()
            }
            liveStreamInfo.updateStreamChips()
            liveStreamInfo.ensureFpsMeasurement()
        }

        override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
            trackControls.rebuildTracks(tracks); liveStreamInfo.updateStreamChips(); liveStreamInfo.ensureFpsMeasurement()
            // Emptied by our own reload or stop: that says nothing about the channel.
            if (!tracks.isEmpty) { tune.videoTracks = tracks; updateLivePicture() }
        }

        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) = updateLivePicture()

        override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) { _cues.value = cueGroup.cues }

        override fun onPlayerError(error: PlaybackException) {
            android.util.Log.w(LiveDiagnosticsLog.TAG, "ExoPlayer error: ${error.errorCodeName}", error)
            LiveDiagnosticsLog.event("player_error code=${error.errorCodeName} hasPlayed=${tune.hasPlayed}")
            // The error on screen is final; what the stopped player still reports changes nothing.
            if (tune.terminal || tune.notSent) return
            // Media3 waited for its own thread in vain: that player hangs, whatever it was asked for.
            if (error.errorCode == PlaybackException.ERROR_CODE_TIMEOUT) { player?.let(::onPlayerHangs); return }
            // A decoder or audio-output failure while tunneled is the tunnel's; a network one is not.
            if (settingsAndAudio.tunneledNow && error.errorCode in TUNNEL_FAILURE_CODES) { settingsAndAudio.tunnelingFailed(error.errorCodeName); return }
            // mid-stream drop → reconnect, unless a reconnect from the SAME failed prepare is already
            // in flight (ExoPlayer often fires this alongside a STATE_IDLE for one physical failure) or
            // we've already exhausted retries and are waiting on the user/a fresh play().
            // The stream's content, not the connection: a second one in a row means ExoPlayer cannot play
            // this channel, and reconnecting only fetches the same data again. Measured: corrupt AC-3 frames
            // crashed Media3's reader on every reconnect, one frame then a freeze, for the whole 2-minute
            // ladder. Fail the load so the tune controller can give the channel to mpv.
            if (tune.hasPlayed && !tune.gaveUp && isContentFailure(error) && ++tune.contentFailures >= CONTENT_FAILURE_LIMIT) {
                tune.contentBroken = true
                LiveDiagnosticsLog.event("${error.errorCodeName} again after playing — this stream's content is unplayable on ExoPlayer")
                failLoad("ExoPlayer can't play this stream (${error.errorCodeName})")
                return
            }
            // A reconnect is already waiting out its backoff, but this error is an answer (an HTTP status, or
            // a playlist that has moved past us): the network is back. Measured after a ~90 s HLS outage: the
            // stale segment URL answered 403 as the network returned, and the picture then waited 12 s for
            // the pending attempt's 15 s backoff. Run it now; it rejoins from the panel URL.
            if (tune.hasPlayed && tune.reconnectPending && !tune.gaveUp && isAnswerAfterOutage(error)) {
                pendingReload?.let { reload ->
                    LiveDiagnosticsLog.event("${error.errorCodeName} while a reconnect waits — running it now")
                    mainHandler.removeCallbacks(reload); mainHandler.post(reload)
                }
                return
            }
            if (tune.hasPlayed && !tune.reconnectPending && !tune.gaveUp) {
                // The panel still counts the connection the drop killed: asking again quickly only spends the
                // budget. Measured on a phone after a 30 s network cut: all eight reconnects answered `460` in
                // 30 s, while the panel let go about a minute later. Waited out, bounded by the give-up time.
                if (httpStatusOf(error)?.let { LiveStreamQuirks.isSessionLimit(it) } == true) {
                    reconnect("error ${error.errorCodeName} (session still in use)", sessionBusy = true)
                    return
                }
                val hlsHttpFailure = activeIsHls && error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
                // The network is back, but the segments it was waiting for have left the playlist (a long
                // HLS outage). Nothing to wait for: rejoin the live edge now.
                val behindLiveWindow = error.errorCode == PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW
                reconnect("error ${error.errorCodeName}", fastHlsHttpRecovery = hlsHttpFailure, immediate = behindLiveWindow)
                return
            }
            if (tune.hasPlayed) return
            // The platform refused this panel's certificate; mpv does not check it and plays the panel.
            // This tune still climbs its ladder; the panel's later tunes start on mpv.
            if (LiveStreamQuirks.isUntrustedCertificate(error)) currentUrl?.let { LiveStreamQuirks.rememberUntrustedCertificate(it) }
            val http = httpStatusOf(error)
            val rungInput = LiveStartRungs.Input(
                containerUnsupported = error.errorCode == PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
                formatFailure = isFormatFailure(error),
                httpStatus = http,
                decoderFailure = isDecoderFailure(error),
                decoderExhausted = isDecoderExhausted(error),
                identityRefusal = http?.let { LiveStreamQuirks.isIdentityRefusal(it) } == true,
                activeIsHls = activeIsHls,
                activeIsDash = activeRoute == StreamRoute.DASH,
                responseWasHls = tune.responseWasHls,
                responseWasDash = tune.responseWasDash,
                hlsFromHostLesson = tune.hlsFromHostLesson,
                redirectedHlsRetryDone = tune.redirectedHlsRetryDone,
                redirectedDashRetryDone = tune.redirectedDashRetryDone,
                sessionLimitSeen = tune.sessionLimitSeen,
                sessionLimitRetryDone = tune.sessionLimitRetryDone,
                fallbackUserAgentAvailable = !tune.uaRetryDone && !uaIsCustom && httpStack.currentUa != HttpClient.FALLBACK_USER_AGENT,
                decoderRebuildsDone = tune.decoderRebuilds,
                altFormatRetryDone = tune.altFormatRetryDone,
                directSourceUseful = shouldTryDirectSource(
                    directSource = tunedDirectSource,
                    currentUrl = currentUrl,
                    alreadyTried = tune.directSourceRetryDone,
                    httpStatus = http,
                ),
            )
            when (LiveStartRungs.before(rungInput)) {
                // OkHttp follows the redirect again, now with the correct manifest/segment parser.
                LiveStartRungs.Rung.REDIRECT_HLS -> { retryRedirectedStreamAsHls(); return }
                // Bug 8 — the panel was learned as HLS from another channel, but the manifest parser choked
                // on THIS one, so it may be plain TS. Reopen the same URL as TS, instead of trying an `.m3u8`
                // sibling and then handing to mpv; the panel is marked mixed only if that shows a picture.
                LiveStartRungs.Rung.DROP_HOST_HLS_LESSON -> { retryWithoutHostHlsLesson(); return }
                // The ONLY route for a stream that declares nothing: a Stalker portal hands back its own `cmd`
                // and an Xtream panel's URL we build ourselves, so neither can ever carry a `manifest_type`.
                LiveStartRungs.Rung.REDIRECT_DASH -> { retryRedirectedStreamAsDash(); return }
                // Refused only because the previous engine's session hasn't been released yet — wait it out
                // once instead of failing the channel or handing it back to mpv (see [noteSessionLimit]).
                LiveStartRungs.Rung.SESSION_WAIT -> { retryAfterSessionRelease(); return }
                else -> Unit
            }
            // Refused with a deadline rather than a verdict: the panel answered 429 and said how many
            // seconds until this channel is free again. Sit out its own countdown and ask again for the
            // identical stream (see [maybeBackOffForProvider]).
            if (maybeBackOffForProvider(error)) return
            when (LiveStartRungs.after(rungInput)) {
                // Refused on *who is asking* rather than on what was asked for: some panels blocklist player
                // User-Agents by name. mpv sends the very same default UA and can only reproduce this.
                LiveStartRungs.Rung.FALLBACK_USER_AGENT -> { retryWithFallbackUserAgent(); return }
                // Every hardware decoder on the device is taken (Multiview's real ceiling). A rebuild cannot
                // conjure one, and mpv would fail the same way, so this one says what it is and stops.
                LiveStartRungs.Rung.DECODER_EXHAUSTED -> {
                    LiveDiagnosticsLog.event("decoder exhausted — no MediaCodec instance available")
                    // A failed load, so the state says so at once and the open watchdog stands down.
                    failLoad(DECODER_EXHAUSTED_REASON, PlaybackFailure.DecoderExhausted)
                    return
                }
                // A hardware decoder that died before the first frame is usually recoverable on a FRESH
                // MediaCodec (see [rebuildDecoderAndRetry]).
                LiveStartRungs.Rung.REBUILD_DECODER -> { rebuildDecoderAndRetry(error.errorCodeName); return }
                // The endpoint we were given is the wrong shape for this channel (see [retryAlternateFormat]).
                LiveStartRungs.Rung.ALT_FORMAT -> { retryAlternateFormat(); return }
                // THE last rung: the panel's own address for this channel (see [retryDirectSource]).
                LiveStartRungs.Rung.DIRECT_SOURCE -> { retryDirectSource(); return }
                else -> Unit
            }
            // Never opened → a stream ExoPlayer can't handle; the VM falls back to mpv on this ERROR.
            _state.value = State.ERROR
            _isPlaying.value = false
            _buffering.value = false
            val raw = tune.lastCodecError ?: diagnostics.recentError()
                ?: error.errorCodeName + ((error.cause?.message ?: error.message)?.let { ": $it" } ?: "")
            _error.value = PlayerErrors.visibleFailure(raw, currentUrl, PlaybackFailure.Channel)
            _errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo.exoSpec(), raw)
        }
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
        player?.let { it.setVideoSurface(s); pulse.ask(it, "the new surface", report = true) }
        awaitingFreshSurface = false
        prepareOnSurface?.let { start -> mainHandler.removeCallbacks(start); start.run() }
    }

    /** The OK that opened full screen, until its first picture there. Only for the log. */
    private var fullScreenAskedMs: Long? = null

    /** When this tune's first picture was really shown; null before. */
    private val _pictureAt = MutableStateFlow<Long?>(null)

    /**
     * Returns once the preview has shown a picture and kept it for a moment, or cannot show one, or after
     * [limitMs]. A decoder that is moved to another surface while it starts can hang for good on some TVs, so
     * the full-screen player opens after that. At once for a picture that is already there.
     */
    suspend fun awaitPicture(limitMs: Long) {
        if (surface == null || currentUrl == null || !tune.hasVideoTrack || _audioOnly.value) return
        if (_pictureAt.value == null) kotlinx.coroutines.withTimeoutOrNull(limitMs) {
            kotlinx.coroutines.flow.combine(_pictureAt, _state) { shown, now -> shown != null || now == State.ERROR || now == State.IDLE }
                .first { it }
        }
        val shown = _pictureAt.value ?: return
        val left = shown + PICTURE_SETTLE_MS - android.os.SystemClock.elapsedRealtime()
        if (left > 0) kotlinx.coroutines.delay(left)
    }

    /** Whether the preview shows a picture; only for the log. */
    val hasPicture: Boolean get() = _pictureAt.value != null

    /**
     * The surface is gone. A playing decoder moves on to the next one without a pause. One that has not shown
     * a picture yet is not moved: it lets go, and the channel starts again on the surface that comes, so the
     * decoder begins there. The old connection is closed before the new request ([LiveConnections]).
     */
    private fun surfaceGone() {
        val p = player ?: return
        val url = currentUrl
        if (pulse.silentMs(p) >= HANGING_ON_SURFACE_MS) { onPlayerHangs(p); return }
        val starting = url != null && _pictureAt.value == null && tune.hasVideoTrack && !_audioOnly.value && !tune.gaveUp &&
            !awaitingFreshSurface && (_state.value == State.LOADING || _state.value == State.PLAYING)
        if (!starting) { p.clearVideoSurface(); return }
        LiveDiagnosticsLog.event("surface changed before the first picture — the channel starts on the next surface")
        decoderReleaseAsked("surface change")
        tune.hasPlayed = false
        tune.stoppingIntentionally = p.playbackState != Player.STATE_IDLE
        p.stop()
        tune.stoppingIntentionally = false
        p.clearVideoSurface()
        mainHandler.removeCallbacks(openWatchdog); mainHandler.removeCallbacks(progressWatchdog); mainHandler.removeCallbacks(stallWatchdog)
        _state.value = State.LOADING; _buffering.value = true
        awaitingFreshSurface = true
        prepareOnFreshSurface(p, url!!)
    }

    // --- A player that hangs -------------------------------------------------------------------------

    private val connections = LiveConnections(LiveDiagnosticsLog::event, android.os.SystemClock::elapsedRealtime)
    private var connectionOwner = LiveConnections.Owner()

    /** This opening of the channel, for its connections; renewed by every [reprepare]. */
    @Volatile private var load = LiveConnections.Load()
    private val pulse = PlayerPulse(mainHandler, android.os.SystemClock::elapsedRealtime, LiveDiagnosticsLog::event, ::onPlayerHangs)

    /** Players that hang and were given up; each is released as soon as its thread answers again. */
    private val retired = ArrayList<ExoPlayer>()

    /** For tests: how long a player may stay silent. */
    internal var stuckAfterMs: Long by pulse::stuckAfterMs

    private var decoderReleaseAskedMs = 0L

    private fun decoderReleaseAsked(why: String) {
        decoderReleaseAskedMs = android.os.SystemClock.elapsedRealtime()
        LiveDiagnosticsLog.event("video decoder release asked: $why")
    }

    /** The player is not needed any more. One that hangs is not waited for. */
    private fun letPlayerGo() {
        val p = player ?: return
        if (pulse.silentMs(p) >= HANGING_ON_SURFACE_MS) { retirePlayer("released while it hangs"); return }
        decoderReleaseAsked("player released")
        pulse.forget()
        p.removeListener(listener)
        p.release()
        player = null
        videoRenderer = null
    }

    /**
     * Gives the player up without waiting for it: its connection is closed first, it can never open another
     * one, and it is released later, when its own thread comes back, so the hung decoder never blocks the
     * main thread.
     */
    private fun retirePlayer(why: String) {
        val p = player ?: return
        LiveDiagnosticsLog.event("player given up: $why")
        pulse.forget()
        p.removeListener(listener)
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
    private fun onPlayerHangs(p: ExoPlayer) {
        if (player !== p) return
        retirePlayer("it does not react")
        if (currentUrl == null) return
        if (tune.hangRecovered || retired.size >= MAX_RETIRED) {
            failTerminally("the player hung again", PlaybackFailure.DecoderBusy)
            return
        }
        tune.hangRecovered = true
        LiveDiagnosticsLog.event("recovery: a new player for this channel")
        rebuildDecoderAndSurface()
    }

    /** Set by [releaseDecoderForUhd] until the replacement surface arrives: a decoder started before
     *  then would run on Media3's placeholder and die when moved to the real one (see [play]). */
    private var awaitingFreshSurface = false

    /** A [play] holding its prepare for that surface; runs on its arrival, or after [FRESH_SURFACE_WAIT_MS]. */
    private var prepareOnSurface: Runnable? = null

    /** [reprepare], held until the replacement surface arrives while one is awaited. */
    private fun prepareOnFreshSurface(p: ExoPlayer, url: String) {
        if (!awaitingFreshSurface) { reprepare(p, url); return }
        // Just after a decoder and surface release: start the decoder on the new surface, not on a
        // placeholder that it would have to leave (see [releaseDecoderForUhd]). Bounded, so a screen that
        // never supplies one still plays as before.
        LiveDiagnosticsLog.event("waiting for the new video surface before starting the decoder")
        val start = Runnable {
            prepareOnSurface = null
            awaitingFreshSurface = false
            if (player === p && currentUrl == url) reprepare(p, url)
        }
        prepareOnSurface = start
        mainHandler.postDelayed(start, FRESH_SURFACE_WAIT_MS)
    }

    private fun cancelPrepareOnSurface() {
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
        if (turnedOn) liveStreamInfo.ensureFpsMeasurement()
    }

    /** Detach [s] only if it's still the surface in use. A surface-generation bump swaps one SurfaceView
     *  for another, and the outgoing view's `surfaceDestroyed` can land after the incoming view's
     *  `surfaceCreated` — a plain `setSurface(null)` would then throw away the good new surface. */
    fun detachSurface(s: Surface) {
        if (surface !== s) return
        setSurface(null)
    }

    /** Bumped whenever the video output surface must be thrown away and rebuilt; [ExoPreviewSurface]
     *  keys its SurfaceView on this, so a new value means a brand-new [Surface]. */
    private val _surfaceGeneration = MutableStateFlow(0)
    val surfaceGeneration: StateFlow<Int> = _surfaceGeneration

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
    private fun recreateSurface() {
        _surfaceGeneration.value++
    }

    /** Fully release the ExoPlayer instance (and its MediaCodec) — used when leaving a UHD channel so the
     *  4K hardware decoder is handed back cleanly instead of parked/reused, and recreate the surface with
     *  it (see [recreateSurface]). The next [play] lazily rebuilds via `player ?: build()`; it may run
     *  before the replacement surface arrives, so the old surface is forgotten here — that window cannot
     *  take another 4K codec, and one started on it and then moved to the new surface never shows a
     *  second frame (measured on the TCL: Realtek's HEVC decoder logs "surface changed" and stops). With
     *  no surface Media3 starts the codec on a placeholder and moves it the same way, so [play] also holds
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
        /** This playlist's Live latency override; null follows the global setting. */
        liveBufferOverride: LiveBuffer.Override? = null,
        /** Per-channel HTTP headers serialized as `Key: Value` per line (M3U); null for none. */
        httpHeaders: String? = null,
        /** Widevine/ClearKey licence details for this channel; null for an unprotected stream. */
        drmConfig: String? = null,
        /** The container this channel declares for itself (M3U `#KODIPROP:…manifest_type`), as
         *  [tv.own.owntv.core.player.ManifestType.key]; null means "infer from the URL", which is what
         *  every channel did before v43. */
        manifestType: String? = null,
        /** The panel's own URL for this channel (Xtream `direct_source`); a LAST-RESORT retry only,
         *  never the URL tuned first — see [tv.own.owntv.core.database.entity.ChannelEntity.directSource]. */
        directSource: String? = null,
    ) {
        LiveDiagnosticsLog.event("play() engine=$engineId url=${HttpClient.redactUrl(url)} muted=$muted")
        // The player still hangs on the channel being left: this one starts on a new player at once.
        if (pulse.silentMs(player) >= HANGING_ON_ZAP_MS) retirePlayer("the next channel was chosen")
        _pictureAt.value = null
        // THE reset. Everything a new channel must not inherit from the previous one lives in
        // [TuneState], so forgetting it is one assignment that cannot be partially done.
        tune = TuneState(playStartedMs = android.os.SystemClock.elapsedRealtime())
        // The CH+/− press that caused this tune (if any) is claimed now, so only this tune is timed from it.
        val zapPress = ZapTiming.shared.claim(tune.playStartedMs)
        if (zapPress != null) fullScreenAskedMs = null
        firstFrameGate.arm(tune.playStartedMs, zapPress)
        httpStack.deadlineMisses.set(0); httpStack.deadlineArmed = false
        cancelPrepareOnSurface() // the previous channel's held prepare
        _stalledSinceMs.value = null
        pendingReload = null // the previous channel's; an answer on this one must never bring it forward
        // Read BEFORE the player is (re)built below — the load control is fixed at construction.
        settingsAndAudio.prerollOverrideSecs = prerollSecsOverride
        settingsAndAudio.liveBufferOverride = liveBufferOverride
        // Remember the request identity for the recovery paths (see [tunedUserAgent]).
        tunedUserAgent = userAgent; tunedPrerollSecs = prerollSecsOverride; tunedHttpHeaders = httpHeaders
        tunedLiveBufferOverride = liveBufferOverride
        tunedDrmConfig = drmConfig
        tunedManifestType = manifestType
        tunedDirectSource = directSource
        currentDrm = tv.own.owntv.core.drm.DrmConfig.decode(drmConfig)
        currentManifestType = tv.own.owntv.core.player.ManifestType.decode(manifestType)
        httpStack.currentHeaders = StreamHeaders.decode(httpHeaders)
        // A channel's own User-Agent is more specific than the playlist-wide one, so it wins.
        val configuredUa = StreamHeaders.userAgentOf(httpStack.currentHeaders) ?: userAgent?.takeIf { it.isNotBlank() }
        uaIsCustom = configuredUa != null
        // A panel already caught refusing the default identity starts on the fallback one, so only the
        // channel that discovered the block ever pays for the retry (see [LiveStreamQuirks], quirk 3).
        httpStack.currentUa = configuredUa
            ?: HttpClient.FALLBACK_USER_AGENT.takeIf { LiveStreamQuirks.blocksDefaultUserAgent(url) }
            ?: HttpClient.DEFAULT_USER_AGENT
        diagnostics.start(); diagnostics.markLoad()
        settingsAndAudio.muted = muted
        currentUrl = url
        _segmentsRefused.value = false; _audioRuns.value = false
        // A new tune supersedes any wait the previous channel was serving (the user zapped away).
        cancelProviderBackOff()
        mainHandler.removeCallbacks(stallWatchdog); mainHandler.removeCallbacks(progressWatchdog); liveStreamInfo.cancelFpsRefresh()
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(healthyReset)
        trackControls.cancelAudioOnlyConfirmation()
        _audioCount.value = 0
        _subCount.value = 0
        _subtitleOn.value = false; _cues.value = emptyList(); _audioUnsupported.value = false
        _noVideoDetected.value = false
        _audioOnlyMedia.value = false // re-decided from this stream's own track list
        _videoAspect.value = null; _videoSize.value = null; _streamChips.value = emptyList(); _videoFps.value = null
        _videoRes.value = null
        _error.value = null
        _errorInfo.value = null
        frameCounter.set(0)
        liveStreamInfo.throughputTracker.reset(); liveStreamInfo.fpsSample.resetAll(); liveStreamInfo.ptsRate.reset(); dropWatch.reset(); smoothWatch.reset(); _smoothnessHint.value = false; liveStreamInfo.dropsBaseline = currentDroppedFrames(player)
        audioWatchdog.reset()
        _currentMeta.value = meta
        livePicture.value = meta.contentKey?.takeIf { !TimeshiftServer.isLocal(url) }?.let { LivePicture(it) }
        _zoomMode.value = settingsAndAudio.defaultZoom // start new content at the user's default zoom, same as mpv/VOD
        // A different channel starts at normal volume. Re-opening the SAME one does not: a retry, a
        // decoder rebuild or a screensaver restore is the same channel continuing, and dropping the
        // boost there made a quiet channel go quiet again every time the stream hiccuped.
        // A saved copy re-opened at another point (a rewind) is the same channel continuing too.
        val sameChannelReopen = url == lastTunedUrl || TimeshiftServer.sameBuffer(url, lastTunedUrl)
        lastTunedUrl = url
        _volume.value = when {
            muted -> 0
            sameChannelReopen -> _volume.value.coerceAtLeast(settingsAndAudio.defaultVolume)
            else -> settingsAndAudio.defaultVolume
        }
        if (!sameChannelReopen) {
            settingsAndAudio.preMuteVolume = null // a HUD mute's level belongs to the channel it was made on
            settingsAndAudio.applyAudioDelay(settingsAndAudio.baseAudioDelayMs)
            _audioDelayRemembered.value = false
            _videoQualityPick.value = null // a Quality pick belongs to the channel it was made on
        }
        _videoQualities.value = emptyList()
        trackControls.applyRememberedPrefs(meta.contentKey ?: url)
        trackControls.recallTracks(meta.contentKey ?: url)
        // Apple FairPlay: no Android device can decrypt it, so opening it would only end in a licence
        // failure. Say so at once (failLoad also stops the previous channel).
        if (currentDrm?.scheme == tv.own.owntv.core.drm.DrmConfig.Scheme.FAIRPLAY) {
            LiveDiagnosticsLog.event("FairPlay-protected channel — not playable on Android")
            failLoad(FAIRPLAY_REASON)
            return
        }
        _state.value = State.LOADING
        _buffering.value = true
        runCatching {
            // A LoadControl is fixed when the player is constructed, and this engine keeps ONE player alive
            // across tunes — so a setting changed while nothing was playing, or a per-playlist override that
            // differs from the last channel's, would otherwise never take effect (the "Pre-buffer
            // does nothing" report). Drop the player whenever the numbers it was built with no longer match.
            val wanted = LiveBuffer.loadControlFor(settingsAndAudio.effectiveLiveBufferSecs(), settingsAndAudio.effectivePrerollSecs())
            if (player != null && (settingsAndAudio.builtLoadControl != wanted || (settingsAndAudio.memoryPressure && !settingsAndAudio.builtLowRam) || settingsAndAudio.builtTunneled != settingsAndAudio.wantTunneling() ||
                    settingsAndAudio.builtHwDecoding != settingsAndAudio.hwDecodingEnabled)) {
                LiveDiagnosticsLog.event("player stale (load_control was=${settingsAndAudio.builtLoadControl} want=$wanted, hw decoding was=${settingsAndAudio.builtHwDecoding} want=${settingsAndAudio.hwDecodingEnabled}) — rebuilding player")
                letPlayerGo()
            }
            if (player == null && retired.size >= MAX_RETIRED) {
                failTerminally("$MAX_RETIRED players still hang", PlaybackFailure.DecoderBusy)
                return
            }
            val p = player ?: build().also { player = it }
            startBuffer.begin(meta.contentKey ?: url, preBuffer = (settingsAndAudio.prerollOverrideSecs ?: settingsAndAudio.livePrerollSecs) > 0)
            LiveDiagnosticsLog.event("start buffer ${startBuffer.thresholdMs(wanted.bufferForPlaybackMs)}ms")
            // May be null right after a surface-generation bump — setSurface attaches it a frame later.
            surface?.let { p.setVideoSurface(it) }
            // Assume video until the tracks arrive, so a muted preview never leaks a frame of audio while
            // the stream is still being sniffed; rebuildTracks() relaxes this for audio-only streams.
            tune.hasVideoTrack = true
            settingsAndAudio.applyMute(force = true)
            settingsAndAudio.applyMaxVideoHeight() // survives a player rebuild, exactly as the mute and language prefs do
            settingsAndAudio.applyLanguagePrefs() // survives a player rebuild, and seeds a player built before the setting arrived
            trackControls.setVideoTrackDisabled(_audioOnly.value) // survives a player rebuild while Audio Mode is on
            // An open that buffers but never starts would otherwise hold the spinner forever — see
            // [openWatchdog]. Armed for every tune, pre-roll or not: branch (1) doesn't need one.
            prepareOnFreshSurface(p, url)
        }.onFailure {
            android.util.Log.w(LiveDiagnosticsLog.TAG, "preview play() failed for ${HttpClient.redactUrl(url)}", it)
            LiveDiagnosticsLog.event("play() failed: ${it.message}")
            _state.value = State.ERROR
            val raw = tune.lastCodecError ?: diagnostics.recentError() ?: it.message
            _error.value = PlayerErrors.visibleFailure(raw, url, PlaybackFailure.Channel)
            _errorInfo.value = raw?.let { r -> ErrorInfo(PlayerErrors.reasonFor(r), liveStreamInfo.exoSpec(), r) }
        }
    }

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
    fun setMaxVideoHeight(height: Int?) = settingsAndAudio.setMaxVideoHeight(height)

    /** The Quality menu: [height] for this channel, or null for Auto (the Settings limit). */
    override fun selectVideoQuality(height: Int?) = settingsAndAudio.selectVideoQuality(height)

    /** Multiview tiles never tunnel (several tunneled decoders at once is what cheap TVs fail at). */
    fun setTunnelingAllowed(allowed: Boolean) = settingsAndAudio.setTunnelingAllowed(allowed)

    /** Which instance this is, so several engines' lines can be told apart in one log. */
    private val engineId: String get() = Integer.toHexString(System.identityHashCode(this))

    fun setMuted(m: Boolean) = settingsAndAudio.setMuted(m)

    @Volatile private var backgroundRestore: TunedRequest? = null

    /** The current channel as it was tuned, at [url] (a Stalker retry swaps in a freshly minted one). */
    private fun tunedRequest(url: String) = TunedRequest(
        url, settingsAndAudio.muted, _currentMeta.value, tunedUserAgent, tunedPrerollSecs, tunedLiveBufferOverride,
        tunedHttpHeaders, tunedDrmConfig, tunedManifestType, tunedDirectSource,
    )

    private fun play(r: TunedRequest) = play(
        r.url, muted = r.muted, meta = r.meta, userAgent = r.userAgent, prerollSecsOverride = r.prerollSecs,
        liveBufferOverride = r.liveBufferOverride, httpHeaders = r.httpHeaders, drmConfig = r.drmConfig,
        manifestType = r.manifestType, directSource = r.directSource,
    )

    /** Backgrounded (screensaver / Home): remember what's playing, then free the stream. Paired with
     *  [onAppForegrounded]. */
    fun onAppBackgrounded() {
        currentUrl?.let { backgroundRestore = tunedRequest(it) }
        stop()
    }

    /** Foregrounded: re-tune the live channel that was freed while backgrounded (at the live edge), so it
     *  resumes instead of sitting on a dead/empty stream. No-op if something is already playing. */
    fun onAppForegrounded() {
        val r = backgroundRestore ?: return
        backgroundRestore = null
        if (currentUrl != null) return
        play(r)
    }

    /** Drop any pending restore (e.g. on profile switch — don't bring back the previous user's channel). */
    fun discardBackgroundRestore() { backgroundRestore = null }

    /** How far into the current stream playback is, in ms; 0 with nothing loaded. A saved copy's clock. */
    fun livePositionMs(): Long = player?.currentPosition?.coerceAtLeast(0L) ?: 0L

    /** Stop playback and free the decoder/connection (e.g. before mpv takes over for fullscreen). Keeps the
     *  ExoPlayer instance alive for the next preview. */
    fun stop() {
        _audioDelayTunneled.value = false
        LiveDiagnosticsLog.event("stop() — intentional")
        tune.stoppingIntentionally = true
        currentUrl = null
        livePicture.value = null
        tune.hasPlayed = false; httpStack.deadlineArmed = false; tune.retryCount = 0; tune.reconnectPending = false; tune.gaveUp = false; tune.decoderRebuilds = 0
        tune.failingSinceMs = 0L; _stalledSinceMs.value = null; pendingReload = null
        cancelProviderBackOff(); tune.providerBackOffs = 0
        mainHandler.removeCallbacks(stallWatchdog); mainHandler.removeCallbacks(progressWatchdog); liveStreamInfo.cancelFpsRefresh()
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(healthyReset)
        cancelPrepareOnSurface()
        frameCounter.set(0); tune.lastFrameCount = 0; tune.everRendered = false; tune.lastProgressPos = -1L; tune.frozenChecks = 0
        tune.audioTrackList = emptyList(); tune.audioSelections = emptyList(); _audioCount.value = 0
        tune.textTrackList = emptyList(); tune.textSelections = emptyList(); _subCount.value = 0
        _subtitleOn.value = false; _cues.value = emptyList(); _audioUnsupported.value = false
        _noVideoDetected.value = false; tune.noVideoTriggered = false; tune.readySinceMs = 0L
        _audioOnlyMedia.value = false // re-decided from this stream's own track list
        trackControls.cancelAudioOnlyConfirmation()
        tune.hasAudioTrack = false
        tune.hasVideoTrack = true
        _videoAspect.value = null; _videoSize.value = null; _streamChips.value = emptyList(); _videoFps.value = null
        _videoRes.value = null // else the next channel's HUD opens showing the previous one's resolution badge
        _state.value = State.IDLE
        // Said here, not left to STATE_IDLE: a player already idle mid-reconnect raises no new state, and
        // a phone keeps its screen on while an engine reports buffering.
        _buffering.value = false
        if (pulse.silentMs(player) >= HANGING_ON_SURFACE_MS) retirePlayer("stopped while it hangs")
        player?.run { stop(); clearMediaItems() }
        releaseHttpConnections()
        // Leaving a UHD channel (back / exit fullscreen / background): fully release the 4K decoder.
        releaseDecoderForUhd()
    }

    /**
     * Drop the playback pool's now-idle sockets instead of letting OkHttp hold them for its default
     * 5 idle minutes.
     *
     * A panel that allows one session per account (see [LiveStreamQuirks.isSessionLimit]) refuses the
     * *second* client, so after a handoff a pooled ExoPlayer connection locks mpv out of the channel the
     * user just asked for — mpv/FFmpeg has its own HTTP stack and cannot reuse it. Eviction only closes
     * connections no call is using; anything in flight is untouched.
     *
     * This clears [StreamingHttpClient]'s own pool, not the app-wide one, so EPG/metadata/image
     * connections keep their keep-alive across a zap.
     */
    private fun releaseHttpConnections() = HttpEvictor.evict(streamingHttp)

    fun release() {
        _audioDelayTunneled.value = false
        LiveDiagnosticsLog.event("release() — intentional")
        settingsAndAudio.releaseLoudness()
        tune.stoppingIntentionally = true
        cancelProviderBackOff(); tune.providerBackOffs = 0
        mainHandler.removeCallbacks(stallWatchdog)
        mainHandler.removeCallbacks(progressWatchdog)
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(healthyReset)
        trackControls.cancelAudioOnlyConfirmation()
        cancelPrepareOnSurface()
        awaitingFreshSurface = false
        letPlayerGo()
        surface = null
        currentUrl = null
        httpStack.deadlineArmed = false
        sawUhd = false
        _state.value = State.IDLE
        settingsAndAudio.cancelSettings()
        scope.cancel()
    }

    /** Live auto-reconnect: re-fetch [currentUrl] from the live edge after a mid-stream error/stall. Backs
     *  off and gives up after [MAX_RECONNECTS] attempts or RECONNECT_GIVE_UP_MS, whichever comes first
     *  (then the HUD's Retry button takes over).
     *  tune.retryCount is reset to 0 as soon as playback goes healthy again (STATE_READY).
     *
     *  For an expiring-URL source (Stalker) the reconnect must NOT replay the now-dead
     *  resolved URL — a [reconnectUrlProvider] mints a fresh one first (null/absent → replay as-is,
     *  which is correct for M3U/Xtream and direct-URL Stalker portals). */
    private fun reconnect(
        reason: String,
        fastHlsHttpRecovery: Boolean = false,
        immediate: Boolean = false,
        /** The panel refused for a session still in use: a fixed wait, not counted as an attempt. */
        sessionBusy: Boolean = false,
    ) {
        mainHandler.removeCallbacks(stallWatchdog); mainHandler.removeCallbacks(progressWatchdog); liveStreamInfo.cancelFpsRefresh()
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(healthyReset) // this attempt is a failure, not a recovery
        val p = player
        val url = currentUrl
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (p == null || url == null || ladderSpent(nowMs)) {
            val failingSecs = if (tune.failingSinceMs > 0L) (nowMs - tune.failingSinceMs) / 1000 else 0L
            LiveDiagnosticsLog.event("reconnect exhausted ($reason) at ${tune.retryCount}/$MAX_RECONNECTS after ${failingSecs}s — giving up")
            tune.gaveUp = true
            _stalledSinceMs.value = null
            _state.value = State.ERROR; _isPlaying.value = false; _buffering.value = false
            // The err: line under the error. With nothing more specific to show, say what happened rather
            // than the last reconnect's internal trigger ("buffering stalled" read as a double negative).
            val raw = tune.lastCodecError ?: diagnostics.recentError()
                ?: "no data for ${failingSecs}s; gave up after ${tune.retryCount} reconnects"
            _error.value = PlayerErrors.visibleFailure(raw, currentUrl, PlaybackFailure.LostConnection)
            _errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo.exoSpec(), raw)
            return
        }
        if (tune.failingSinceMs == 0L) tune.failingSinceMs = nowMs // a fresh run, or the picture came back since
        if (!sessionBusy) tune.retryCount++
        tune.reconnectPending = true
        _error.value = null; _errorInfo.value = null; _state.value = State.LOADING; _buffering.value = true
        LiveDiagnosticsLog.event("reconnect attempt ${tune.retryCount}/$MAX_RECONNECTS reason=$reason")
        // A brief HTTP failure on HLS reconnects fast (segments are small and the next one is seconds
        // away), but it does NOT get its retry count forgiven here: only [healthyReset] — sustained
        // playback — clears the ladder. Forgiving on a bare READY let a feed that died 10 s later loop
        // forever without ever reaching the honest "Lost connection" end state.
        val delayMs = when {
            immediate -> 0L
            sessionBusy -> SESSION_BUSY_RETRY_MS
            fastHlsHttpRecovery -> hlsHttpReconnectDelayMs(tune.retryCount)
            else -> reconnectDelayMs(tune.retryCount)
        }
        // Resolve a fresh URL off-main (Stalker create_link is a network call) before the delayed reload.
        val provider = reconnectUrlProvider
        // The tune this reconnect belongs to: the same address tuned again is a different tune.
        val forTune = tune
        scope.launch {
            val fresh = if (provider != null) {
                withContext(Dispatchers.IO) {
                    runCatching { provider.freshUrl() }
                        .onFailure { LiveDiagnosticsLog.event("reconnect fresh-url failed: ${it.message}") }
                        .getOrNull()
                }
            } else null
            // Coalesce the backoff delay with the resolve: whichever is later wins, but the resolve must
            // complete before we reload. Post the reload so it lands on the main thread's Looper after delay.
            lateinit var reload: Runnable
            reload = Runnable {
                // Only its own: a reload left over from a channel since left must not clear the current one's.
                if (pendingReload === reload) pendingReload = null
                if (tune !== forTune) return@Runnable // a newer tune, even of the same address: not its reconnect
                if (currentUrl != url) { tune.reconnectPending = false; return@Runnable } // superseded (zapped / stopped)
                tune.reconnectPending = false
                // Media3 kept retrying during the delay and got the stream back by itself. Re-preparing now
                // would tear down a stream that is already playing or already refilling — measured: a
                // recovered channel was restarted 11s later, and a response already 450 KB in was thrown
                // away (+3s).
                // Refilling means bytes are arriving, not that something is buffered: an HLS stall starts with
                // a few hundred ms still in the buffer, and counting that skipped every reconnect of a 90 s
                // outage. Recent bytes also cover a connection that has answered but not yet buffered a sample.
                val playing = p.playbackState == Player.STATE_READY && _state.value == State.PLAYING
                val refilling = p.playbackState == Player.STATE_BUFFERING && receivingData
                if (playing || refilling) {
                    LiveDiagnosticsLog.event("reconnect skipped — the stream came back on its own")
                    // Still buffering: if this refill stalls again, the watchdog reconnects as usual.
                    if (refilling) { mainHandler.removeCallbacks(stallWatchdog); mainHandler.postDelayed(stallWatchdog, STALL_MS) }
                    return@Runnable
                }
                val loadUrl = fresh ?: url // null provider/result → replay the (still-valid) stored URL
                if (fresh != null && fresh != url) {
                    currentUrl = fresh // adopt the refreshed URL so a later reconnect compares against it
                    LiveDiagnosticsLog.event("reconnect re-resolved expiring URL (${HttpClient.redactUrl(fresh)})")
                }
                runCatching {
                    reprepare(p, loadUrl) // fresh fetch (live edge)
                }.onFailure { _state.value = State.ERROR; _error.value = PlaybackFailure.LostConnection }
                // The player can stay in BUFFERING across the re-prepare, so no state change re-arms the
                // watchdog — and without it a reconnect that doesn't open would be the ladder's last.
                if (tune.hasPlayed && !tune.gaveUp) {
                    mainHandler.removeCallbacks(stallWatchdog); mainHandler.postDelayed(stallWatchdog, STALL_MS)
                }
            }
            if (tune !== forTune) return@launch // tuned again while the fresh URL was resolved
            pendingReload = reload
            mainHandler.postDelayed(reload, delayMs)
        }
    }

    private fun onResponseDeadlineMissed(host: String) {
        val misses = httpStack.deadlineMisses.incrementAndGet()
        LiveDiagnosticsLog.event(
            "no response from ${HttpClient.redactHost(host)} within ${RESPONSE_DEADLINE_MS}ms — request abandoned ($misses in a row)",
        )
        // HLS keeps refreshing and fetching from the media server the panel picked, so Media3's retry goes
        // straight back to the silent one. Twice in a row on a channel that played: rejoin through the
        // panel, which picks again. (Raw TS needs nothing more: each retry already goes through the panel.)
        if (activeIsHls && tune.hasPlayed && !tune.gaveUp && !tune.reconnectPending &&
            misses >= HLS_DEADLINE_MISSES_TO_RECONNECT
        ) {
            httpStack.deadlineMisses.set(0)
            reconnect("media server not answering", immediate = true)
        }
    }

    /** The scheduled reload of a pending [reconnect], so an answer from the server can bring it forward. */
    private var pendingReload: Runnable? = null

    /**
     * A live HLS segment came back 403/404/410. Only a 403 on a load that has never delivered a segment is
     * evidence here ([SegmentRefusals]); the reconnect and the live-edge recovery handle the rest.
     *
     * The traced panel signs every segment URL with a short-lived token and then answers **all** of them
     * `403 "Invalid token 2"` while the playlist itself keeps returning 200 — not one segment of the
     * eight in the window ever succeeded. Media3 can only re-issue the exact URL it resolved from the
     * playlist snapshot, so there is no offset, buffer size or retry count that rescues this: an earlier
     * attempt at moving the playhead 40/60/90 s back into the window failed at every rung, because
     * sitting further back makes the token *more* stale, not less.
     *
     * So the moment [LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF] *distinct* segments have been refused,
     * stop: flag it for the ViewModel, which hands the channel to mpv — FFmpeg re-reads the playlist and
     * fetches with a fresh token, which is exactly why the same channel plays there. What is remembered of
     * it is the tune controller's to decide ([SegmentLessons]); the preview alone teaches nothing.
     */
    private fun noteSegmentRefusal(segmentUri: String, status: Int) {
        if (currentUrl == null) return
        val segments = tune.segments
        if (!segments.onRefused(segmentUri, status)) return
        if (segments.count == 1) liveStreamInfo.logHlsPlaylist("segment HTTP $status")
        LiveDiagnosticsLog.event(
            "segment refused (HTTP $status) ${segments.count}/${LiveStreamQuirks.REFUSALS_BEFORE_HANDOFF} " +
                "distinct segments on this load, none delivered",
        )
        if (!segments.proved) return
        if (_segmentsRefused.value) return // already handed over
        LiveDiagnosticsLog.event("provider refuses its own signed segment URLs — ExoPlayer cannot re-sign them")
        _segmentsRefused.value = true
        // The user sees a channel that "just works after a pause" — this is the line that explains why,
        // and it is the one piece of evidence a provider-specific report needs.
        PlaybackErrorLog.event(
            context, "ExoPlayer", live = true,
            reason = PlayerFailureReason.MPV_HANDOFF,
            detail = "provider refused $status on ${segments.count} signed segment URLs",
        )
    }

    /**
     * The panel refused us because its one allowed session is still held — almost always by mpv, which
     * this engine just took over from.
     *
     * The stream is fine and the URL is right; we are simply the second client. The socket the other
     * engine held has to finish closing and the panel has to notice, which takes longer than the handoff
     * delay, so the answer is to wait and ask again once rather than to fail the channel or bounce it
     * back to mpv (which would hand the session straight back and make the toggle useless).
     */
    private fun noteSessionLimit(uri: String) {
        val url = currentUrl ?: return
        LiveStreamQuirks.rememberSessionLimit(url)
        if (tune.sessionLimitSeen) return // one log line per load is enough; the retry is already armed
        tune.sessionLimitSeen = true
        LiveDiagnosticsLog.event(
            "provider refused with HTTP 458 (account session still in use) uri=${HttpClient.redactUrl(uri)}",
        )
        PlaybackErrorLog.event(
            context, "ExoPlayer", live = true,
            reason = PlayerFailureReason.ONE_SESSION_PROVIDER,
            detail = "HTTP 458 while the previous engine's session was still open — waiting and retrying once",
        )
    }

    /**
     * Give the previous engine's session time to actually die, then try the same channel once more.
     * Only for [noteSessionLimit] — a retry helps nothing when the URL or the stream is the problem.
     */
    private fun retryAfterSessionRelease() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.sessionLimitRetryDone = true
        showReopening()
        LiveDiagnosticsLog.event("waiting ${SESSION_RELEASE_MS}ms for the provider to free the account session, then retrying")
        reopenLater(p, url, messageUrl = null, delayMs = SESSION_RELEASE_MS)
    }

    /**
     * The panel refused this tune with `429` **and told us when to come back** (`Retry-After: 13`).
     *
     * That is not a verdict on the channel: it is the account still holding the stream the user just left,
     * counted down in seconds. Nothing about the request is wrong, so nothing about it changes — same
     * engine, same format, same URL, same identity, same headers. The channel keeps its spinner, shows the
     * panel's own words with a live countdown, and re-asks the instant the panel said to; a further 429
     * simply restarts the countdown with the newer value. Pressing Retry twice by hand — which is what the
     * user had to do — is exactly this, done manually and with worse timing.
     *
     * Bounded by [MAX_PROVIDER_BACKOFFS] so a panel whose slot never frees still ends on the honest error
     * screen instead of re-asking for the rest of the evening.
     */
    private fun maybeBackOffForProvider(error: PlaybackException): Boolean {
        if (httpStatusOf(error) != HTTP_TOO_MANY_REQUESTS) return false
        val secs = tune.providerRetryAfterSecs ?: return false // no deadline named → nothing to wait for
        val url = currentUrl ?: return false
        if (player == null) return false
        if (tune.providerBackOffs >= MAX_PROVIDER_BACKOFFS) {
            LiveDiagnosticsLog.event("provider still refusing after ${tune.providerBackOffs} waits — letting the failure through")
            return false
        }
        tune.providerBackOffs++
        tune.providerRetryAfterSecs = null // the next refusal brings its own deadline
        _isPlaying.value = false
        _error.value = null; _errorInfo.value = null
        _state.value = State.LOADING; _buffering.value = true
        // The open watchdog is still polling this load's empty buffer; left standing, its "pre-buffer
        // unreachable" branch would reopen the stream in the middle of the countdown.
        mainHandler.removeCallbacks(openWatchdog)
        mainHandler.removeCallbacks(backOffTick)
        _providerBackOff.value = ProviderBackOff(HTTP_TOO_MANY_REQUESTS, providerBackOffMessage(url), secs)
        LiveDiagnosticsLog.event(
            "provider asked for ${secs}s (HTTP $HTTP_TOO_MANY_REQUESTS Retry-After) — waiting, then retrying the " +
                "same URL on the same engine (${tune.providerBackOffs}/$MAX_PROVIDER_BACKOFFS)",
        )
        // Once per tune: the user-visible log should say the channel was queued, not spam a line a second.
        if (tune.providerBackOffs == 1) {
            PlaybackErrorLog.event(
                context, "ExoPlayer", live = true,
                reason = PlayerFailureReason.ONE_SESSION_PROVIDER,
                detail = "HTTP $HTTP_TOO_MANY_REQUESTS with Retry-After ${secs}s — waiting it out and retrying automatically",
            )
        }
        mainHandler.postDelayed(backOffTick, 1_000L)
        return true
    }

    /** The panel's own explanation of the refusal, shortened to its first sentence — the countdown line
     *  has to stay readable across a room, and "Channel limit has been reached." already says it. */
    private fun providerBackOffMessage(url: String): String? {
        val full = LiveStreamQuirks.providerMessage(url, HTTP_TOO_MANY_REQUESTS) ?: return null
        val end = full.indexOf(". ")
        return if (end >= MIN_PROVIDER_SENTENCE) full.substring(0, end + 1) else full
    }

    /** One tick of the visible countdown; the last one performs the retry. */
    private val backOffTick = object : Runnable {
        override fun run() {
            val pending = _providerBackOff.value ?: return
            val left = pending.secondsLeft - 1
            if (left > 0) {
                _providerBackOff.value = pending.copy(secondsLeft = left)
                mainHandler.postDelayed(this, 1_000L)
                return
            }
            _providerBackOff.value = null
            retryAfterProviderBackOff()
        }
    }

    /** Re-ask for the channel the panel deferred. Deliberately identical to the load that was refused. */
    private fun retryAfterProviderBackOff() {
        if (tune.gaveUp) return // the channel was given up during the wait
        val p = player ?: return
        val url = currentUrl ?: return
        LiveDiagnosticsLog.event("provider back-off elapsed — retrying the same URL on the same engine")
        reopen(p, url, messageUrl = null)
    }

    /** Drop a pending provider wait — a new tune, a stop, a release or the user zapping away supersedes it. */
    private fun cancelProviderBackOff() {
        mainHandler.removeCallbacks(backOffTick)
        _providerBackOff.value = null
        tune.providerRetryAfterSecs = null
    }

    /**
     * Try the channel's other endpoint form once: `…/ch.m3u8` ⇄ `…/ch.ts`, query kept intact.
     *
     * mpv has had this rung for a long time; ExoPlayer had none, so a panel that publishes one form in
     * the playlist and serves the other could only be rescued by handing the whole channel over — a
     * visible engine swap for what is one character of URL. Once per load, and only for a genuine
     * format failure ([isFormatFailure]); if the sibling fails too, the normal ERROR path runs and the
     * fallback ladder continues exactly as before.
     */
    private fun retryAlternateFormat() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.altFormatRetryDone = true
        val alt = LiveStreamQuirks.alternateFormatUrl(url)?.takeIf { it != url } ?: return
        // A channel already known to have no HLS sibling shouldn't be asked for one again this session.
        if (LiveStreamQuirks.isExplicitHlsUrl(alt) && LiveStreamQuirks.lacksHlsVariant(url)) return
        currentUrl = alt
        tune.forceHlsForCurrentLoad = false
        tune.responseWasHls = false
        tune.forceDashForCurrentLoad = false
        tune.responseWasDash = false
        showReopening()
        LiveDiagnosticsLog.event("stream didn't open — trying the ${alt.substringBefore('?').substringAfterLast('.')} form of this channel")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "trying alternate format: ${HttpClient.redactUrl(alt)}")
        reopenLater(p, alt)
    }

    /**
     * Try the same channel once more under [HttpClient.FALLBACK_USER_AGENT].
     *
     * For the WAF that refuses the default player identity outright (quirk 3 in [LiveStreamQuirks]).
     * Worth answering here rather than leaving it to the fallback ladder: mpv sends the same default UA,
     * so without this the channel walks the entire ladder and dies at the far end looking exactly like a
     * dead provider. The lesson is remembered panel-wide, so the rest of the playlist opens first time.
     */
    private fun retryWithFallbackUserAgent() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.uaRetryDone = true
        httpStack.currentUa = HttpClient.FALLBACK_USER_AGENT
        LiveStreamQuirks.rememberBlocksDefaultUserAgent(url)
        showReopening()
        LiveDiagnosticsLog.event("provider refused the default User-Agent — retrying as ${HttpClient.FALLBACK_USER_AGENT}")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "default User-Agent refused — retrying once as ${HttpClient.FALLBACK_USER_AGENT}")
        reopenLater(p, url)
    }

    /**
     * The learned HLS route could not parse this channel: reopen it as plain TS for this tune only. The
     * lesson itself is not touched here — a dead channel or an HTML stub fails both ways and proves nothing
     * about the panel. It is dropped in [onRenderedFirstFrame] once the TS open actually shows a picture.
     */
    private fun retryWithoutHostHlsLesson() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.hlsFromHostLesson = false
        tune.hlsLessonIgnored = true
        showReopening()
        LiveDiagnosticsLog.event("learned HLS route could not parse this channel — retrying it as TS")
        reopenLater(p, url)
    }

    private fun retryRedirectedStreamAsHls() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.redirectedHlsRetryDone = true
        tune.forceHlsForCurrentLoad = true
        // Panel-wide lesson, not a per-channel one: every other channel here — and mpv, if we hand over —
        // now starts as HLS instead of repeating this failure.
        LiveStreamQuirks.rememberHlsRedirect(url)
        showReopening()
        LiveDiagnosticsLog.event("redirected .ts response is HLS — retrying with HlsMediaSource")
        reopenLater(p, url)
    }

    /**
     * The last rung: re-open this channel at the panel's own `direct_source` address.
     *
     * Unlike every other rung this changes the URL, so the container lessons learned about the old one
     * are cleared — the new address may well be a different shape, and carrying `forceHls` across would
     * route it on evidence that no longer applies. Exactly what [retryAlternateFormat] does, and for
     * the same reason.
     */
    private fun retryDirectSource() {
        val p = player ?: return
        val previous = currentUrl ?: return
        val target = tunedDirectSource?.trim()?.takeIf { it.isNotEmpty() } ?: return
        tune.directSourceRetryDone = true
        currentUrl = target
        tune.forceHlsForCurrentLoad = false
        tune.responseWasHls = false
        tune.forceDashForCurrentLoad = false
        tune.responseWasDash = false
        showReopening()
        LiveDiagnosticsLog.event("every rung spent — retrying at the panel's direct_source address")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "trying direct_source: ${HttpClient.redactUrl(target)}")
        reopenLater(p, target, messageUrl = previous)
    }

    /**
     * The DASH twin of [retryRedirectedStreamAsHls]: the response was an MPD but the load was opened
     * with the progressive extractor, which cannot parse XML. Re-open the SAME URL as DASH.
     *
     * This rung is what closes the gap the declaration cannot reach. An M3U entry can say
     * `manifest_type=mpd` and be routed correctly on the first attempt; a Stalker `cmd` and an Xtream
     * live URL carry no declaration at all and never can, so for those this is the only route to DASH
     * that exists.
     */
    private fun retryRedirectedStreamAsDash() {
        val p = player ?: return
        val url = currentUrl ?: return
        tune.redirectedDashRetryDone = true
        tune.forceDashForCurrentLoad = true
        // Panel-wide lesson, not a per-channel one — same reasoning as the HLS rung above.
        LiveStreamQuirks.rememberDashRedirect(url)
        showReopening()
        LiveDiagnosticsLog.event("response is a DASH manifest — retrying with DashMediaSource")
        reopenLater(p, url)
    }

    /** A retry is under way: spinner up, the failure it answers cleared. */
    private fun showReopening() {
        _state.value = State.LOADING; _buffering.value = true
        _error.value = null; _errorInfo.value = null
    }

    /**
     * Open [url] again on [p] after [delayMs] (otherwise on the next turn of the main loop), unless a newer
     * tune, even of the same address, or another address took over meanwhile: the one guard every retry
     * needs.
     */
    private fun reopenLater(p: ExoPlayer, url: String, messageUrl: String? = url, delayMs: Long = 0L) {
        val forTune = tune
        mainHandler.postDelayed({
            if (tune !== forTune || currentUrl != url) return@postDelayed
            reopen(p, url, messageUrl)
        }, delayMs)
    }

    /**
     * Prepare [url] on [p] again. When that throws, it is the engine's error: the provider's own words
     * for [messageUrl] when it gave some, otherwise the plain "couldn't play this channel".
     */
    private fun reopen(p: ExoPlayer, url: String, messageUrl: String?) {
        runCatching {
            reprepare(p, url)
        }.onFailure {
            _state.value = State.ERROR
            _buffering.value = false
            val raw = it.message.orEmpty()
            _error.value = messageUrl?.let { u -> PlayerErrors.visibleFailure(raw, u, PlaybackFailure.Channel) }
                ?: PlaybackFailure.Channel
            _errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(raw), liveStreamInfo.exoSpec(), it.message)
        }
    }

    /**
     * Recovery from a decoder that died **before the first frame**.
     *
     * Observed on Realtek TVs with 4K HEVC raw-TS: the codec is created, `format_supported=YES`, and
     * ~1.5s later `MediaCodec.dequeueOutputBuffer` throws IllegalStateException — `Decoder failed:
     * OMX.realtek.video.decoder`. The MediaCodec is then permanently wedged, but a NEW one plays the
     * very same stream: that is exactly what the HUD's compatibility-mode toggle used to achieve by
     * hand (mpv, then back to ExoPlayer on a freshly built player). ExoPlayer's own retry can't fix it
     * because `prepare()` reuses the wedged codec, so the player instance itself has to go.
     *
     * Up to three times per load, each after a longer wait ([LiveStartRungs.decoderRebuildDelayMs]): when
     * they are spent the normal ERROR path runs and the tune controller hands the channel to mpv as before.
     * A genuinely undecodable channel pays those attempts before the fallback; the "Give up after" alarm
     * still ends the tune on time.
     */
    private fun rebuildDecoderAndRetry(why: String) {
        if (currentUrl == null) return
        val delayMs = LiveStartRungs.decoderRebuildDelayMs(tune.decoderRebuilds) ?: return
        tune.decoderRebuilds++
        LiveDiagnosticsLog.event("decoder failed before first frame ($why) — rebuild ${tune.decoderRebuilds} in ${delayMs}ms")
        android.util.Log.w(LiveDiagnosticsLog.TAG, "decoder failure before first frame — rebuild ${tune.decoderRebuilds} in ${delayMs}ms")
        rebuildDecoderAndSurface(delayMs)
    }

    /** Decoder rebuilds this load has started; a new one is the tune still trying (see [LiveExoWatchdog]). */
    val decoderRebuildsSpent: Int get() = tune.decoderRebuilds

    /** Release the player and its codec, recreate the surface, and reopen the current channel on both. */
    private fun rebuildDecoderAndSurface(delayMs: Long = DECODER_REBUILD_DELAY_MS) {
        val url = currentUrl ?: return
        val forTune = tune
        _state.value = State.LOADING; _buffering.value = true
        _error.value = null; _errorInfo.value = null
        // Drop the whole player: removeListener first so this release doesn't come back as STATE_IDLE.
        letPlayerGo()
        sawUhd = false
        // A fresh codec alone does NOT rescue this — the dead native window has to go too, or the retry
        // reproduces the identical failure. See [recreateSurface].
        recreateSurface()
        // The old surface is forgotten and the prepare held for the new one, as in [releaseDecoderForUhd]:
        // a codec started on the old window and then moved can stop showing frames.
        surface = null
        awaitingFreshSurface = true
        // Let the OMX component actually tear down before the replacement asks for it — the same
        // reason the mpv→ExoPlayer swap in LiveViewModel waits before re-tuning.
        mainHandler.postDelayed({
            // Zapped away or stopped while we waited, or the tune was given up ("Give up after"): a
            // rebuild landing after that would bring a channel the HUD has already failed back to life.
            if (tune !== forTune || currentUrl != url || tune.gaveUp) return@postDelayed
            runCatching {
                val p = build().also { player = it }
                surface?.let { p.setVideoSurface(it) }
                settingsAndAudio.applyMute(force = true)
                // A rebuilt player is a blank player: it knows nothing of the user's audio/subtitle
                // language preferences, and nothing of Audio Mode being on. Without these two the retry
                // came back in the wrong language, and with the video track re-enabled behind an
                // Audio Mode session that had deliberately released the surface — exactly what a fresh
                // tune re-applies at the same point in play().
                settingsAndAudio.applyLanguagePrefs()
                trackControls.setVideoTrackDisabled(_audioOnly.value)
                prepareOnFreshSurface(p, url)
            }.onFailure {
                LiveDiagnosticsLog.event("decoder rebuild failed: ${it.message}")
                _state.value = State.ERROR
                _error.value = PlaybackFailure.Channel
                _errorInfo.value = ErrorInfo(PlayerErrors.reasonFor(it.message ?: ""), liveStreamInfo.exoSpec(), it.message ?: "")
            }
        }, delayMs)
    }

    // --- Audio Mode: keep audio playing, release the video surface ---
    override fun enterAudioOnly() = trackControls.enterAudioOnly()
    override fun exitAudioOnly() = trackControls.exitAudioOnly()

    // --- PlaybackEngine controls (full-screen HUD) ---
    override fun togglePlayPause() {
        val p = player ?: return
        if (p.isPlaying) {
            p.pause()
            tune.pausedAtMs = android.os.SystemClock.elapsedRealtime()
            return
        }
        val now = android.os.SystemClock.elapsedRealtime()
        if (LiveResume.backToLiveEdge(
                live = true, fromSavedCopy = TimeshiftServer.isLocal(currentUrl), pausedAtMs = tune.pausedAtMs, nowMs = now,
            )
        ) {
            LiveDiagnosticsLog.event("play after ${(now - tune.pausedAtMs) / 1000}s paused — back to the live edge")
            retry()
            return
        }
        tune.pausedAtMs = 0L
        p.play()
    }

    override fun setZoomMode(mode: ZoomMode) = trackControls.setZoomMode(mode)
    override fun adjustVolume(delta: Int) = settingsAndAudio.adjustVolume(delta)
    override fun audioDelayAvailable() = settingsAndAudio.audioDelayAvailable()
    override fun adjustAudioDelay(deltaMs: Int) = settingsAndAudio.adjustAudioDelay(deltaMs)
    override fun toggleRememberAudioDelay() = settingsAndAudio.toggleRememberAudioDelay()
    override fun setZoomModeByUser(mode: ZoomMode) = trackControls.setZoomModeByUser(mode)
    override fun adjustVolumeByUser(delta: Int) = settingsAndAudio.adjustVolumeByUser(delta)
    override fun toggleMute() = settingsAndAudio.toggleMute()
    override fun retry() {
        val url = currentUrl ?: return
        // Replay the identity this channel was tuned with — HUD Retry used to re-open with the URL only,
        // so a channel needing a Referer/UA played on first open and 403'd the moment you pressed Retry.
        // Captured now: play() below resets the tuned fields, and the Stalker path resolves first.
        val request = tunedRequest(url)
        val provider = reconnectUrlProvider
        if (provider == null) { play(request); return }
        // Expiring-URL source (Stalker): re-resolve before retrying, then reload on the main thread.
        scope.launch {
            val fresh = withContext(Dispatchers.IO) {
                runCatching { provider.freshUrl() }
                    .onFailure { LiveDiagnosticsLog.event("retry fresh-url failed: ${it.message}") }
                    .getOrNull()
            }
            play(request.copy(url = fresh ?: url))
        }
    }

    override fun selectAudio(id: Int) = trackControls.selectAudio(id)
    override fun selectSubtitle(id: Int) = trackControls.selectSubtitle(id)
    override fun disableSubtitles() = trackControls.disableSubtitles()
    override fun audioTracks(): List<TrackOption> = trackControls.audioTracks()
    override fun textTracks(): List<TrackOption> = trackControls.textTracks()

    private fun build(): ExoPlayer {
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
                addListener(listener); addAnalyticsListener(analytics); addAnalyticsListener(audioWatchdog)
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
                            .setPayload(frameListener)
                            .send()
                    }.onFailure {
                        android.util.Log.w(LiveDiagnosticsLog.TAG, "frame hook send FAILED (${it.message}) — picture-freeze detection falls back to the no-progress backstop")
                    }
                }
            }
    }

    companion object {
        /** Channels already hinted this app session (main thread); the hint is shown once per channel. */
        private val smoothnessHinted = HashSet<String>()
    }
}
