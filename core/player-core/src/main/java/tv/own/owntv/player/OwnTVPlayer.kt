package tv.own.owntv.player

import android.content.Context
import android.view.Surface
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import tv.own.owntv.core.files.LocalFile
import tv.own.owntv.core.files.LocalFileProgressStore
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.LiveBuffer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.player.MpvTimings.MPV_RELEASE_TIMEOUT_MS

/**
 * App-wide single libmpv player. mpv (FFmpeg) decodes virtually any codec/container and exposes every
 * audio/subtitle track — the right engine for IPTV (ExoPlayer only surfaced device-decodable tracks).
 * Also gives caching, playback speed, etc. State is published as StateFlows for the Compose HUD.
 *
 * Some playback is handed to [ExoSubtitleEngine] (ExoPlayer): a VOD with an **image** subtitle
 * (PGS/VOBSUB/DVB), which mpv's direct path can't render; a VOD whose user chose ExoPlayer as its engine;
 * and a VOD mpv terminally failed, as a fallback. The handoff is transparent: ExoPlayer's state is
 * mirrored into these same flows.
 *
 * ## Threading (load-bearing — read before touching a libmpv call)
 *
 * libmpv calls are synchronous and can block for seconds while the core sits in a stalling network read,
 * so the rules are not stylistic:
 *
 * 1. **Commands and property reads/writes go through [MpvCoreSession.mpvAsync] / `mpvExecutor`**, never the UI thread.
 *    Issuing them from main caused ANRs ("Input dispatching timed out"). A single worker thread also
 *    preserves the order the calls were made in, which the stop/loadfile classification depends on.
 * 2. **Surface attach/detach must be on the MAIN thread** — [attachSurface], [detachSurface] and
 *    [setSurfaceSize] are driven by `SurfaceHolder.Callback` (see [MpvVideoSurface]), and the surface is
 *    only valid for the duration of those callbacks. These few calls therefore touch `mpv` directly
 *    rather than going through the executor, and `assertMainThread` enforces it in debug builds.
 * 3. **Event callbacks arrive on mpv's own event thread** and are posted to the
 *    main thread in arrival order; the event thread keeps only the synchronous reads of the file just
 *    opened and the stop-credit bookkeeping. Anything that issues a libmpv call still hops via `mpvAsync`.
 *
 * A future change that breaks rule 1 or 2 fails loudly in a debug build instead of racing intermittently
 * on one TV model.
 */
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class OwnTVPlayer(
    private val context: Context,

    settings: SettingsRepository,
    connectivity: tv.own.owntv.core.network.ConnectivityObserver,
    streamingHttp: tv.own.owntv.core.network.StreamingHttpClient,
    diagnostics: PlayerDiagnostics,
    proxyHolder: tv.own.owntv.core.network.ProxyConfigHolder,
    vodEngineStore: tv.own.owntv.core.player.VodEngineStore,
    localeStore: LocaleStore,
    playbackPrefs: tv.own.owntv.core.player.PlaybackPrefsStore,
    originalLanguage: tv.own.owntv.core.metadata.OriginalLanguageLookup,
    // Both apps pass it (EngineBindings). It is optional only because the engine tests run on
    // Robolectric with no database, which the progress store needs.
    localProgress: LocalFileProgressStore? = null,
) : PlaybackEngine, SleepTimer.ItemEnd {
    /**
     * The same context, for the rest of this module. [SubtitleController] needs one to resolve a
     * finished download's stored location before it can fingerprint it, and this player is the only
     * thing it already holds.
     */
    internal val appContext: Context get() = context

    companion object {
        const val TAG = "OwnTVPlayer"
    }

    private val wiring = OwnTVPlayerWiring(
        context = context,
        settings = settings,
        connectivity = connectivity,
        streamingHttp = streamingHttp,
        diagnostics = diagnostics,
        proxyHolder = proxyHolder,
        vodEngineStore = vodEngineStore,
        localeStore = localeStore,
        playbackPrefs = playbackPrefs,
        originalLanguage = originalLanguage,
        localProgress = localProgress,
    )

    private val state: PlayerSessionState get() = wiring.state
    internal val coreSession: MpvCoreSession get() = wiring.coreSession

    /**
     * Reconnect URL provider — set ONLY for an expiring-URL source (Stalker). The live
     * stall-reconnect watchdogs and HUD Retry await it before reloading, so a stream that dies
     * mid-session gets a fresh create_link instead of looping on the dead resolved URL. Null
     * (default) → M3U/Xtream behavior unchanged (replay the stored URL).
     *
     * **Lifetime is the load, not the player**. Live tunes install/clear it through
     * `LiveViewModel`; every [play] resets it to what that item needs, so a movie can never inherit
     * the previous channel's provider and retry into a live stream. Stalker VOD passes its own
     * provider — a `create_link` URL expires in a couple of hours, which is well inside a film.
     */
    override var reconnectUrlProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider?
        get() = state.reconnectUrlProvider
        set(value) { state.reconnectUrlProvider = value }

    override var subtitleHooks: SubtitleHooks? = null
        set(value) {
            field = value
            wiring.trackManager.onVodFileLoaded = value?.let { h -> { h.onVodFileLoaded() } }
            wiring.trackManager.onActiveSubtitleChanged = value?.let { h -> { id -> h.onActiveSubtitleChanged(id) } }
            wiring.trackManager.onSubtitleDelayUserChange = value?.let { h -> { ms -> h.onSubtitleDelayUserChange(ms) } }
        }

    override val audioQueue: StateFlow<AudioQueue> get() = wiring.queue.audioQueue
    override val audioShuffle: StateFlow<Boolean> get() = wiring.queue.audioShuffle
    override val audioRepeat: StateFlow<AudioRepeat> get() = wiring.queue.audioRepeat

    override fun toggleAudioShuffle() = wiring.queue.toggleAudioShuffle()

    override fun cycleAudioRepeat() = wiring.queue.cycleAudioRepeat()

    override suspend fun deleteLocalFile(file: LocalFile, action: suspend () -> Boolean): Boolean =
        wiring.queue.deleteLocalFile(file, action)

    override fun playAudioQueueItem(index: Int) = wiring.queue.playAudioQueueItem(index)

    /** Effective audio delay in ms (Settings default + the in-player A/V-sync nudge). */
    override val audioDelayMs: StateFlow<Int> = state.audioDelayMs.asStateFlow()
    override fun audioDelayAvailable(): Boolean = true
    /** Whether the current item has its own remembered A/V-sync offset (playback_prefs, DB v35). */
    override val audioDelayRemembered: StateFlow<Boolean> = state.audioDelayRemembered.asStateFlow()
    /** Subtitle-timing offset (ms) for the active subtitle. Positive = shown later. */
    override val subDelayMs: StateFlow<Int> get() = wiring.trackManager.subDelayMs
    /** Set by the subtitle layer: fired when the ACTIVE subtitle changes so its remembered
     *  timing can be applied. Identity: "path:&lt;file&gt;" external, "emb:&lt;ordinal&gt;:&lt;lang&gt;" embedded, null off. */
    var onActiveSubtitleChanged: ((identity: String?) -> Unit)?
        get() = wiring.trackManager.onActiveSubtitleChanged
        set(value) { wiring.trackManager.onActiveSubtitleChanged = value }
    /** Set by the subtitle layer: fired after each USER timing change with the value to persist. */
    var onSubtitleDelayUserChange: ((offsetMs: Int) -> Unit)?
        get() = wiring.trackManager.onSubtitleDelayUserChange
        set(value) { wiring.trackManager.onSubtitleDelayUserChange = value }

    override val seekStepMs: StateFlow<Long> = state.seekStepMs.asStateFlow()
    override val activeLocalFile: StateFlow<String?> get() = wiring.localFiles.activeLocalFile
    override val nav: StateFlow<NavState> get() = wiring.queue.nav
    override val nextUpTitle: StateFlow<String?> get() = wiring.queue.nextUpTitle
    /** The item [nextUpTitle] names. */
    override val nextUp: StateFlow<MediaMeta?> get() = wiring.queue.nextUp

    /** HUD "Cancel" on the next-episode countdown: skip the automatic advance for the current item. */
    override fun cancelAutoNext() { state.item.autoNextCancelled = true }

    /** True once the viewer cancelled this item's automatic advance (the card's Cancel / Watch credits). */
    override val autoNextCancelled: Boolean get() = state.item.autoNextCancelled

    /** A catch-up or live-rewind archive programme is loaded — never a film or an episode. */
    override val isArchiveItem: Boolean get() = state.item.archiveThisItem

    override val queueEnded: SharedFlow<Unit> = state.queueEnded
    override val queueItemChanged: SharedFlow<Int> = state.queueItemChanged
    override val archiveEnded: SharedFlow<Unit> = state.archiveEnded
    override val archiveStalled: SharedFlow<Unit> = state.archiveStalled

    // Sleep timer "End of film / episode": the next natural end stops here instead of continuing.
    override var stopAtItemEnd: Boolean
        get() = state.stopsAtItemEnd.value
        set(value) { state.stopsAtItemEnd.value = value }

    /** Watched by both HUDs: no "Next episode" countdown for an episode that will not be followed. */
    override val stopsAtItemEnd: StateFlow<Boolean> = state.stopsAtItemEnd.asStateFlow()
    override val stoppedAtItemEnd: SharedFlow<Unit> = state.stoppedAtItemEnd

    override fun itemEndKind(): SleepTimer.EndKind? = state.itemEndKind()

    override fun remainingInItemMs(): Long = state.remainingInItemMs()

    val currentTitle: String? get() = state.currentTitle
    val currentSubtitle: String? get() = state.currentSubtitle
    val currentYear: String? get() = state.currentYear
    val currentLogoUrl: String? get() = state.currentLogoUrl
    override val isLiveContent: Boolean get() = state.isLiveContent

    override val currentMeta: StateFlow<MediaMeta> = state.currentMeta.asStateFlow()

    override fun setTitleLogo(key: String?, url: String?) = state.setTitleLogo(key, url)

    override val playbackState: StateFlow<PlaybackState> = ownTvPlaybackState(
        state.error, state.active, state.buffering, state.playbackStarted, wiring.exoBridge.exoActiveState,
    )
    override val isPlaying: StateFlow<Boolean> = state.isPlaying.asStateFlow()
    override val position: StateFlow<Long> = state.position.asStateFlow()
    override val duration: StateFlow<Long> = state.duration.asStateFlow()
    override val bufferedMs: StateFlow<Long> = state.bufferedMs.asStateFlow()
    override val buffering: StateFlow<Boolean> = state.buffering.asStateFlow()
    override val error: StateFlow<PlaybackFailure?> = state.error.asStateFlow()
    override val errorInfo: StateFlow<ErrorInfo?> = state.errorInfo.asStateFlow()
    override val volume: StateFlow<Int> = state.volume.asStateFlow()
    override val audioOnly: StateFlow<Boolean> = state.audioOnly.asStateFlow()
    /** The loaded item has no video track of its own — see [PlaybackEngine.audioOnlyMedia]. Set once the
     *  file is open and audio is genuinely progressing, so a stream that is merely slow to show its first
     *  frame is never labelled audio-only. Cleared by every new load. */
    override val audioOnlyMedia: StateFlow<Boolean> = state.audioOnlyMedia.asStateFlow()
    override val videoRes: StateFlow<String?> = state.videoRes.asStateFlow()
    /** This load's playback has moved: the first `time-pos` past zero after its own FILE_LOADED. Position,
     *  not picture, so audio-only radio counts too. Cleared by every load — live tuning's "opened on mpv". */
    override val playbackStarted: StateFlow<Boolean> = state.playbackStarted.asStateFlow()
    /** The video's frame rate (e.g. 23.976) — used to ask the display to match it, killing the 3:2
     *  pulldown judder you get playing 24fps content on a fixed 60Hz panel. Null until known. */
    override val videoFps: StateFlow<Float?> = state.videoFps.asStateFlow()
    /** Video aspect ratio (w/h) — the surface view sizes itself with this in direct mode. */
    override val videoAspect: StateFlow<Float?> = state.videoAspect.asStateFlow()
    /** Native video pixel size (w, h) — the surface view uses it for the Original (1:1) zoom mode. */
    override val videoSize: StateFlow<Pair<Int, Int>?> = state.videoSize.asStateFlow()
    /** The live channel on mpv and the best picture it offers, for its quality badge; null for anything else. */
    override val livePicture: StateFlow<LivePicture?> = state.livePicture.asStateFlow()

    /** The picture really moves: not opening, loading, paused or failed. */
    override val livePlaying: Flow<Boolean> by lazy {
        combine(state.isPlaying, state.playbackStarted, state.buffering, state.error) { playing, started, buffering, error ->
            playing && started && !buffering && error == null
        }
    }

    /** Up-to-4 mini stream chips for the player top bar: aspect · resolution · fps · audio. */
    override val streamChips: StateFlow<List<String>> = state.streamChips.asStateFlow()
    /** First top-bar chip: which backend is decoding right now ("MPV", or "EXO" during an ExoPlayer
     *  handoff/fallback/preferred VOD playback). */
    override val backendLabel: StateFlow<String?> = state.engineChip.asStateFlow()
    /** Current subtitle line(s) for the Compose overlay (direct mode only; null = nothing showing). */
    val subText: StateFlow<String?> = state.subText.asStateFlow()
    override val audioCount: StateFlow<Int> = state.audioCount.asStateFlow()
    override val subCount: StateFlow<Int> = state.subCount.asStateFlow()
    override val zoomMode: StateFlow<ZoomMode> = state.zoomMode.asStateFlow()
    override val speed: StateFlow<Double> = state.speed.asStateFlow()

    override val currentMediaUrl: String? get() = state.currentUrl

    /**
     * Stable identity of the loaded item ([MediaMeta.contentKey]); null when nothing is loaded or the
     * item has no stable key (a row with no `remoteId` — see [tv.own.owntv.core.player.enginePinKey]).
     *
     * Resume-progress owners compare against THIS, not [currentMediaUrl]: a Stalker playback URL is
     * minted per play and never equals the stored cmd, so a URL comparison meant those items never
     * saved a position at all.
     */
    override val currentMediaContentKey: String? get() = state.currentMediaContentKey

    /** Bumped to force the video SurfaceView to be recreated. The Realtek decoder throws 0x80001000 when a
     *  new 4K-class MediaCodec is bound to the SAME Surface a previous 4K-class session used (its VPU
     *  buffer queue stays dirty even after release) — so a back-to-back >1080p load gets a FRESH Surface. */
    override val surfaceResetToken: StateFlow<Int> = state.surfaceResetToken.asStateFlow()
    /** A video surface is attached right now; the host stops nudging its layout once this is true. */
    override val hasAttachedSurface: Boolean get() = state.surfaceAttached
    override val subtitleOutput: StateFlow<SubtitleOutput> = ownTvSubtitleOutput(
        wiring.exoBridge.exoActiveState, wiring.exoBridge.exoSubtitleOn, wiring.exoBridge.exoCues, state.subText,
    )
    override val transitionFrame: StateFlow<android.graphics.Bitmap?> get() = wiring.exoHandoff.freezeFrame
    override val alternateBackendActive: StateFlow<Boolean> get() = wiring.exoBridge.exoActiveState
    override fun canTogglePlaybackBackend(): Boolean = !isLiveContent && currentMediaUrl != null
    override fun togglePlaybackBackend() = toggleVodEngine()

    /** Bitmap/text subtitle cues from the ExoPlayer handoff — drawn by the SubtitleView overlay. */
    val exoCues: StateFlow<List<androidx.media3.common.text.Cue>> get() = wiring.exoBridge.exoCues
    /** A snapshot of the last mpv frame, shown over the surface during the mpv→ExoPlayer swap so the
     *  ~second-long decoder switch doesn't flash black. Cleared on ExoPlayer's first rendered frame. */
    val freezeFrame: StateFlow<android.graphics.Bitmap?> get() = wiring.exoHandoff.freezeFrame
    /** True while ExoPlayer (not mpv) owns playback for an image-subtitle VOD. The UI mounts the SubtitleView overlay ONLY while this is true,
     *  so during normal mpv playback nothing is composited over the video SurfaceView — otherwise the
     *  SurfaceView loses its hardware-overlay / direct scan-out path and 4K stutters to a slideshow. */
    val exoActiveState: StateFlow<Boolean> get() = wiring.exoBridge.exoActiveState
    /**
     * Whether ExoPlayer has a subtitle track selected while it owns playback. The UI mounts the
     * subtitle view only while this AND [exoActiveState] are true: a film handed to ExoPlayer with
     * subtitles off used to keep an empty view over the SurfaceView for its whole length, which can
     * knock the surface off direct scan-out on Realtek 4K. Set from ExoPlayer's own track selection, so
     * every way a track gets turned on or off is covered.
     */
    val exoSubtitleOn: StateFlow<Boolean> get() = wiring.exoBridge.exoSubtitleOn

    /** HUD engine toggle for VOD: switch the CURRENT movie/episode between mpv and ExoPlayer at the same
     *  position, without touching the global "Movies & Series player" setting. Lets the user check which
     *  engine exposes the tracks/behavior they need (e.g. mpv-only subtitle or audio tracks after an
     *  ExoPlayer start, or the reverse). Not persisted — the next item follows the setting again. */
    fun toggleVodEngine() = wiring.engineSwitch.toggleVodEngine()

    override fun play(request: PlaybackRequest) = wiring.loadPipeline.play(request)

    override fun playQueue(
        items: List<PlaylistItem>,
        startIndex: Int,
        startPositionMs: Long,
        userAgent: String?,
        backendOverride: tv.own.owntv.core.player.EnginePreference?,
        startPaused: Boolean,
    ) = playEpisodes(items, startIndex, startPositionMs, userAgent, backendOverride, startPaused)

    /** Play a single item (movie / live channel) — clears any queue. [muted] is used by the live preview.
     *  [userAgent] is the per-source custom UA from source settings; null means use the default. */
    fun play(
        url: String,
        title: String? = null,
        subtitle: String? = null,
        year: String? = null,
        logoUrl: String? = null,
        isLive: Boolean = false,
        startPositionMs: Long = 0,
        muted: Boolean = false,
        /** Catch-up / live-rewind archive stream — see [ItemState.archiveThisItem]. */
        isArchive: Boolean = false,
        startPaused: Boolean = false,
        userAgent: String? = null,
        /** Per-channel HTTP headers serialized as `Key: Value` per line (M3U); null for none. */
        httpHeaders: String? = null,
        /** Widevine/ClearKey licence details; non-null pins the item to ExoPlayer. */
        drmConfig: String? = null,
        /** The container this item declares for itself (v43); null = infer from the URL. */
        manifestType: String? = null,
        /** Stable engine-pin identity; null keeps the legacy stream-URL key. */
        contentKey: String? = null,
        seasonNumber: Int? = null,
        episodeNumber: Int? = null,
        rewindStartMs: Long? = null,
        /** Per-playlist "Pre-buffer" override in seconds; null follows the global setting. */
        livePrerollSecsOverride: Int? = null,
        /** Per-playlist Live latency override; null follows the global setting. */
        liveBufferOverride: LiveBuffer.Override? = null,
        /** Expiring-URL provider for THIS item (Stalker VOD). See [reconnectUrlProvider]. */
        reconnectProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null,
        /** Per-playlist Movies & Series engine (v44); null follows the global setting. */
        vodEngineOverride: tv.own.owntv.core.player.EnginePreference? = null,
        /** v44 — see [MediaMeta.trackKey]; null keys the remembered tracks on [contentKey]. */
        trackKey: String? = null,
        /** A catch-up programme's length from the guide; see [MediaMeta.programmeLengthMs]. */
        programmeLengthMs: Long? = null,
    ) = wiring.loadPipeline.play(
        url, title, subtitle, year, logoUrl, isLive, startPositionMs, muted, isArchive, startPaused,
        userAgent, httpHeaders, drmConfig, manifestType, contentKey, seasonNumber, episodeNumber,
        rewindStartMs, livePrerollSecsOverride, liveBufferOverride, reconnectProvider, vodEngineOverride,
        trackKey, programmeLengthMs,
    )

    /** Play a queue (a season's episodes) starting at [startIndex] — enables prev/next.
     *  [userAgent] is the per-source custom UA from source settings; null means use the default. */
    fun playEpisodes(
        items: List<PlaylistItem>,
        startIndex: Int,
        startPositionMs: Long = 0,
        userAgent: String? = null,
        /** Per-playlist Movies & Series engine (v44) — a queue is one playlist; null follows the global setting. */
        vodEngineOverride: tv.own.owntv.core.player.EnginePreference? = null,
        /** Open paused at [startPositionMs] — a background restore of an episode that was paused. */
        startPaused: Boolean = false,
        preserveAudioOrder: Boolean = false,
    ) = wiring.loadPipeline.playEpisodes(
        items, startIndex, startPositionMs, userAgent, vodEngineOverride, startPaused, preserveAudioOrder,
    )

    override fun next() = wiring.queue.next()

    override fun previous() = wiring.queue.previous()

    /** Mute/unmute without reloading — lets preview → fullscreen reuse the same stream connection. */
    override fun setMuted(muted: Boolean) = wiring.transportControls.setMuted(muted)

    override fun togglePlayPause() = wiring.transportControls.togglePlayPause()

    override fun seekBy(deltaMs: Long) = wiring.transportControls.seekBy(deltaMs)

    override fun seekTo(positionMs: Long) = wiring.transportControls.seekTo(positionMs)

    override fun beginSeekPreview() = wiring.transportControls.beginSeekPreview()

    override fun previewSeekTo(positionMs: Long) = wiring.transportControls.previewSeekTo(positionMs)

    override fun endSeekPreview(commitPositionMs: Long?) = wiring.transportControls.endSeekPreview(commitPositionMs)

    override fun setSpeed(speed: Double) = wiring.transportControls.setSpeed(speed)

    override fun adjustAudioDelay(deltaMs: Int) = wiring.transportControls.adjustAudioDelay(deltaMs)

    override fun subtitleTimingAvailable(): Boolean = wiring.trackManager.subtitleTimingAvailable()

    override fun adjustSubtitleDelay(deltaMs: Int) = wiring.trackManager.adjustSubtitleDelay(deltaMs)

    override fun resetSubtitleDelay() = wiring.trackManager.resetSubtitleDelay()

    override fun applySubtitleDelay(offsetMs: Int) = wiring.trackManager.applySubtitleDelay(offsetMs)

    override fun setZoomModeByUser(mode: ZoomMode) = wiring.transportControls.setZoomModeByUser(mode)

    override fun adjustVolumeByUser(delta: Int) = wiring.transportControls.adjustVolumeByUser(delta)

    override fun toggleRememberAudioDelay() = wiring.transportControls.toggleRememberAudioDelay()

    fun setVolume(percent: Int) = wiring.transportControls.setVolume(percent)

    override fun adjustVolume(delta: Int) = wiring.transportControls.adjustVolume(delta)

    override fun toggleMute() = wiring.transportControls.toggleMute()

    override fun setZoomMode(mode: ZoomMode) = wiring.transportControls.setZoomMode(mode)

    override fun retry() = wiring.loadPipeline.retry()

    override fun stop() = wiring.transportControls.stop()

    override fun abandon(reason: String) = abandonLive(reason)

    /** Live TV's fallback ladder has given up on the channel mpv is holding — no rung left, or the whole
     *  tune ran out of time. Stop the stream and put the failure on screen: mpv can sit on a stream that
     *  never arrives without ever reporting an error, so the spinner would otherwise never clear. */
    fun abandonLive(reason: String) = wiring.recoveryCoordinator.abandonLive(reason)

    /** True while mpv owns a stream (loaded or loading) — i.e. while it may still hold a provider session. */
    override val hasActiveStream: Boolean get() = state.hasActiveStream

    /** [stop] was asked for a stream and mpv has not carried it out yet, so the connection may still be open. */
    override val releasing: Boolean get() = wiring.coreSession.releasing

    /**
     * [hasActiveStream] as a flow, for UI that has to appear and disappear with the stream rather than
     * ask about it — the mobile app's docked mini player, which is on screen exactly while something is
     * playing and cannot poll a getter.
     */
    val active: StateFlow<Boolean> = state.active.asStateFlow()

    override suspend fun stopAndAwaitRelease() {
        wiring.coreSession.stopAndAwaitRelease(MPV_RELEASE_TIMEOUT_MS)
    }

    suspend fun stopAndAwaitRelease(timeoutMs: Long): Boolean =
        wiring.coreSession.stopAndAwaitRelease(timeoutMs)

    override fun onAppBackgrounded() = wiring.transportControls.onAppBackgrounded()

    override fun onAppForegrounded() = wiring.transportControls.onAppForegrounded()

    override fun discardBackgroundRestore() = wiring.transportControls.discardBackgroundRestore()

    fun onTrimMemory() = wiring.coreSession.onTrimMemory()

    override fun onMemoryPressure(critical: Boolean) = onTrimMemory()

    override fun release() = wiring.transportControls.release()

    override fun attachSurface(surface: Surface) = wiring.transportControls.attachSurface(surface)

    override fun setSurfaceSize(width: Int, height: Int) = wiring.transportControls.setSurfaceSize(width, height)

    override fun detachSurface(surface: Surface) = wiring.transportControls.detachSurface(surface)

    override fun detachSurface() = wiring.transportControls.detachSurface()

    override fun enterAudioOnly() = wiring.transportControls.enterAudioOnly()

    override fun exitAudioOnly() = wiring.transportControls.exitAudioOnly()

    // --- Video quality ---
    override val videoQualities: StateFlow<List<Int>> get() = wiring.trackManager.videoQualities
    override val videoQualityPick: StateFlow<Int?> get() = wiring.trackManager.videoQualityPick

    override fun selectVideoQuality(height: Int?) = wiring.trackManager.selectVideoQuality(height)

    override fun audioTracks(): List<TrackOption> = wiring.trackManager.audioTracks()
    override fun textTracks(): List<TrackOption> = wiring.trackManager.textTracks()

    override fun setBitrateTrackingEnabled(enabled: Boolean) = wiring.transportControls.setBitrateTrackingEnabled(enabled)

    override fun refreshStreamChips() = wiring.mpvStreamInfo.updateStreamChips()

    /** Technical readout for the stream-info overlay, read live from whichever engine owns playback —
     *  mpv (libmpv get_property is thread-safe) or ExoPlayer (image-sub handoff / engine fallback /
     *  ExoPlayer-preferred; the overlay polls from composition, i.e. the main thread Exo requires). */
    override suspend fun streamInfo(): List<StreamInfoRow> = wiring.mpvStreamInfo.streamInfo()

    /** The user picked an audio track in the HUD — applied, and remembered by language (v44). */
    override fun selectAudio(id: Int) = wiring.trackManager.selectAudio(id)

    /** The user picked a subtitle in the HUD — applied, and remembered by language when it took (v44). */
    override fun selectSubtitle(id: Int) = wiring.trackManager.selectSubtitle(id)

    /** The user turned subtitles off in the HUD — applied, and remembered as "off" (v44). */
    override fun disableSubtitles() = wiring.trackManager.disableSubtitles()

    /** Set by the subtitle layer; fired after a VOD file finishes loading so previously downloaded
     *  subtitles can be re-listed. Runs on the main thread. */
    var onVodFileLoaded: (() -> Unit)?
        get() = wiring.trackManager.onVodFileLoaded
        set(value) { wiring.trackManager.onVodFileLoaded = value }

    /**
     * Re-attach previously downloaded subtitles WITHOUT changing the current selection (they show in
     * the Subtitles list; the user re-picks). No-op on ExoPlayer/live.
     */
    override fun restoreExternalSubtitles(subs: List<ExternalSub>) = wiring.trackManager.restoreExternalSubtitles(subs)

    override fun addExternalSubtitle(
        path: String,
        title: String,
        lang: String?,
        source: ExternalSubtitleSource,
    ) = wiring.trackManager.addExternalSubtitle(path, title, lang, source)

    init {
        wiring.startCollectors()
    }
}
