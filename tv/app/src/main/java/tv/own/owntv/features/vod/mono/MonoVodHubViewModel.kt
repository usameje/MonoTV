@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.vod.mono

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transform
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.customize.TitleRules
import tv.own.owntv.core.customize.titleRules
import tv.own.owntv.core.database.OwnTVDatabase
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.FavoriteDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.toCachedArtwork
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.trending.TmdbListRepository
import tv.own.owntv.features.home.ContinueCard
import tv.own.owntv.features.home.toContinueCard
import tv.own.owntv.ui.components.mono.FirstScreenGateMemory

/**
 * Shared Level 1 / Level 2 state and the rows of the Movies and Series hubs in `MonoShell`.
 *
 * Guardrails:
 * - One-shot `PagingSource.load(Refresh(...))` on `Dispatchers.IO` and zero retained `PagingSource` instances.
 * - Artwork and facts are cleared immediately on profile/source/hidden/sealed changes.
 * - Strictly excludes hidden and PIN-locked/sealed categories from all Level 1 rows.
 * - Hidden titles and the user's own names follow the grid's rule ([TitleRules]).
 * - Rows warm TMDB artwork from the cache (zero bulk network calls); a focused title, or a visible
 *   card without a picture, is resolved on demand (see [MonoVodFacts]).
 */
/** Favourites read before locked categories are dropped, so a few of them cannot empty the row. */
private const val FAVORITE_CANDIDATES = 60

/** A playlist lists a popular title once per language and quality: read enough to fill a row without them. */
private const val RANKED_COPIES = 10

internal class MonoVodHubViewModel(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val progressDao: ProgressDao,
    private val favoriteDao: FavoriteDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val metadata: MetadataRepository,
    database: OwnTVDatabase,
    val seasonCounts: StoredSeasonCounts,
    private val tmdbLists: TmdbListRepository,
) : ViewModel() {

    private val ratingDao = database.effectiveRatingDao()

    private data class ScopeKey(
        val profileId: Long,
        val sourceIds: List<Long>,
        val blockedCategoryIds: Set<Long>,
    ) {
        val isEmpty: Boolean get() = profileId < 0 || sourceIds.isEmpty()
    }

    /** What the rows read and what they leave out; a change of [rules] alone keeps the artwork and facts. */
    private data class Lists(val scope: ScopeKey, val rules: TitleRules, val epoch: Long = 0L)

    private val noLists = Lists(ScopeKey(-1L, emptyList(), emptySet()), SectionCustomizations().titleRules(emptySet()))

    /** The last scope epoch each hub list finished reading, so a new profile or playlist waits for its own read. */
    private val _movieHighlightsDone = MutableStateFlow(0L)
    private val _movieSlidesDone = MutableStateFlow(0L)
    private val _movieTmdbDone = MutableStateFlow(0L)
    private val _movieFavoritesDone = MutableStateFlow(0L)
    private val _movieContinueDone = MutableStateFlow(0L)
    private val _seriesHighlightsDone = MutableStateFlow(0L)
    private val _seriesSlidesDone = MutableStateFlow(0L)
    private val _seriesTmdbDone = MutableStateFlow(0L)
    private val _seriesFavoritesDone = MutableStateFlow(0L)
    private val _seriesContinueDone = MutableStateFlow(0L)

    private val _movieImdbRatings = MutableStateFlow<Map<Long, Double>>(emptyMap())
    val movieImdbRatings: StateFlow<Map<Long, Double>> = _movieImdbRatings.asStateFlow()

    val movieFacts = MonoVodFacts<MovieEntity>(
        viewModelScope, { it.id },
        stored = { metadata.storedDetails(it).also { _ -> noteImdb(it) } },
        fetch = { metadata.browseDetails(it).also { _ -> noteImdb(it) } },
    ) { id, row ->
        row.toCachedArtwork()?.let { art -> _movieArtwork.update { it + (id to art) } }
    }
    private val _seriesImdbRatings = MutableStateFlow<Map<Long, Double>>(emptyMap())
    val seriesImdbRatings: StateFlow<Map<Long, Double>> = _seriesImdbRatings.asStateFlow()

    val seriesFacts = MonoVodFacts<SeriesEntity>(
        viewModelScope, { it.id },
        stored = { metadata.storedDetails(it).also { _ -> noteImdb(it) } },
        fetch = { metadata.browseDetails(it).also { _ -> noteImdb(it) } },
    ) { id, row ->
        row.toCachedArtwork()?.let { art -> _seriesArtwork.update { it + (id to art) } }
    }

    /** The IMDb score of a title without a stored rating, before its facts show: the hero never names TMDB's first. */
    private suspend fun noteImdb(movie: MovieEntity) {
        if (movie.effectiveRatingX10 != null) return
        val localKey = MetadataRepository.movieLocalKey(movie)
        val streamId = movie.remoteId?.takeIf(String::isNotBlank) ?: localKey
        val found = metadata.localImdbRatings(movie.sourceId, MediaType.MOVIE.name, listOf(streamId), mapOf(localKey to streamId))[streamId] ?: return
        _movieImdbRatings.update { (if (it.size > 400) emptyMap() else it) + (movie.id to found) }
    }

    /** The IMDb score of a title without a stored rating, before its facts show: the hero never names TMDB's first. */
    private suspend fun noteImdb(series: SeriesEntity) {
        if (series.effectiveRatingX10 != null) return
        val localKey = MetadataRepository.seriesLocalKey(series)
        val streamId = series.remoteId?.takeIf(String::isNotBlank) ?: localKey
        val found = metadata.localImdbRatings(series.sourceId, MediaType.SERIES.name, listOf(streamId), mapOf(localKey to streamId))[streamId] ?: return
        _seriesImdbRatings.update { (if (it.size > 400) emptyMap() else it) + (series.id to found) }
    }

    val movies = MonoBrowseNav()
    val series = MonoBrowseNav()
    val movieGate = FirstScreenGateMemory()
    val seriesGate = FirstScreenGateMemory()

    private val movieLists: StateFlow<Lists> = listsFlow(MediaType.MOVIE)
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists)

    private val movieScope: StateFlow<ScopeKey> = movieLists.map { it.scope }
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists.scope)

    private val seriesLists: StateFlow<Lists> = listsFlow(MediaType.SERIES)
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists)

    private val seriesScope: StateFlow<ScopeKey> = seriesLists.map { it.scope }
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists.scope)

    val movieCategoryCounts: StateFlow<Map<Long, Int>> = movieScope
        .flatMapLatest { s ->
            if (s.sourceIds.isEmpty()) flowOf(emptyMap())
            else movieDao.observeCountsByCategory(s.sourceIds).map { rows ->
                rows.associate { it.categoryId to it.itemCount }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val seriesCategoryCounts: StateFlow<Map<Long, Int>> = seriesScope
        .flatMapLatest { s ->
            if (s.sourceIds.isEmpty()) flowOf(emptyMap())
            else seriesDao.observeCountsByCategory(s.sourceIds).map { rows ->
                rows.associate { it.categoryId to it.itemCount }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val movieAllCount: StateFlow<Int> = movieScope
        .flatMapLatest { s -> if (s.sourceIds.isEmpty()) flowOf(0) else movieDao.countAll(s.sourceIds) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    val seriesAllCount: StateFlow<Int> = seriesScope
        .flatMapLatest { s -> if (s.sourceIds.isEmpty()) flowOf(0) else seriesDao.countAll(s.sourceIds) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), 0)

    /** How far every started film and show is, read in one go for all grid posters; a poster never waits for it. */
    val movieMarks: StateFlow<Map<Long, PosterMark>> = movieScope.map { it.profileId }.distinctUntilChanged()
        .flatMapLatest { if (it < 0) flowOf(emptyMap()) else progressDao.observeMovieProgress(it).map(::filmMarks) }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val seriesMarks: StateFlow<Map<Long, PosterMark>> = seriesScope.map { it.profileId }.distinctUntilChanged()
        .flatMapLatest {
            if (it < 0) flowOf(emptyMap())
            else combine(progressDao.observeLatestEpisodeProgressPerSeries(it), progressDao.observeFinishedSeries(it), ::showMarks)
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** Bumped when the hub is shown again: the Favorites grid can reorder the list without changing who is in it. */
    private val favoritesTick = MutableStateFlow(0)

    fun refreshFavorites() {
        favoritesTick.update { it + 1 }
        retryTopRated()
    }

    /** "My List": this profile's favourite movies in their own order, minus hidden and locked categories. */
    val movieFavorites: StateFlow<List<MovieEntity>> = movieLists
        .flatMapLatest { lists ->
            val (s, rules) = lists
            flow<List<MovieEntity>> {
                if (lists.epoch > 0L) movieScopeReset.first { it >= lists.epoch }
                if (s.isEmpty) {
                    emit(emptyList())
                    if (lists.epoch > 0L) markDone(_movieFavoritesDone, lists.epoch)
                } else {
                    emitAll(
                        combine(favoriteDao.observeFavoriteIds(s.profileId, MediaType.MOVIE), favoritesTick) { _, _ -> }
                            .transform {
                                val out = hubRow(
                                    MonoBrowseMetrics.RowPreviewLimit, FAVORITE_CANDIDATES, !rules.changeNothing,
                                    read = { VodPerf.read("favorites") { movieDao.snapshotFavoritesManual(s.profileId, ContentOrderEntity.FAV_CONTEXT, s.sourceIds, it) } },
                                ) { found -> found.filter { rules.shows(it) } }.map { rules.named(it) }
                                warmMovieArtwork(out)
                                emit(out)
                                if (lists.epoch > 0L) markDone(_movieFavoritesDone, lists.epoch)
                            },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val seriesFavorites: StateFlow<List<SeriesEntity>> = seriesLists
        .flatMapLatest { lists ->
            val (s, rules) = lists
            flow<List<SeriesEntity>> {
                if (lists.epoch > 0L) seriesScopeReset.first { it >= lists.epoch }
                if (s.isEmpty) {
                    emit(emptyList())
                    if (lists.epoch > 0L) markDone(_seriesFavoritesDone, lists.epoch)
                } else {
                    emitAll(
                        combine(favoriteDao.observeFavoriteIds(s.profileId, MediaType.SERIES), favoritesTick) { _, _ -> }
                            .transform {
                                val out = hubRow(
                                    MonoBrowseMetrics.RowPreviewLimit, FAVORITE_CANDIDATES, !rules.changeNothing,
                                    read = { VodPerf.read("favorites") { seriesDao.snapshotFavoritesManual(s.profileId, ContentOrderEntity.FAV_CONTEXT, s.sourceIds, it) } },
                                ) { found -> found.filter { rules.shows(it) } }.map { rules.named(it) }
                                warmSeriesArtwork(out)
                                emit(out)
                                if (lists.epoch > 0L) markDone(_seriesFavoritesDone, lists.epoch)
                            },
                    )
                }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Continue watching and trending titles handed over from For you's feed (`HomeViewModel`), tagged
     * with the (profile, playlist) they belong to so a switch never marks ready on stale data.
     */
    private data class HomeFeedSnapshot(
        val scope: Pair<Long?, Long>,
        val continueMovies: List<LauncherContinuationItem>,
        val continueSeries: List<LauncherContinuationItem>,
        val trendingMovies: List<MovieEntity>,
        val trendingSeries: List<SeriesEntity>,
    )

    private val expectedHomeScope = MutableStateFlow<Pair<Long?, Long>?>(null)
    private val homeFeed = MutableStateFlow<HomeFeedSnapshot?>(null)

    private val matchedHomeFeed: Flow<HomeFeedSnapshot?> = combine(homeFeed, expectedHomeScope) { feed, expected ->
        feed?.takeIf { expected == null || it.scope == expected }
    }.distinctUntilChanged()

    fun setExpectedHomeScope(scope: Pair<Long?, Long>) {
        expectedHomeScope.value = scope
    }

    fun setHomeFeed(
        scope: Pair<Long?, Long>,
        continueMovies: List<LauncherContinuationItem>,
        continueSeries: List<LauncherContinuationItem>,
        trendingMovies: List<MovieEntity>,
        trendingSeries: List<SeriesEntity>,
    ) {
        homeFeed.value = HomeFeedSnapshot(scope, continueMovies, continueSeries, trendingMovies, trendingSeries)
    }

    /** What each Continue watching card plays and shows, by film id and by show id, from the same feed as the rows. */
    val movieContinueCards: StateFlow<Map<Long, ContinueCard>> = matchedHomeFeed
        .map { feed -> feed?.continueMovies.orEmpty().mapNotNull { it.toContinueCard() }.associateBy { it.playId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val seriesContinueCards: StateFlow<Map<Long, ContinueCard>> = matchedHomeFeed
        .map { feed -> feed?.continueSeries.orEmpty().mapNotNull { it.toContinueCard() }.associateBy { it.showId ?: it.playId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val movieContinue: StateFlow<List<MovieEntity>> = combine(
        movieLists,
        matchedHomeFeed.map { it?.let { f -> f.scope to f.continueMovies } }.distinctUntilChanged(),
    ) { lists, feed -> lists to feed }
        .transformLatest { (lists, feed) ->
            if (lists.epoch > 0L) movieScopeReset.first { it >= lists.epoch }
            if (lists.scope.isEmpty) {
                emit(emptyList<MovieEntity>())
                if (lists.epoch > 0L) markDone(_movieContinueDone, lists.epoch)
            } else if (feed == null) {
                emit(emptyList<MovieEntity>())
            } else {
                val out = continueMovies(lists, feed.second)
                emit(out)
                if (lists.epoch > 0L) markDone(_movieContinueDone, lists.epoch)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _movieTopRated = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieTopRated: StateFlow<List<MovieEntity>> = _movieTopRated.asStateFlow()

    private val _movieRecent = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieRecent: StateFlow<List<MovieEntity>> = _movieRecent.asStateFlow()

    val seriesContinue: StateFlow<List<SeriesEntity>> = combine(
        seriesLists,
        matchedHomeFeed.map { it?.let { f -> f.scope to f.continueSeries } }.distinctUntilChanged(),
    ) { lists, feed -> lists to feed }
        .transformLatest { (lists, feed) ->
            if (lists.epoch > 0L) seriesScopeReset.first { it >= lists.epoch }
            if (lists.scope.isEmpty) {
                emit(emptyList<SeriesEntity>())
                if (lists.epoch > 0L) markDone(_seriesContinueDone, lists.epoch)
            } else if (feed == null) {
                emit(emptyList<SeriesEntity>())
            } else {
                val out = continueSeries(lists, feed.second)
                emit(out)
                if (lists.epoch > 0L) markDone(_seriesContinueDone, lists.epoch)
            }
        }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The feed's films in its order (newest first), minus anything this scope may not show. */
    private suspend fun continueMovies(lists: Lists, items: List<LauncherContinuationItem>): List<MovieEntity> {
        val (scope, rules) = lists
        if (scope.isEmpty || items.isEmpty()) return emptyList()
        val ids = items.map { it.sourceItemId }
        val out = withContext(Dispatchers.IO) {
            val byId = movieDao.getByIds(ids).associateBy { it.id }
            ids.mapNotNull { byId[it] }.filter { it.sourceId in scope.sourceIds && rules.shows(it) }.map { rules.named(it) }
        }
        warmMovieArtwork(out)
        return out
    }

    /** The feed's episodes as their shows, once each, in the feed's order. */
    private suspend fun continueSeries(lists: Lists, items: List<LauncherContinuationItem>): List<SeriesEntity> {
        val (scope, rules) = lists
        if (scope.isEmpty || items.isEmpty()) return emptyList()
        val out = withContext(Dispatchers.IO) {
            val showIds = items.mapNotNull { seriesDao.getEpisodeById(it.targetItemId)?.seriesId }.distinct()
            val byId = seriesDao.getSeriesByIds(showIds).associateBy { it.id }
            showIds.mapNotNull { byId[it] }.filter { it.sourceId in scope.sourceIds && rules.shows(it) }.map { rules.named(it) }
        }
        warmSeriesArtwork(out)
        return out
    }

    private val _seriesTopRated = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesTopRated: StateFlow<List<SeriesEntity>> = _seriesTopRated.asStateFlow()

    private val _seriesRecent = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesRecent: StateFlow<List<SeriesEntity>> = _seriesRecent.asStateFlow()

    private val _movieArtwork = MutableStateFlow<Map<Long, CachedArtwork>>(emptyMap())
    val movieArtwork: StateFlow<Map<Long, CachedArtwork>> = _movieArtwork.asStateFlow()

    private val _seriesArtwork = MutableStateFlow<Map<Long, CachedArtwork>>(emptyMap())
    val seriesArtwork: StateFlow<Map<Long, CachedArtwork>> = _seriesArtwork.asStateFlow()

    /** The current scope epoch of the movie and series hub lists. */
    private val movieEpoch: StateFlow<Long> = movieLists.map { it.epoch }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists.epoch)
    private val seriesEpoch: StateFlow<Long> = seriesLists.map { it.epoch }.distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, noLists.epoch)

    /** True once all Level 1 lists and their cached artwork for movies have been read. */
    val movieHubReady: StateFlow<Boolean> = hubReady(
        movieEpoch, _movieHighlightsDone, _movieSlidesDone, _movieTmdbDone, _movieFavoritesDone, _movieContinueDone,
    )

    /** True once all Level 1 lists and their cached artwork for series have been read. */
    val seriesHubReady: StateFlow<Boolean> = hubReady(
        seriesEpoch, _seriesHighlightsDone, _seriesSlidesDone, _seriesTmdbDone, _seriesFavoritesDone, _seriesContinueDone,
    )

    private fun hubReady(
        epoch: StateFlow<Long>,
        highlights: StateFlow<Long>,
        slides: StateFlow<Long>,
        tmdb: StateFlow<Long>,
        favorites: StateFlow<Long>,
        continueWatching: StateFlow<Long>,
    ): StateFlow<Boolean> {
        val fourDone = combine(highlights, slides, tmdb, favorites) { h, s, t, f ->
            minOf(minOf(h, s), minOf(t, f))
        }
        val allDone = combine(fourDone, continueWatching, ::minOf)
        return combine(allDone, epoch) { finished, current -> current > 0L && finished == current }
            .stateIn(viewModelScope, SharingStarted.Eagerly, false)
    }

    private fun markDone(done: MutableStateFlow<Long>, epoch: Long) {
        done.update { if (epoch > it) epoch else it }
    }

    /** The rows of TMDB's lists (see [tmdbRowsFlow]). */
    val movieTmdbRows: StateFlow<List<MonoTmdbRow<MovieEntity>>> = tmdbRowsFlow(movieLists, MediaType.MOVIE) { (_, rules), ids ->
        movieDao.getByIds(ids).filter { rules.shows(it) }.map { rules.named(it) }.associateBy { it.id }.also { warmMovieArtwork(it.values.toList()) }
    }

    val seriesTmdbRows: StateFlow<List<MonoTmdbRow<SeriesEntity>>> = tmdbRowsFlow(seriesLists, MediaType.SERIES) { (_, rules), ids ->
        seriesDao.getSeriesByIds(ids).filter { rules.shows(it) }.map { rules.named(it) }.associateBy { it.id }.also { warmSeriesArtwork(it.values.toList()) }
    }

    /** Matched again when the hub is shown again or the trending titles change, both of which follow a sync; empty at once for a new scope. */
    private fun <T> tmdbRowsFlow(
        lists: StateFlow<Lists>,
        type: MediaType,
        read: suspend (Lists, List<Long>) -> Map<Long, T>,
    ): StateFlow<List<MonoTmdbRow<T>>> {
        val none = tmdbRows<T>(if (type == MediaType.SERIES) MetadataType.TV else MetadataType.MOVIE)
        val done = if (type == MediaType.SERIES) _seriesTmdbDone else _movieTmdbDone
        val scopeReset = if (type == MediaType.SERIES) seriesScopeReset else movieScopeReset
        val trendingFeed = homeFeed.map { it?.trendingMovies to it?.trendingSeries }.distinctUntilChanged()
        return lists.map { it.scope to it.epoch }.distinctUntilChanged().flatMapLatest { (scope, epoch) ->
            flow {
                if (epoch > 0L) scopeReset.first { it >= epoch }
                emit(0L to none)
                if (scope.isEmpty) {
                    emit(epoch to none)
                } else {
                    emitAll(
                        combine(lists, favoritesTick, trendingFeed) { now, _, _ -> now }.flatMapLatest { now ->
                            tmdbLists.matches(type, scope.sourceIds, scope.blockedCategoryIds, MonoBrowseMetrics.RowPreviewLimit).map { found ->
                                val titles = read(now, found.values.flatten().distinct())
                                val rows = none.map { row -> row.copy(items = found[row.list].orEmpty().mapNotNull(titles::get)) }
                                epoch to rows
                            }
                        },
                    )
                }
            }
        }
            .flowOn(Dispatchers.IO)
            .transform { (epoch, rows) ->
                emit(rows)
                if (epoch > 0L) markDone(done, epoch)
            }
            .stateIn(viewModelScope, SharingStarted.Eagerly, none)
    }

    /** Level 1 hero slides: what is trending on TMDB (see [loadMovieSlides]). */
    private val _movieSlides = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieSlides: StateFlow<List<MovieEntity>> = _movieSlides.asStateFlow()

    private val _seriesSlides = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesSlides: StateFlow<List<SeriesEntity>> = _seriesSlides.asStateFlow()

    /** The scope epoch whose resets finished; loaders of that scope wait for it before writing. */
    private val movieScopeReset = MutableStateFlow(0L)
    private val seriesScopeReset = MutableStateFlow(0L)

    /** Trailer keys learned per slide item from the cache (focused-item lookup only). */
    private val _movieTrailerKeys = MutableStateFlow<Map<Long, String>>(emptyMap())
    val movieTrailerKeys: StateFlow<Map<Long, String>> = _movieTrailerKeys.asStateFlow()

    private val _seriesTrailerKeys = MutableStateFlow<Map<Long, String>>(emptyMap())
    val seriesTrailerKeys: StateFlow<Map<Long, String>> = _seriesTrailerKeys.asStateFlow()

    init {
        MetadataSettingsReload(settings.metadataConfigFlow, viewModelScope) {
            movieFacts.clear()
            seriesFacts.clear()
            _movieArtwork.value = emptyMap()
            _seriesArtwork.value = emptyMap()
            _movieTrailerKeys.value = emptyMap()
            _seriesTrailerKeys.value = emptyMap()
            val movies = (
                _movieSlides.value + _movieTopRated.value + _movieRecent.value +
                    movieFavorites.value + movieContinue.value +
                    movieTmdbRows.value.flatMap { it.items }
                ).distinctBy { it.id }
            val series = (
                _seriesSlides.value + _seriesTopRated.value + _seriesRecent.value +
                    seriesFavorites.value + seriesContinue.value +
                    seriesTmdbRows.value.flatMap { it.items }
                ).distinctBy { it.id }
            viewModelScope.launch {
                warmMovieArtwork(movies)
                warmSeriesArtwork(series)
            }
        }
        viewModelScope.launch {
            var shown: ScopeKey? = null
            movieLists.collectLatest { lists ->
                if (lists.scope != shown) {
                    _movieArtwork.value = emptyMap()
                    _movieSlides.value = emptyList()
                    _movieTrailerKeys.value = emptyMap()
                    movieFacts.clear()
                    _movieImdbRatings.value = emptyMap()
                    if (shown != null) movieGate.reset()
                    shown = lists.scope
                }
                if (lists.epoch > movieScopeReset.value) movieScopeReset.value = lists.epoch
                loadMovieHighlights(lists)
            }
        }
        viewModelScope.launch {
            var shown: ScopeKey? = null
            seriesLists.collectLatest { lists ->
                if (lists.scope != shown) {
                    _seriesArtwork.value = emptyMap()
                    _seriesSlides.value = emptyList()
                    _seriesTrailerKeys.value = emptyMap()
                    seriesFacts.clear()
                    _seriesImdbRatings.value = emptyMap()
                    if (shown != null) seriesGate.reset()
                    shown = lists.scope
                }
                if (lists.epoch > seriesScopeReset.value) seriesScopeReset.value = lists.epoch
                loadSeriesHighlights(lists)
            }
        }
        viewModelScope.launch {
            combine(
                movieLists,
                matchedHomeFeed.map { it?.let { f -> f.scope to f.trendingMovies } }.distinctUntilChanged(),
                ::Pair,
            ).collectLatest { (lists, feed) -> loadMovieSlides(lists, feed?.second) }
        }
        viewModelScope.launch {
            combine(
                seriesLists,
                matchedHomeFeed.map { it?.let { f -> f.scope to f.trendingSeries } }.distinctUntilChanged(),
                ::Pair,
            ).collectLatest { (lists, feed) -> loadSeriesSlides(lists, feed?.second) }
        }
    }

    private var movieHighlightsRead: Lists? = null
    private var seriesHighlightsRead: Lists? = null

    private suspend fun rankedMovie(lists: Lists, limit: Int, enough: Int = limit): List<MovieEntity> = withContext(Dispatchers.IO) {
        val (scope, rules) = lists
        hubRow(
            limit, limit * RANKED_COPIES, !rules.changeNothing, enough,
            read = { VodPerf.read("ranked") { ratingDao.topRankedMovies(scope.sourceIds, it) } },
        ) { found ->
            found.filter { rules.shows(it) }.oncePerTitle { monoTitleKey(it.providerTmdbId, it.canonicalTitle, it.parsedYear, it.name) }
        }.map { rules.named(it) }
    }

    private suspend fun recentMovie(lists: Lists, first: Int): List<MovieEntity> {
        val (scope, rules) = lists
        return hubRow(
            MonoBrowseMetrics.RowPreviewLimit, first, !rules.changeNothing,
            read = { VodPerf.read("recent") { loadOneShotPage(it) { movieDao.pagingAllDateAdded(scope.sourceIds) } } },
        ) { found -> found.filter { rules.shows(it) } }.map { rules.named(it) }
    }

    private suspend fun loadMovieHighlights(lists: Lists) {
        if (lists.scope.isEmpty) {
            _movieTopRated.value = emptyList()
            _movieRecent.value = emptyList()
            if (lists.epoch > 0L && movieLists.value == lists) markDone(_movieHighlightsDone, lists.epoch)
            return
        }
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val top = rankedMovie(lists, limit)
        val recent = recentMovie(lists, limit * 2)
        warmMovieArtwork((top.take(10) + recent.take(10)).distinctBy { it.id })
        if (movieLists.value != lists) return
        _movieTopRated.value = top
        _movieRecent.value = recent
        movieHighlightsRead = lists
        if (lists.epoch > 0L) markDone(_movieHighlightsDone, lists.epoch)
    }

    private suspend fun rankedSeries(lists: Lists, limit: Int, enough: Int = limit): List<SeriesEntity> = withContext(Dispatchers.IO) {
        val (scope, rules) = lists
        hubRow(
            limit, limit * RANKED_COPIES, !rules.changeNothing, enough,
            read = { VodPerf.read("ranked") { ratingDao.topRankedSeries(scope.sourceIds, it) } },
        ) { found ->
            found.filter { rules.shows(it) }.oncePerTitle { monoTitleKey(it.providerTmdbId, it.canonicalTitle, it.parsedYear, it.name) }
        }.map { rules.named(it) }
    }

    private suspend fun recentSeries(lists: Lists, first: Int): List<SeriesEntity> {
        val (scope, rules) = lists
        return hubRow(
            MonoBrowseMetrics.RowPreviewLimit, first, !rules.changeNothing,
            read = { VodPerf.read("recent") { loadOneShotPage(it) { seriesDao.pagingAllDateAdded(scope.sourceIds) } } },
        ) { found -> found.filter { rules.shows(it) } }.map { rules.named(it) }
    }

    private suspend fun loadSeriesHighlights(lists: Lists) {
        if (lists.scope.isEmpty) {
            _seriesTopRated.value = emptyList()
            _seriesRecent.value = emptyList()
            if (lists.epoch > 0L && seriesLists.value == lists) markDone(_seriesHighlightsDone, lists.epoch)
            return
        }
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val top = rankedSeries(lists, limit)
        val recent = recentSeries(lists, limit * 2)
        warmSeriesArtwork((top.take(10) + recent.take(10)).distinctBy { it.id })
        if (seriesLists.value != lists) return
        _seriesTopRated.value = top
        _seriesRecent.value = recent
        seriesHighlightsRead = lists
        if (lists.epoch > 0L) markDone(_seriesHighlightsDone, lists.epoch)
    }

    private suspend fun warmMovieArtwork(items: List<MovieEntity>) {
        val missing = items.filterNot { it.id in _movieArtwork.value }
        if (missing.isEmpty()) return
        val found = withContext(Dispatchers.IO) {
            runCatching { metadata.cachedMovieArtwork(missing) }.getOrDefault(emptyMap())
        }
        if (found.isNotEmpty()) _movieArtwork.update { (if (it.size > 400) emptyMap() else it) + found }
    }

    private suspend fun warmSeriesArtwork(items: List<SeriesEntity>) {
        val missing = items.filterNot { it.id in _seriesArtwork.value }
        if (missing.isEmpty()) return
        val found = withContext(Dispatchers.IO) {
            runCatching { metadata.cachedSeriesArtwork(missing) }.getOrDefault(emptyMap())
        }
        if (found.isNotEmpty()) _seriesArtwork.update { (if (it.size > 400) emptyMap() else it) + found }
    }

    private fun listsFlow(type: MediaType): Flow<Lists> {
        var lastScope: ScopeKey? = null
        var epoch = 0L
        fun withEpoch(scope: ScopeKey, rules: TitleRules): Lists {
            if (scope != lastScope) {
                lastScope = scope
                epoch += 1
            }
            return Lists(scope, rules, epoch)
        }
        return activeProfileSources(settings, sourceDao).flatMapLatest { aps ->
            val ids = if (type == MediaType.MOVIE) aps.movieSourceIds else aps.seriesSourceIds
            if (aps.profileId < 0L || ids.isEmpty()) {
                flowOf(withEpoch(ScopeKey(aps.profileId, emptyList(), emptySet()), noLists.rules))
            } else {
                combine(
                    categoryDao.observe(ids, type),
                    customize.observeVisible(aps.profileId, type),
                    profileDao.observeById(aps.profileId),
                ) { cats, cust, profile ->
                    val hidden = AdultCategoryClassifier.hiddenCategoryIds(
                        cats,
                        cust.hiddenCategories,
                        profile?.isKids == true,
                    )
                    withEpoch(ScopeKey(aps.profileId, ids, hidden + cust.sealedCategoryIds), cust.titleRules(hidden))
                }
            }
        }.distinctUntilChanged()
    }

    /**
     * Level 1 hero slides: the titles trending on TMDB that the playlists hold, best rank first. Only when
     * there is none (TMDB off, or nothing matched yet) the highest rated; never just the newest added.
     */
    private suspend fun loadMovieSlides(lists: Lists, titles: List<MovieEntity>?) {
        if (lists.epoch > 0L) movieScopeReset.first { it >= lists.epoch }
        val (scope, rules) = lists
        if (scope.isEmpty) {
            if (movieLists.value == lists) {
                _movieSlides.value = emptyList()
                if (lists.epoch > 0L) markDone(_movieSlidesDone, lists.epoch)
            }
            return
        }
        if (titles == null) return
        val count = MonoBrowseMetrics.HeroSlideCount
        val shown = titles.filter { it.sourceId in scope.sourceIds && rules.shows(it) }.map { rules.named(it) }
        val picked = trendingSlides(shown, count) { rankedMovie(lists, count) }
        warmMovieArtwork(picked)
        if (movieLists.value != lists) return
        _movieSlides.value = picked
        if (lists.epoch > 0L) markDone(_movieSlidesDone, lists.epoch)
    }

    private suspend fun loadSeriesSlides(lists: Lists, titles: List<SeriesEntity>?) {
        if (lists.epoch > 0L) seriesScopeReset.first { it >= lists.epoch }
        val (scope, rules) = lists
        if (scope.isEmpty) {
            if (seriesLists.value == lists) {
                _seriesSlides.value = emptyList()
                if (lists.epoch > 0L) markDone(_seriesSlidesDone, lists.epoch)
            }
            return
        }
        if (titles == null) return
        val count = MonoBrowseMetrics.HeroSlideCount
        val shown = titles.filter { it.sourceId in scope.sourceIds && rules.shows(it) }.map { rules.named(it) }
        val picked = trendingSlides(shown, count) { rankedSeries(lists, count) }
        warmSeriesArtwork(picked)
        if (seriesLists.value != lists) return
        _seriesSlides.value = picked
        if (lists.epoch > 0L) markDone(_seriesSlidesDone, lists.epoch)
    }

    /**
     * Ratings are collected in the background, after a fresh install or an update over days: a hub that
     * found no rated title asks again when it is shown again, once the first read is done.
     */
    private fun retryTopRated() {
        viewModelScope.launch {
            val lists = movieLists.value
            if (movieHighlightsRead == lists && _movieTopRated.value.isEmpty()) loadMovieHighlights(lists)
        }
        viewModelScope.launch {
            val lists = seriesLists.value
            if (seriesHighlightsRead == lists && _seriesTopRated.value.isEmpty()) loadSeriesHighlights(lists)
        }
    }

    /** Cache-only TMDB detail lookup for a focused item: trailer key, overview. Zero network. */
    suspend fun movieDetailCache(movie: MovieEntity) = withContext(Dispatchers.IO) {
        movie.providerTmdbId?.takeIf { it > 0 }
            ?.let { metadata.cachedDetails(it, MetadataType.MOVIE, allowNetwork = false) }
    }

    suspend fun seriesDetailCache(series: SeriesEntity) = withContext(Dispatchers.IO) {
        series.providerTmdbId?.takeIf { it > 0 }
            ?.let { metadata.cachedDetails(it, MetadataType.TV, allowNetwork = false) }
    }

    fun noteMovieTrailer(movieId: Long, trailerKey: String?) {
        if (trailerKey.isNullOrBlank()) return
        _movieTrailerKeys.update { it + (movieId to trailerKey) }
    }

    fun noteSeriesTrailer(seriesId: Long, trailerKey: String?) {
        if (trailerKey.isNullOrBlank()) return
        _seriesTrailerKeys.update { it + (seriesId to trailerKey) }
    }
}

internal suspend fun <T : Any> loadOneShotPage(
    limit: Int,
    sourceFactory: () -> PagingSource<Int, T>,
): List<T> = withContext(Dispatchers.IO) {
    val source = sourceFactory()
    val result = runCatching {
        source.load(PagingSource.LoadParams.Refresh(key = null, loadSize = limit, placeholdersEnabled = false))
    }.getOrNull()
    (result as? PagingSource.LoadResult.Page)?.data.orEmpty().take(limit)
}

/** Where focus returns after Details or the player closes over the 2-level Movies or Series browse. */
internal sealed interface MonoVodRestore {
    /** The hero's Play (expanded hero) takes the focus back. */
    data object Hero : MonoVodRestore

    /** A hub row: [rowKey] is a `HUB_ROW_*` key, [cardKey] the item id (or a marker). */
    data class Hub(val rowKey: String, val cardKey: Any?) : MonoVodRestore

    /** A Level 2 grid card, and where it was in the whole list ([index]) in case it is gone by then. */
    data class Grid(val cardId: Long, val index: Int) : MonoVodRestore
}

