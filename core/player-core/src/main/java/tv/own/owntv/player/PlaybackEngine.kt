package tv.own.owntv.player

import android.graphics.Bitmap
import android.view.Surface
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.stalker.ReconnectUrlProvider

/**
 * Unified engine-agnostic playback contract shared across local players ([OwnTVPlayer],
 * [LivePreviewEngine]) and remote receivers (`CastPlaybackEngine`). VOD-only, queue, local-file,
 * loading, and surface members provide sensible empty/no-op defaults so specialized or remote
 * engines only override what applies to them.
 */
interface PlaybackEngine {
    // --- Core playback & error state ---
    val playbackState: StateFlow<PlaybackState> get() = IDLE_STATE
    val isPlaying: StateFlow<Boolean>
    val buffering: StateFlow<Boolean>
    val playbackStarted: StateFlow<Boolean> get() = FALSE_FLOW
    val error: StateFlow<PlaybackFailure?>
    /** The structured underlying failure (plain reason • media spec • raw engine text), shown under the
     *  friendly message so users can report the real cause without adb/logcat. Null when none. */
    val errorInfo: StateFlow<ErrorInfo?> get() = NULL_ERROR
    /** Set while the engine is sitting out a wait the provider asked for (HTTP 429 + `Retry-After`) and
     *  will re-ask for the identical stream by itself. The HUD shows it as a spinner with a live countdown
     *  instead of an error screen. Null when nothing is pending. */
    val providerBackOff: StateFlow<ProviderBackOff?> get() = NO_BACKOFF
    /**
     * When the current stall began (`SystemClock.elapsedRealtime()`), for a stream that had been playing
     * and is now trying to get back — null while playing, before the first frame, and once the engine
     * has given up (then [error] says so). Once a stall has lasted a while the HUD says the stream is
     * reconnecting, so a long reconnect reads as "working on it" rather than a frozen app. Engines that
     * don't track it leave it null.
     */
    val stalledSinceMs: StateFlow<Long?> get() = NULL_LONG
    val hasActiveStream: Boolean get() = false
    val releasing: Boolean get() = false
    val currentMediaUrl: String? get() = null
    val currentMediaContentKey: String? get() = null
    val currentMeta: StateFlow<MediaMeta>
    val isLiveContent: Boolean
    val isArchiveItem: Boolean get() = false

    /**
     * Whether the sound comes out of THIS device.
     *
     * True for every decoder that runs here, which is why it defaults to true. False only for an
     * engine that has handed the stream to something else — a Chromecast — where the phone's audio
     * focus and its headphone-unplug rule would be acting on sound it is not making. Pulling the
     * headphones out should not pause a film playing in another room.
     */
    val playsLocally: Boolean get() = true

    // --- Video geometry, surface & subtitle overlay ---
    val videoRes: StateFlow<String?>
    val videoAspect: StateFlow<Float?> get() = NULL_FLOAT
    val videoSize: StateFlow<Pair<Int, Int>?> get() = NULL_SIZE
    val videoFps: StateFlow<Float?> get() = NULL_FLOAT
    /** Up-to-4 mini stream chips (aspect · resolution · fps · audio) for the player top bar. */
    val streamChips: StateFlow<List<String>> get() = NO_CHIPS
    /** Short label of the backend currently decoding ("MPV" / "EXO" / "CAST"), shown as the first top-bar chip.
     *  Null = don't show one. */
    val backendLabel: StateFlow<String?> get() = NULL_STRING
    val surfaceResetToken: StateFlow<Int> get() = ZERO_INT
    val hasAttachedSurface: Boolean get() = false
    val subtitleOutput: StateFlow<SubtitleOutput> get() = NO_SUBTITLE
    val transitionFrame: StateFlow<Bitmap?> get() = NULL_BITMAP

    /**
     * True once this live channel has dropped enough frames that the other backend is worth a try;
     * the player shows a one-time hint. Once per channel per app session, false again on every tune.
     */
    val smoothnessHint: StateFlow<Boolean> get() = FALSE_FLOW

    /** True while the engine decodes audio only (video output stopped to save power) — Audio Mode. */
    val audioOnly: StateFlow<Boolean> get() = FALSE_FLOW

    /**
     * True when the ITEM itself carries no video track at all — a radio channel in a TV playlist, a
     * music-only file filed under Movies.
     *
     * Distinct from [audioOnly], which is the app switching video off because the user asked. This one is
     * a property of the stream, and the UI needs it: sound over a black screen is indistinguishable from
     * a broken player, so the player says so on screen instead of leaving the user to guess.
     */
    val audioOnlyMedia: StateFlow<Boolean> get() = FALSE_FLOW

    // --- Audio, zoom, tracks & quality ---
    val volume: StateFlow<Int>
    val zoomMode: StateFlow<ZoomMode>
    val audioCount: StateFlow<Int>
    val subCount: StateFlow<Int>
    /** The picture heights this item offers, highest first; empty when there is nothing to choose
     *  between (the player's Quality button shows only then). */
    val videoQualities: StateFlow<List<Int>> get() = NO_QUALITIES
    /** The Quality-menu pick for this item, or null for Auto (Settings → Maximum video quality). */
    val videoQualityPick: StateFlow<Int?> get() = NULL_INT
    /** In-player A/V-sync nudge (ms); positive = sound later. 0 on an engine that cannot shift it. */
    val audioDelayMs: StateFlow<Int> get() = ZERO_INT
    /** The hardware audio clock is currently in charge of sync. */
    val audioDelayTunneled: StateFlow<Boolean> get() = FALSE_FLOW
    /** Whether the current item has its own remembered A/V-sync offset. */
    val audioDelayRemembered: StateFlow<Boolean> get() = FALSE_FLOW
    /** Subtitle-timing offset (ms) for the ACTIVE subtitle — VOD only. */
    val subDelayMs: StateFlow<Int> get() = ZERO_INT

    // --- VOD timeline, queue & local files ---
    val position: StateFlow<Long> get() = ZERO_LONG
    val duration: StateFlow<Long> get() = ZERO_LONG
    /** How far ahead of [position] the engine has data, for the scrub bar's buffer ghost. 0 = unknown,
     *  which simply draws no ghost — an engine that cannot report it costs nothing. */
    val bufferedMs: StateFlow<Long> get() = ZERO_LONG
    val speed: StateFlow<Double> get() = ONE_DOUBLE
    /** Settings → Seek step: how far one press of rewind/forward moves. VOD only; a live engine never
     *  seeks (stepping through a live archive is Live TV's own rewind, with its own setting). */
    val seekStepMs: StateFlow<Long> get() = DEFAULT_SEEK_STEP
    val nav: StateFlow<NavState> get() = NO_NAV
    /** Title of the next queued item (in-season next episode), for the HUD next-episode countdown card.
     *  Null when there is no next item — a live engine leaves it null. */
    val nextUpTitle: StateFlow<String?> get() = NULL_STRING
    /** The item [nextUpTitle] names: its show, season, number and pictures, for the TV's next-episode card. */
    val nextUp: StateFlow<MediaMeta?> get() = NULL_META
    /** True while the sleep timer waits for this item's end — the HUD then shows no next-episode card. */
    val stopsAtItemEnd: StateFlow<Boolean> get() = FALSE_FLOW
    val autoNextCancelled: Boolean get() = false
    val activeLocalFile: StateFlow<String?> get() = NULL_STRING
    val audioQueue: StateFlow<AudioQueue> get() = EMPTY_AUDIO_QUEUE
    val audioShuffle: StateFlow<Boolean> get() = FALSE_FLOW
    val audioRepeat: StateFlow<AudioRepeat> get() = REPEAT_OFF

    // --- Alternate-backend capability (for VOD / single-engine toggle, engine-neutral) ---
    val alternateBackendActive: StateFlow<Boolean> get() = FALSE_FLOW
    fun canTogglePlaybackBackend(): Boolean = false
    fun togglePlaybackBackend() {}

    // --- Events & telemetry hooks ---
    val queueEnded: SharedFlow<Unit> get() = EMPTY_UNIT_FLOW
    val queueItemChanged: SharedFlow<Int> get() = EMPTY_INT_FLOW
    val archiveEnded: SharedFlow<Unit> get() = EMPTY_UNIT_FLOW
    val archiveStalled: SharedFlow<Unit> get() = EMPTY_UNIT_FLOW
    val livePicture: StateFlow<LivePicture?> get() = NULL_LIVE_PICTURE
    val livePlaying: Flow<Boolean> get() = FALSE_FLOW
    var reconnectUrlProvider: ReconnectUrlProvider?
        get() = null
        set(_) {}
    var subtitleHooks: SubtitleHooks?
        get() = null
        set(_) {}

    // --- Loading & lifecycle ---
    fun play(request: PlaybackRequest) {}
    fun playQueue(
        items: List<PlaylistItem>,
        startIndex: Int,
        startPositionMs: Long = 0L,
        userAgent: String? = null,
        backendOverride: EnginePreference? = null,
        startPaused: Boolean = false,
    ) {}
    fun stop() {}
    suspend fun stopAndAwaitRelease() { stop() }
    fun abandon(reason: String) {}
    fun release() {}
    fun onAppBackgrounded() {}
    fun onAppForegrounded() {}
    fun discardBackgroundRestore() {}
    fun onMemoryPressure(critical: Boolean) {}

    // --- Surface & display ---
    fun attachSurface(surface: Surface) {}
    fun setSurfaceSize(width: Int, height: Int) {}
    fun detachSurface(surface: Surface) {}
    fun detachSurface() {}
    fun setAutoFrameRateEnabled(enabled: Boolean) {}
    fun setMaxVideoHeight(maxHeightPx: Int?) {}

    // --- Transport & audio/video controls ---
    fun togglePlayPause()
    fun seekBy(deltaMs: Long) {}
    fun seekTo(positionMs: Long) {}
    /** Begin live keyframe frame-preview scrubbing on the active surface (seekable VOD/local/catch-up only). */
    fun beginSeekPreview() {}
    /** Preview the keyframe near [positionMs] on the active surface; rapid calls are coalesced and throttled. */
    fun previewSeekTo(positionMs: Long) {}
    /** End live scrub preview, committing [commitPositionMs] (or snapping back to pre-scrub position if null). */
    fun endSeekPreview(commitPositionMs: Long?) {}
    fun setSpeed(speed: Double) {}
    fun previous() {}
    fun next() {}
    /** HUD "Cancel" on the next-episode countdown — suppress the automatic advance for the current item. */
    fun cancelAutoNext() {}
    fun retry()
    /** Stop the video decoder/output but keep audio playing at position (Audio Mode enter). No-op if
     *  already audio-only. Audio is uninterrupted. */
    fun enterAudioOnly() {}
    /** Resume video output (Audio Mode exit → back to fullscreen/mini). No-op if not audio-only. */
    fun exitAudioOnly() {}
    fun setMuted(muted: Boolean) {}
    fun setZoomMode(mode: ZoomMode)
    /** Deliberate user choice — remembers zoom/volume for the current item (`playback_prefs`). */
    fun setZoomModeByUser(mode: ZoomMode) = setZoomMode(mode)
    fun adjustVolume(delta: Int)
    fun adjustVolumeByUser(delta: Int) = adjustVolume(delta)
    fun toggleMute()
    fun setTitleLogo(key: String?, url: String?) {}

    // --- Tracks, subtitles, sync & quality ---
    fun audioTracks(): List<TrackOption>
    fun textTracks(): List<TrackOption>
    fun selectAudio(id: Int)
    fun selectSubtitle(id: Int)
    fun disableSubtitles()
    /** Attach + select an external subtitle file (OpenSubtitles/local). VOD only; a live engine ignores it. */
    fun addExternalSubtitle(
        path: String,
        title: String,
        lang: String? = null,
        source: ExternalSubtitleSource = ExternalSubtitleSource.OPENSUBTITLES,
    ) {}
    fun restoreExternalSubtitles(subs: List<ExternalSub>) {}
    fun applySubtitleDelay(offsetMs: Int) {}
    fun adjustSubtitleDelay(deltaMs: Int) {}
    fun resetSubtitleDelay() {}
    /** True when timing adjustment applies to the active subtitle on this engine. */
    fun subtitleTimingAvailable(): Boolean = false
    /** True when this engine can shift audio against video; the HUD hides the nudge elsewhere (e.g. cast). */
    fun audioDelayAvailable(): Boolean = false
    fun adjustAudioDelay(deltaMs: Int) {}
    /** Remember the current A/V-sync offset for this item, or forget it again. */
    fun toggleRememberAudioDelay() {}
    fun selectVideoQuality(height: Int?) {}

    // --- Diagnostics ---
    /** Live technical readout (label → value) for the stream-info overlay — codec, resolution, fps, HDR,
     *  bitrate, decoder, audio, buffer, source. A snapshot; the overlay re-reads it periodically. */
    suspend fun streamInfo(): List<StreamInfoRow> = emptyList()
    /** Re-check [streamChips] now. */
    fun refreshStreamChips() {}
    /** Bitrate is only ever displayed in the debug overlay — enable tracking only while it's open. */
    fun setBitrateTrackingEnabled(enabled: Boolean) {}

    // --- Audio queue & local file management ---
    fun toggleAudioShuffle() {}
    fun cycleAudioRepeat() {}
    fun playAudioQueueItem(index: Int) {}
    suspend fun deleteLocalFile(file: LocalFile, action: suspend () -> Boolean): Boolean = false

    companion object {
        private val IDLE_STATE: StateFlow<PlaybackState> = MutableStateFlow(PlaybackState.IDLE)
        private val ZERO_INT: StateFlow<Int> = MutableStateFlow(0)
        private val ZERO_LONG: StateFlow<Long> = MutableStateFlow(0L)
        private val ONE_DOUBLE: StateFlow<Double> = MutableStateFlow(1.0)
        private val NO_NAV: StateFlow<NavState> = MutableStateFlow(NavState(hasPrev = false, hasNext = false))
        private val NULL_ERROR: StateFlow<ErrorInfo?> = MutableStateFlow(null)
        private val NO_BACKOFF: StateFlow<ProviderBackOff?> = MutableStateFlow(null)
        private val NO_CHIPS: StateFlow<List<String>> = MutableStateFlow(emptyList())
        private val NULL_STRING: StateFlow<String?> = MutableStateFlow(null)
        private val NULL_FLOAT: StateFlow<Float?> = MutableStateFlow(null)
        private val NULL_SIZE: StateFlow<Pair<Int, Int>?> = MutableStateFlow(null)
        private val NULL_BITMAP: StateFlow<Bitmap?> = MutableStateFlow(null)
        private val NULL_META: StateFlow<MediaMeta?> = MutableStateFlow(null)
        private val NULL_LIVE_PICTURE: StateFlow<LivePicture?> = MutableStateFlow(null)
        private val NO_SUBTITLE: StateFlow<SubtitleOutput> = MutableStateFlow(SubtitleOutput.None)
        private val FALSE_FLOW: StateFlow<Boolean> = MutableStateFlow(false)
        private val NO_QUALITIES: StateFlow<List<Int>> = MutableStateFlow(emptyList())
        private val NULL_INT: StateFlow<Int?> = MutableStateFlow(null)
        private val NULL_LONG: StateFlow<Long?> = MutableStateFlow(null)
        private val EMPTY_AUDIO_QUEUE: StateFlow<AudioQueue> = MutableStateFlow(AudioQueue())
        private val REPEAT_OFF: StateFlow<AudioRepeat> = MutableStateFlow(AudioRepeat.OFF)
        private val EMPTY_UNIT_FLOW: SharedFlow<Unit> = MutableSharedFlow<Unit>().asSharedFlow()
        private val EMPTY_INT_FLOW: SharedFlow<Int> = MutableSharedFlow<Int>().asSharedFlow()
        private val DEFAULT_SEEK_STEP: StateFlow<Long> =
            MutableStateFlow(tv.own.owntv.core.settings.SeekSteps.DEFAULT_SEEK_STEP_SEC * 1000L)
    }
}
