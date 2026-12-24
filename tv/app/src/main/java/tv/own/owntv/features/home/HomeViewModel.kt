package tv.own.owntv.features.home

import androidx.compose.runtime.Immutable

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.categorylock.PlaybackGate
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.home.HomeFeedReader
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.model.HomeConfig
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.categorylock.sealedCategoryKeys
import tv.own.owntv.features.vod.mono.MetadataSettingsReload

/**
 * What the Trending hero's info line and buttons need beyond the snapshot: TMDB genres (empty until the
 * cached details are read, or when TMDB has none), its title art, title, overview and backdrop, and its
 * age rating.
 */
@Immutable
data class TrendingExtras(
    val genres: List<String> = emptyList(),
    /** TMDB title art, shown instead of the text title when there is one (as the films/series hero). */
    val logoUrl: String? = null,
    /** The age rating from the cached TMDB details, for the hero's corner box. */
    val certification: String? = null,
    val title: String? = null,
    val overview: String? = null,
    val backdropUrl: String? = null,
)

/** Maps a cached TMDB details row to what the Trending hero shows beyond its snapshot. */
internal fun trendingExtrasFrom(cache: MetadataCacheEntity?): TrendingExtras {
    val genres = cache?.genresJson
        ?.let { json -> runCatching { org.json.JSONArray(json) }.getOrNull() }
        ?.let { a -> (0 until a.length()).mapNotNull { a.optString(it).takeIf(String::isNotBlank) } }
        .orEmpty()
    return TrendingExtras(
        genres = genres,
        logoUrl = MetadataImages.logo(cache?.logoPath),
        certification = cache?.certification?.takeIf { it.isNotBlank() },
        title = cache?.title?.takeIf { it.isNotBlank() },
        overview = cache?.overview?.takeIf { it.isNotBlank() },
        backdropUrl = MetadataImages.backdrop(cache?.backdropPath, size = "w1280"),
    )
}

@Immutable
data class TrendingDetailsMetadata(
    val cache: MetadataCacheEntity?,
    val tmdbWins: Boolean,
)

@Immutable
data class HomeUiState(
    val trendingItems: List<TrendingHomeItem> = emptyList(),
    val activeTrendingIndex: Int = 0,
    /** Keyed by [TrendingHomeItem.stableKey]; filled for the title on screen. */
    val trendingExtras: Map<String, TrendingExtras> = emptyMap(),
    val continueMovies: List<LauncherContinuationItem> = emptyList(),
    val continueSeries: List<LauncherContinuationItem> = emptyList(),
    /** Movies' and Series' own longer Continue watching rows (core's per-type limit). */
    val hubContinueMovies: List<LauncherContinuationItem> = emptyList(),
    val hubContinueSeries: List<LauncherContinuationItem> = emptyList(),
    /** What Movies' and Series' own heroes show. */
    val hubTrendingMovies: List<MovieEntity> = emptyList(),
    val hubTrendingSeries: List<SeriesEntity> = emptyList(),
    val recentLive: List<ChannelEntity> = emptyList(),
    val favoriteLive: List<ChannelEntity> = emptyList(),
    val config: HomeConfig = HomeConfig(),
    val favoriteGuide: GuideSliceState = GuideSliceState(),
    /**
     * True until the first [HomeViewModel.loadHomeData] completes. Home's queries are profile-scoped and
     * already indexed, but on a cold boot their first reads come off slow eMMC (pages not yet in the OS
     * page cache) — that's the ~half-second gap between the shell painting and `home-data`. While that
     * runs Home draws nothing over the background rather than flashing the empty state (which looks wrong
     * for a user who does have history). Flips to false the moment real data publishes, and stays false
     * thereafter (refreshes don't blank it again).
     */
    val isLoading: Boolean = true,
    /** Profile and playlist the published Home rails belong to, so a switch waits for its own read. */
    val loadedProfileId: Long? = null,
    val loadedPlaylistId: Long? = null,
)

/** What the shared top-bar Continue chip points at. */
enum class ContinueKind { LIVE, MOVIE, EPISODE }
enum class ContinueAction { RESUME, PLAY, NEXT_UP, LAST_CHANNEL }

/** A single resumable target: semantic action and display name. */
@Immutable
data class ContinueTarget(
    val kind: ContinueKind,
    /** Display name (movie/series/channel). */
    val name: String,
    val action: ContinueAction,
    val channelId: Long = -1L,
    val movieId: Long = -1L,
    val seriesId: Long = -1L,
    val episodeId: Long = -1L,
    val positionMs: Long = 0L,
)

/** How long after the player closed a saved position may still arrive. */
private const val LATE_SAVE_MS = 3_000L

/** How many Continue watching titles are looked up ahead of their focus. */
private const val MAX_WARMED_TITLES = 10

class HomeViewModel(
    private val feed: HomeFeedReader,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val channelDao: ChannelDao,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val historyDao: tv.own.owntv.core.database.dao.HistoryDao,
    private val progressDao: tv.own.owntv.core.database.dao.ProgressDao,
    private val metadata: MetadataRepository,
    private val trendingDao: TrendingDao,
    private val customize: CustomizationStore,
    private val gate: PlaybackGate,
) : ViewModel() {
    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()
    private val trendingExtrasJobs = mutableMapOf<String, Job>()
    private var requestedPlaylistId: Long? = null

    /**
     * Single entry point for "rebuild the Home rails". Every trigger goes through here rather than
     * calling loadHomeData directly, because there is more than one of them and on a cold start they
     * all fire at once: the trending-table observer below gets Room's immediate first emission, and the
     * shell runs its own refresh as soon as Home is the selected section. Measured on a TCL, that put
     * two full loads — ~15 dependent queries each — on the database concurrently at the single most
     * contended moment of launch, and the two completion stamps landed 6ms apart, so the second one was
     * pure duplicated work. Conflating buffer + debounce collapses that burst into one load, and
     * collectLatest keeps a genuine post-sync invalidation from queueing behind a stale in-flight pass.
     */
    private val reloadRequests = MutableSharedFlow<Long?>(
        replay = 1, // the first request is emitted before the collector below is running — don't lose it
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )

    init {
        viewModelScope.launch {
            reloadRequests.collectLatest { known ->
                (known ?: currentProfileId())?.let { profileId ->
                    loadHomeData(profileId)
                }
            }
        }
        // Room invalidates this after the worker atomically replaces a snapshot, so Home updates even
        // when the user stays on the screen throughout a background post-sync refresh.
        //
        // drop(1) discards Room's *initial* emission, which carries no news: it fires the moment this
        // flow is collected, and loadHomeData reads the trending table itself anyway, so acting on it
        // only duplicated the load the shell already asks for when Home becomes the selected section.
        // On a cold start that duplicate was the single largest delay on the screen — the two triggers
        // arrived hundreds of milliseconds apart, so no amount of coalescing could merge them without
        // holding the first one back. Only genuine post-first invalidations reach here now.
        viewModelScope.launch {
            trendingDao.observeAllItems().drop(1).collect {
                reloadRequests.emit(null)
            }
        }
        // A lock closing or opening (the relock on leaving the app, a PIN entry) changes which titles
        // the rows may show. drop(1): the shell asks for the first load.
        viewModelScope.launch {
            customize.sealedCategoryKeys(settings.activeProfileId).drop(1).collect { reloadRequests.emit(null) }
        }
        // A film or show gaining or losing a resume point — one watched on another device and brought
        // over by a local sync above all — changes Continue Watching while Home may be on screen. Keyed
        // on which titles have one, not on positions: playback saves a position every few seconds. A
        // profile switch is not news here (the shell asks for that load), so only a change within one
        // profile reloads.
        @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
        viewModelScope.launch {
            var lastProfile: Long? = null
            settings.activeProfileId
                .flatMapLatest { pid ->
                    if (pid < 0) flowOf(null)
                    else combine(
                        progressDao.observeMovieProgress(pid).map { rows -> rows.mapTo(HashSet()) { it.itemId } },
                        progressDao.observeLatestEpisodeProgressPerSeries(pid).map { rows -> rows.mapTo(HashSet()) { it.seriesId } },
                    ) { films, shows -> Triple(pid, films, shows) }
                }
                .distinctUntilChanged()
                .collect { titles ->
                    val pid = titles?.first
                    if (pid != null && pid == lastProfile) reloadRequests.emit(pid)
                    lastProfile = pid
                }
        }
        MetadataSettingsReload(settings.metadataConfigFlow, viewModelScope) {
            trendingExtrasJobs.values.forEach { it.cancel() }
            trendingExtrasJobs.clear()
            _uiState.value = _uiState.value.copy(trendingExtras = emptyMap())
            _uiState.value.trendingItems.getOrNull(_uiState.value.activeTrendingIndex)?.let(::resolveTrendingExtras)
        }
    }

    // --- The single most-recent resumable item, for the shared top-bar Continue chip. ---
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    val continueTarget: StateFlow<ContinueTarget?> = settings.activeProfileId
        .flatMapLatest { pid ->
            if (pid < 0) flowOf(null)
            // The section's customizations ride along so a rename in Customize retitles the chip at once.
            else combine(historyDao.observeMostRecent(pid), customize.sealedCategoryKeys(flowOf(pid))) { h, _ -> h }
                .flatMapLatest { h ->
                    if (h == null) return@flatMapLatest flowOf(null)
                    val section = if (h.mediaType == MediaType.EPISODE) MediaType.SERIES else h.mediaType
                    customize.observe(pid, section).map { cust -> resolveContinue(pid, h, cust) }
                }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private suspend fun resolveContinue(
        pid: Long,
        h: tv.own.owntv.core.database.entity.WatchHistoryEntity,
        cust: SectionCustomizations,
    ): ContinueTarget? = when (h.mediaType) {
        MediaType.MOVIE -> movieDao.getById(h.itemId)?.let { m ->
            if (!gate.allows(m.categoryId) || customize.sealsCategory(pid, m.categoryId)) return@let null
            val pos = progressDao.get(pid, MediaType.MOVIE, m.id)?.positionMs ?: 0L
            ContinueTarget(ContinueKind.MOVIE, cust.displayName(m), if (pos > 0) ContinueAction.RESUME else ContinueAction.PLAY, movieId = m.id, positionMs = pos)
        }
        MediaType.EPISODE -> seriesDao.getEpisodeById(h.itemId)?.let { ep ->
            seriesDao.getSeriesById(ep.seriesId)?.let { s ->
                if (!gate.allows(s.categoryId) || customize.sealsCategory(pid, s.categoryId)) return@let null
                val pos = progressDao.get(pid, MediaType.EPISODE, ep.id)?.positionMs ?: 0L
                ContinueTarget(ContinueKind.EPISODE, cust.displayName(s), if (pos > 0) ContinueAction.RESUME else ContinueAction.NEXT_UP, seriesId = ep.seriesId, episodeId = ep.id, positionMs = pos)
            }
        }
        MediaType.LIVE -> channelDao.getById(h.itemId)?.let { c ->
            if (!gate.allows(c.categoryId) || customize.sealsCategory(pid, c.categoryId)) return@let null
            ContinueTarget(ContinueKind.LIVE, cust.displayName(c), ContinueAction.LAST_CHANNEL, channelId = c.id)
        }
        else -> null
    }

    fun navigateTrending(index: Int) {
        val items = _uiState.value.trendingItems
        if (index !in items.indices) return
        _uiState.value = _uiState.value.copy(activeTrendingIndex = index)
        resolveTrendingExtras(items[index])
    }

    /** Genres, title art, text, backdrop and age rating from the cached TMDB details. */
    private fun resolveTrendingExtras(item: TrendingHomeItem) {
        val key = item.stableKey
        if (_uiState.value.trendingExtras.containsKey(key) || trendingExtrasJobs.containsKey(key)) return
        val job = viewModelScope.launch(start = CoroutineStart.LAZY) {
            try {
                val cache = withContext(Dispatchers.IO) {
                    runCatching { resolveTrendingDetails(item).cache }.getOrNull()
                }
                if (trendingExtrasJobs[key] !== coroutineContext[Job]) return@launch
                val extras = trendingExtrasFrom(cache)
                _uiState.value = _uiState.value.copy(trendingExtras = _uiState.value.trendingExtras + (key to extras))
            } finally {
                if (trendingExtrasJobs[key] === coroutineContext[Job]) trendingExtrasJobs.remove(key)
            }
        }
        trendingExtrasJobs[key] = job
        job.start()
    }

    /** Re-resolve the exact saved provider row immediately before an action in case a sync replaced it. */
    suspend fun revalidateTrendingItem(item: TrendingHomeItem): TrendingHomeItem? = withContext(Dispatchers.IO) {
        when (item) {
            is TrendingHomeItem.Movie -> movieDao.getById(item.movie.id)
                ?.takeIf { it.sourceId == item.snapshot.sourceId }
                ?.let { item.copy(movie = it) }
            is TrendingHomeItem.Series -> seriesDao.getSeriesById(item.series.id)
                ?.takeIf { it.sourceId == item.snapshot.sourceId }
                ?.let { item.copy(series = it) }
        }
    }

    /** Load the same full cached TMDB payload used by Movies/Series details, using Trending's exact id. */
    suspend fun resolveTrendingDetails(item: TrendingHomeItem): TrendingDetailsMetadata = withContext(Dispatchers.IO) {
        val config = settings.metadataConfig()
        val cache = when (item) {
            is TrendingHomeItem.Movie -> metadata.resolveKnownMovie(item.movie, item.snapshot.tmdbId)
            is TrendingHomeItem.Series -> metadata.resolveKnownSeries(item.series, item.snapshot.tmdbId)
        }
        TrendingDetailsMetadata(cache = cache, tmdbWins = config.mode.tmdbWins)
    }

    /**
     * [profileId] lets a caller that already holds a *validated* active profile skip the lookup this
     * would otherwise do — a settings read plus a database round-trip that measured ~99ms on a TCL,
     * spent while the rails are still blank. The shell qualifies: it only composes once the launch
     * gate has confirmed the active id against Room's profile list. Everyone else passes nothing and
     * gets the lookup.
     */
    fun refresh(profileId: Long? = null, playlistId: Long? = null) {
        if (playlistId != null) requestedPlaylistId = playlistId
        reloadRequests.tryEmit(profileId?.takeIf { it >= 0 })
    }

    /**
     * [refresh] after the player closed. The last position is saved in the background while the player closes,
     * so the feed is read again if it lands after the first read: the row never shows the position before it.
     */
    fun refreshAfterPlayback(profileId: Long, playlistId: Long? = null) {
        refresh(profileId, playlistId)
        viewModelScope.launch {
            kotlinx.coroutines.withTimeoutOrNull(LATE_SAVE_MS) {
                combine(
                    progressDao.observeMovieProgress(profileId),
                    progressDao.observeLatestEpisodeProgressPerSeries(profileId),
                ) { films, shows -> films to shows }
                    .distinctUntilChanged()
                    .collect { refresh(profileId, playlistId) }
            }
        }
    }

    /**
     * The rails themselves are core's — the phone app builds the same feed from the same reader. What
     * stays here is what only a television does with it: the caches keyed to the previous pass.
     */
    private suspend fun loadHomeData(profileId: Long) {
        val previous = _uiState.value
        val targetPlaylistId = requestedPlaylistId
        val data = feed.load(profileId)
        _uiState.value = HomeUiState(
            trendingItems = data.trendingItems,
            activeTrendingIndex = previous.activeTrendingIndex
                .coerceIn(0, (data.trendingItems.size - 1).coerceAtLeast(0)),
            trendingExtras = _uiState.value.trendingExtras.filterKeys { key -> data.trendingItems.any { it.stableKey == key } },
            continueMovies = data.continueMovies,
            continueSeries = data.continueSeries,
            hubContinueMovies = data.hubContinueMovies,
            hubContinueSeries = data.hubContinueSeries,
            hubTrendingMovies = data.hubTrendingMovies,
            hubTrendingSeries = data.hubTrendingSeries,
            recentLive = data.recentLive,
            favoriteLive = data.favoriteLive,
            config = data.config,
            favoriteGuide = data.favoriteGuide,
            isLoading = false,
            loadedProfileId = profileId,
            loadedPlaylistId = targetPlaylistId,
        )
        tv.own.owntv.core.util.Perf.stamp("home-data")
        _uiState.value.trendingItems.getOrNull(_uiState.value.activeTrendingIndex)?.let(::resolveTrendingExtras)
        warmContinueArtwork(data.continueMovies + data.continueSeries)
    }

    private val warmedTitles = mutableSetOf<String>()

    /**
     * Looks up the newest Continue watching titles, so their stills are in the metadata cache: the row's
     * cards only read that cache.
     */
    private fun warmContinueArtwork(items: List<LauncherContinuationItem>) {
        val newest = items.sortedByDescending { it.lastEngagementAt }.take(MAX_WARMED_TITLES)
        newest.forEach { item ->
            val key = "${item.kind}:${item.targetItemId}"
            if (!warmedTitles.add(key)) return@forEach
            viewModelScope.launch {
                var found = false
                try {
                    // Off the cold-start path: the rails paint first, the stills fill in after.
                    delay(250)
                    found = withContext(Dispatchers.IO) { lookUpMetadata(item) }
                } finally {
                    // Nothing found: the next load asks again.
                    if (!found) warmedTitles.remove(key)
                }
            }
        }
    }

    private suspend fun lookUpMetadata(item: LauncherContinuationItem): Boolean = when (item.kind) {
        LauncherContinuationKind.MOVIE -> movieDao.getById(item.sourceItemId)?.let { metadata.resolveMovie(it) } != null
        LauncherContinuationKind.EPISODE -> {
            val episode = seriesDao.getEpisodeById(item.targetItemId)
            val series = episode?.let { seriesDao.getSeriesById(it.seriesId) }
            if (episode == null || series == null) {
                false
            } else {
                val show = metadata.resolveSeries(series)
                val still = if (show?.overview.isNullOrBlank()) metadata.resolveEpisode(series, episode) else null
                show != null || still != null
            }
        }
        LauncherContinuationKind.LIVE -> true
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

}
