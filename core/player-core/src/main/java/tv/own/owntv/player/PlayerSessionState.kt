package tv.own.owntv.player

import android.view.Surface
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import tv.own.owntv.core.home.mono.LivePicture
import tv.own.owntv.core.network.HttpClient
import tv.own.owntv.core.settings.SeekSteps

/**
 * Shared mutable session state and backing flows for [OwnTVPlayer] and its internal collaborators.
 *
 * Threading annotations (`@Volatile` vs non-`@Volatile`) match the original fields in [OwnTVPlayer]
 * word for word.
 */
internal class PlayerSessionState {
    /** True while the direct (decoder-to-surface) output is in use — zoom is skipped, the app draws subs. */
    val directRender = MutableStateFlow(false)

    val audioDelayMs = MutableStateFlow(0)
    val audioDelayRemembered = MutableStateFlow(false)

    /** Settings → Seek step: how far the HUD's rewind/forward and the seek bar's ◀/▶ jump. */
    val seekStepMs = MutableStateFlow(SeekSteps.DEFAULT_SEEK_STEP_SEC * 1000L)

    // Emitted when the LAST item of an episode queue finishes naturally and auto-play is on, so the
    // series ViewModel can continue into the next season (it has the full series; the player only has
    // the current season's queue). Within-season advance is handled by the player itself.
    val queueEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Emitted with the new playlist index when the player ITSELF advances within an episode queue
    // (auto-next / HUD prev-next). The series ViewModel initiated neither, but owns per-episode state
    // keyed to the playing item — the subtitle search/restore context — so it
    // must be told. Index-based on purpose: Stalker queue items mint fresh URLs per load, so the
    // URL-matching used elsewhere can't identify the new episode.
    val queueItemChanged = MutableSharedFlow<Int>(extraBufferCapacity = 4)

    // Emitted when a catch-up ARCHIVE programme plays to its end with no queue behind it and auto-play
    // is on. What comes next lives in the guide, which the player knows nothing about, so LiveViewModel
    // decides. Deliberately NOT [queueEnded]: that one means "a season ran out" and SeriesViewModel acts
    // on it, so borrowing it here would make a finished catch-up programme start an episode.
    val archiveEnded = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Emitted once per load when a catch-up archive that was playing stops moving — not paused by the
    // user, no END_FILE, the provider simply stopped sending (a programme still on air, opened from its
    // start, did this on the TCL). Whether live is the answer depends on the guide, so the app decides
    // ([tv.own.owntv.core.live.CatchupContinue.liveAfterStall]).
    val archiveStalled = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Sleep timer "End of film / episode": the next natural end stops here instead of continuing.
    val stopsAtItemEnd = MutableStateFlow(false)
    val stoppedAtItemEnd = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    // Reactive copy of the current item's metadata so Compose recomposes the HUD's title / channel
    // card the instant a new stream loads — channel zapping changes the plain vars below, but a plain
    // var isn't observed, so the "now watching" card showed the previous channel's name.
    val currentMeta = MutableStateFlow(MediaMeta())

    val isPlaying = MutableStateFlow(false)
    val position = MutableStateFlow(0L)
    val duration = MutableStateFlow(0L)
    // How far ahead of the playhead the engine holds data, for the HUD's buffer ghost. mpv reports a
    // cache DURATION (seconds ahead of the playhead), Exo an absolute buffered position; both are
    // normalised to an absolute media time here so the bar has one thing to draw.
    val bufferedMs = MutableStateFlow(0L)
    val buffering = MutableStateFlow(false)
    val error = MutableStateFlow<PlaybackFailure?>(null)
    val errorInfo = MutableStateFlow<ErrorInfo?>(null)

    val volume = MutableStateFlow(100)
    // Audio Mode: video decoder/output stopped, audio kept alive (mpv `vid=no`, or ExoPlayer surface
    // released). Toggled by enterAudioOnly()/exitAudioOnly(); the shell drives it from PlayerMode.AUDIO.
    val audioOnly = MutableStateFlow(false)
    val audioOnlyMedia = MutableStateFlow(false)
    val videoRes = MutableStateFlow<String?>(null)
    val playbackStarted = MutableStateFlow(false)
    val videoFps = MutableStateFlow<Float?>(null)
    val videoAspect = MutableStateFlow<Float?>(null)
    val videoSize = MutableStateFlow<Pair<Int, Int>?>(null)
    val livePicture = MutableStateFlow<LivePicture?>(null)
    val streamChips = MutableStateFlow<List<String>>(emptyList())
    val engineChip = MutableStateFlow<String?>("MPV")
    val subText = MutableStateFlow<String?>(null)
    val audioCount = MutableStateFlow(0)
    val subCount = MutableStateFlow(0)
    val zoomMode = MutableStateFlow(ZoomMode.FIT)
    val speed = MutableStateFlow(1.0)
    val surfaceResetToken = MutableStateFlow(0)
    val active = MutableStateFlow(false)

    val toastEpoch = AtomicInteger(0)
    var cancelToast: (() -> Unit)? = null

    @Volatile private var currentUrlField: String? = null
    /** Every assignment also refreshes [active] — see [hasActiveStream], whose value this mirrors. */
    var currentUrl: String?
        get() = currentUrlField
        set(value) {
            currentUrlField = value
            refreshActive()
        }

    /** Stable engine-pin key of the loaded item (see [MediaMeta.contentKey]); null = key on the URL. */
    var currentContentKey: String? = null
    var currentSeasonNumber: Int? = null
    var currentEpisodeNumber: Int? = null
    var currentRewindStartMs: Long? = null

    @Volatile var reconnectUrlProvider: tv.own.owntv.core.stalker.ReconnectUrlProvider? = null
    @Volatile var backgroundRestore: BackgroundRestore? = null

    // mpv's android video output needs a surface at loadfile time, or it deselects video (audio-only).
    // So when no surface is attached yet we defer the load until attachSurface().
    var surfaceAttached = false
    @Volatile private var pendingUrlField: String? = null
    var pendingUrl: String?
        get() = pendingUrlField
        set(value) {
            pendingUrlField = value
            refreshActive()
        }

    // Last successfully-decoded video height (persists across loads). Used to decide recovery when a load
    // fails before any frame: a stream we know is >1080p must NOT fall back to software decode (the guard
    // would just kill it) — we retry the hardware decoder instead, which is what a manual Retry does.
    @Volatile var lastVideoHeightPx = 0

    // The raw custom User-Agent from the source settings, or null if the user left it blank.
    // null = use DEFAULT_USER_AGENT on first attempt, FALLBACK_USER_AGENT on suspicious failure.
    // non-null = always use the given UA, no automatic fallback.
    var currentUserAgent: String? = null
    // Per-channel HTTP headers for the item being played (M3U `#EXTVLCOPT`/`#EXTHTTP`/`#KODIPROP`).
    // A `User-Agent` in here overrides the per-source one — it is the more specific setting.
    var currentHeaders: Map<String, String> = emptyMap()
    /** This item's DRM licence details, decoded once per load. Non-null means ExoPlayer is the
     *  only engine that can play it: libmpv has no CDM, so it cannot fetch a key from a licence
     *  server, and the ladder must never offer mpv. */
    var currentDrm: tv.own.owntv.core.drm.DrmConfig? = null
    /** The container this item DECLARED (v43), decoded once per load; null = infer from the URL. */
    var currentManifestType: tv.own.owntv.core.player.ManifestType? = null
    // The request identity of the loaded item, kept exactly as the caller supplied it, so a background
    // restore replays the same request instead of re-opening with the URL alone — an item needing a
    // Referer or a custom UA came back from the screensaver with neither and 403'd.
    @Volatile var tunedUserAgent: String? = null
    @Volatile var tunedHttpHeaders: String? = null
    // Diagnostics for the "smooth on the first mpv channel, slightly juddery from the second onward"
    // report: how many loads this (reused) mpv core has served, and whether the last one recreated the
    // SurfaceView. Read back in the one-shot "display timing" log.
    @Volatile var mpvLoadCount = 0
    @Volatile var usedFreshSurface = false

    // Bumped on every load/stop so stale work can tell it's been superseded: the end-of-file error
    // check, and queued loadfile commands (fast preview scrolling queues a burst — only the newest
    // may run, or a slow provider makes the worker grind through dead loads). Volatile: written on
    // the main thread, read on the mpv-cmd worker.
    /** Cleared on every load, and only on a genuinely new item, respectively — see [LoadState] and
     *  [ItemState]. Two assignments in [MpvLoadPipeline.loadUrl] replace what used to be two lists of hand-written
     *  clears, which is what stops a field being left out of one of them. */
    @Volatile var load = LoadState()

    /** mpv said it could not build a video chain for the current load — on the direct surface, its own
     *  silent switch to software frames the surface cannot show. The decode check stops waiting when it
     *  fires. A signal rather than [LoadState] state, so it is renewed beside it in [MpvLoadPipeline.loadUrl]. */
    @Volatile var videoChainFailed = CompletableDeferred<Unit>()
    @Volatile var item = ItemState()

    @Volatile var loadGeneration = 0
    // Fast-zap probe trimming (live only). usedTrimmedProbe = this load used a trimmed probe;
    // item.forceFullProbe = a trimmed load came back with no audio, so re-probe fully (the safety net).
    @Volatile var usedTrimmedProbe = false

    var currentTitle: String? = null
    var currentSubtitle: String? = null
    var currentYear: String? = null
    var currentLogoUrl: String? = null
    @Volatile var isLiveContent: Boolean = false

    /** The last title art handed in, with the [MediaMeta.artKey] it belongs to. */
    var titleLogo: Pair<String, String>? = null

    var preMuteVolume = 100

    // --- ExoPlayer handoff surface fields ---
    @Volatile var attachedSurface: Surface? = null
    @Volatile var surfaceW = 0
    @Volatile var surfaceH = 0
    // One-shot: the next loadUrl must recreate the SurfaceView even for ≤1080p content — set by the
    // manual engine toggle, where the outgoing engine's MediaCodec session leaves the surface dirty.
    @Volatile var forceSurfaceResetNextLoad = false

    var queueLoadGeneration = 0
    /** The queue load whose URL is still being fetched (a Stalker link), or -1.
     *  The previous track keeps playing meanwhile, and its end must not advance the queue a second time. */
    var resolvingQueueGeneration = -1

    /** True while mpv owns a stream (loaded or loading) — i.e. while it may still hold a provider session. */
    val hasActiveStream: Boolean get() = currentUrl != null || pendingUrl != null

    val currentMediaContentKey: String? get() = if (currentUrl != null) currentContentKey else null

    private fun refreshActive() {
        active.value = currentUrlField != null || pendingUrlField != null
    }

    /** The metadata of the item currently loaded — every reload (retry, reconnect, engine switch,
     *  background restore) re-passes this rather than rebuilding it field by field, so a field added
     *  to [MediaMeta] can't be dropped on the way. It is the very object [MpvLoadPipeline.loadUrl] was given: rebuilding
     *  it from the separate fields did drop one, [MediaMeta.trackKey], so a series' remembered language
     *  was looked up and saved under the episode after every retry. */
    fun currentMetaSnapshot(): MediaMeta = currentMeta.value

    /**
     * Title art for the film or show [key] names ([MediaMeta.artKey]). The app looks it up after the
     * load has started, so playback never waits on it; a late answer for an item no longer playing is
     * only kept, and shows if that item comes back (the next episode of the same show). A null
     * [key] or [url] (no provider id, no TMDB match, no logo) changes nothing.
     */
    fun setTitleLogo(key: String?, url: String?) {
        if (key == null || url == null) return
        titleLogo = key to url
        val meta = currentMeta.value
        if (meta.artKey == key) currentMeta.value = meta.copy(titleLogoUrl = url)
    }

    /** The User-Agent mpv sends for [url]: the item's own, else the fallback on a panel known to block
     *  the default, else the default. */
    fun effectiveUserAgent(url: String): String =
        currentUserAgent
            ?: HttpClient.FALLBACK_USER_AGENT.takeIf { LiveStreamQuirks.blocksDefaultUserAgent(url) }
            ?: HttpClient.DEFAULT_USER_AGENT

    /** Semantic media details for the playback error renderer. */
    fun mediaSpec(): MediaSpec? =
        MpvCodecPolicy.mediaSpec(load.currentVideoCodec, load.currentWidthPx, load.currentHeightPx, load.currentHwdec, directRender.value)

    fun updateLivePicture() {
        val now = livePicture.value ?: return
        // Before this load's FILE_LOADED a size is still the old file's.
        val offered = load.liveSizes.takeIf { load.fileLoaded && load.fileLoadedGeneration == loadGeneration }
        livePicture.value = now.copy(size = offered?.let { VideoQuality.bestSize(it.size, it, videoSize.value) })
    }

    /**
     * Shares [classifyResolution] with the live preview engine so the same channel never shows one
     * quality fullscreen and another in the preview pane. Width defaults to the last reported frame
     * width, which is what lets a vertically-cropped cinemascope stream classify correctly.
     */
    fun resolutionLabel(height: Int, width: Int = load.currentWidthPx): String? =
        classifyResolution(width, height)

    /** What a zoom, volume or audio delay chosen here is remembered under: the item's own key, else the
     *  address it plays from — never a saved copy's loopback address, which is new every time. */
    fun prefsKey(): String? =
        currentContentKey ?: currentUrl?.takeUnless { tv.own.owntv.core.timeshift.TimeshiftServer.isLocal(it) }

    // Live and catch-up have none (their end is the guide's "End of programme"), nor does an engine that
    // is not playing — on a television a live channel plays on the preview engine while this one idles.
    fun itemEndKind(): SleepTimer.EndKind? = when {
        !hasActiveStream || isLiveContent || item.archiveThisItem || duration.value <= 0L -> null
        currentEpisodeNumber != null -> SleepTimer.EndKind.EPISODE
        else -> SleepTimer.EndKind.FILM
    }

    fun remainingInItemMs(): Long = (duration.value - position.value).coerceAtLeast(0L)
}
