@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.vod.mono

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.paging.PagingSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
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
import tv.own.owntv.features.home.ContinueCard
import tv.own.owntv.features.home.toContinueCard

/**
 * Shared Level 1 / Level 2 state & bounded lazy preview loader for Movies and Series in `MonoShell`.
 *
 * Guardrails:
 * - One-shot `PagingSource.load(Refresh(null, 20, false))` on `Dispatchers.IO` with bounded concurrency
 *   (`Semaphore(3)`) and zero retained `PagingSource` instances.
 * - Bounded LRU cache (max 40 categories) cleared immediately on profile/source/hidden/sealed changes.
 * - Strictly excludes hidden and PIN-locked/sealed categories from all Level 1 rows.
 * - Rows warm TMDB artwork from the cache (zero bulk network calls); a focused title, or a visible
 *   card without a picture, is resolved on demand (see [MonoVodFacts]).
 */
private const val SLIDE_CANDIDATES = 40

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
) : ViewModel() {

    private val ratingDao = database.effectiveRatingDao()

    private data class ScopeKey(
        val profileId: Long,
        val sourceIds: List<Long>,
        val blockedCategoryIds: Set<Long>,
    )

    private val previewGate = Semaphore(MonoBrowseMetrics.PreviewConcurrency)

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

    private val holdHintSeen = settings.browseHoldHintSeen.stateIn(viewModelScope, SharingStarted.Eagerly, true)
    private var holdHintClaimed = false

    /** True once ever: the caller shows the "Hold OK" hint. */
    fun claimHoldHint(): Boolean {
        if (holdHintSeen.value || holdHintClaimed) return false
        holdHintClaimed = true
        viewModelScope.launch { settings.markBrowseHoldHintSeen() }
        return true
    }

    val movies = MonoBrowseNav()
    val series = MonoBrowseNav()

    private val movieScope: StateFlow<ScopeKey> = scopeFlow(MediaType.MOVIE)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ScopeKey(-1L, emptyList(), emptySet()))

    private val seriesScope: StateFlow<ScopeKey> = scopeFlow(MediaType.SERIES)
        .stateIn(viewModelScope, SharingStarted.Eagerly, ScopeKey(-1L, emptyList(), emptySet()))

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

    /** Bumped when the hub is shown again: the Favorites grid can reorder the list without changing who is in it. */
    private val favoritesTick = MutableStateFlow(0)

    fun refreshFavorites() {
        favoritesTick.update { it + 1 }
    }

    /** "My List": this profile's favourite movies in their own order, minus hidden and locked categories. */
    val movieFavorites: StateFlow<List<MovieEntity>> = movieScope
        .flatMapLatest { s ->
            if (s.profileId < 0 || s.sourceIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(favoriteDao.observeFavoriteIds(s.profileId, MediaType.MOVIE), favoritesTick) { _, _ -> }
                    .map {
                        VodPerf.read("favorites") { movieDao.snapshotFavoritesManual(s.profileId, ContentOrderEntity.FAV_CONTEXT, s.sourceIds, FAVORITE_CANDIDATES) }
                            .filterNot { it.categoryId != null && it.categoryId in s.blockedCategoryIds }
                            .take(MonoBrowseMetrics.RowPreviewLimit)
                    }
                    .onEach { warmMovieArtwork(it) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val seriesFavorites: StateFlow<List<SeriesEntity>> = seriesScope
        .flatMapLatest { s ->
            if (s.profileId < 0 || s.sourceIds.isEmpty()) {
                flowOf(emptyList())
            } else {
                combine(favoriteDao.observeFavoriteIds(s.profileId, MediaType.SERIES), favoritesTick) { _, _ -> }
                    .map {
                        VodPerf.read("favorites") { seriesDao.snapshotFavoritesManual(s.profileId, ContentOrderEntity.FAV_CONTEXT, s.sourceIds, FAVORITE_CANDIDATES) }
                            .filterNot { it.categoryId != null && it.categoryId in s.blockedCategoryIds }
                            .take(MonoBrowseMetrics.RowPreviewLimit)
                    }
                    .onEach { warmSeriesArtwork(it) }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * Continue watching, handed over from For you's own feed (`HomeViewModel` over core's `HomeFeedReader`):
     * the same resume points, filters and reloads, so a title just watched is in both rows or in neither.
     */
    private val continueFeed = MutableStateFlow(ContinueFeed(emptyList(), emptyList()))

    private data class ContinueFeed(val movies: List<LauncherContinuationItem>, val series: List<LauncherContinuationItem>)

    fun setContinueFeed(movies: List<LauncherContinuationItem>, series: List<LauncherContinuationItem>) {
        continueFeed.value = ContinueFeed(movies, series)
    }

    /** What each Continue watching card plays and shows, by film id and by show id, from the same feed as the rows. */
    val movieContinueCards: StateFlow<Map<Long, ContinueCard>> = continueFeed
        .map { feed -> feed.movies.mapNotNull { it.toContinueCard() }.associateBy { it.playId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val seriesContinueCards: StateFlow<Map<Long, ContinueCard>> = continueFeed
        .map { feed -> feed.series.mapNotNull { it.toContinueCard() }.associateBy { it.showId ?: it.playId } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())

    val movieContinue: StateFlow<List<MovieEntity>> = combine(movieScope, continueFeed.map { it.movies }.distinctUntilChanged()) { s, items -> s to items }
        .mapLatest { (s, items) -> continueMovies(s, items) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _movieTopRated = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieTopRated: StateFlow<List<MovieEntity>> = _movieTopRated.asStateFlow()

    private val _movieRecent = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieRecent: StateFlow<List<MovieEntity>> = _movieRecent.asStateFlow()

    private val _movieCatPreviews = MutableStateFlow<Map<Long, List<MovieEntity>>>(emptyMap())
    val movieCatPreviews: StateFlow<Map<Long, List<MovieEntity>>> = _movieCatPreviews.asStateFlow()
    private val movieLoadingCats = HashSet<Long>()

    val seriesContinue: StateFlow<List<SeriesEntity>> = combine(seriesScope, continueFeed.map { it.series }.distinctUntilChanged()) { s, items -> s to items }
        .mapLatest { (s, items) -> continueSeries(s, items) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** The feed's films in its order (newest first), minus anything this scope may not show. */
    private suspend fun continueMovies(scope: ScopeKey, items: List<LauncherContinuationItem>): List<MovieEntity> {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty() || items.isEmpty()) return emptyList()
        val ids = items.map { it.sourceItemId }
        val out = withContext(Dispatchers.IO) {
            val byId = movieDao.getByIds(ids).associateBy { it.id }
            ids.mapNotNull { byId[it] }.filter { it.sourceId in scope.sourceIds }
                .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
        }
        warmMovieArtwork(out)
        return out
    }

    /** The feed's episodes as their shows, once each, in the feed's order. */
    private suspend fun continueSeries(scope: ScopeKey, items: List<LauncherContinuationItem>): List<SeriesEntity> {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty() || items.isEmpty()) return emptyList()
        val out = withContext(Dispatchers.IO) {
            val showIds = items.mapNotNull { seriesDao.getEpisodeById(it.targetItemId)?.seriesId }.distinct()
            val byId = seriesDao.getSeriesByIds(showIds).associateBy { it.id }
            showIds.mapNotNull { byId[it] }.filter { it.sourceId in scope.sourceIds }
                .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
        }
        warmSeriesArtwork(out)
        return out
    }

    private val _seriesTopRated = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesTopRated: StateFlow<List<SeriesEntity>> = _seriesTopRated.asStateFlow()

    private val _seriesRecent = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesRecent: StateFlow<List<SeriesEntity>> = _seriesRecent.asStateFlow()

    private val _seriesCatPreviews = MutableStateFlow<Map<Long, List<SeriesEntity>>>(emptyMap())
    val seriesCatPreviews: StateFlow<Map<Long, List<SeriesEntity>>> = _seriesCatPreviews.asStateFlow()
    private val seriesLoadingCats = HashSet<Long>()

    private val _movieArtwork = MutableStateFlow<Map<Long, CachedArtwork>>(emptyMap())
    val movieArtwork: StateFlow<Map<Long, CachedArtwork>> = _movieArtwork.asStateFlow()

    private val _seriesArtwork = MutableStateFlow<Map<Long, CachedArtwork>>(emptyMap())
    val seriesArtwork: StateFlow<Map<Long, CachedArtwork>> = _seriesArtwork.asStateFlow()

    /** Level 1 hero slides: 5-8 standout items, cache-only artwork (see [loadMovieSlides]). */
    private val _movieSlides = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieSlides: StateFlow<List<MovieEntity>> = _movieSlides.asStateFlow()

    private val _seriesSlides = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesSlides: StateFlow<List<SeriesEntity>> = _seriesSlides.asStateFlow()

    /** Trailer keys learned per slide item from the cache (focused-item lookup only). */
    private val _movieTrailerKeys = MutableStateFlow<Map<Long, String>>(emptyMap())
    val movieTrailerKeys: StateFlow<Map<Long, String>> = _movieTrailerKeys.asStateFlow()

    private val _seriesTrailerKeys = MutableStateFlow<Map<Long, String>>(emptyMap())
    val seriesTrailerKeys: StateFlow<Map<Long, String>> = _seriesTrailerKeys.asStateFlow()

    init {
        viewModelScope.launch {
            movieScope.collect { scope ->
                movieLoadingCats.clear()
                _movieCatPreviews.value = emptyMap()
                _movieArtwork.value = emptyMap()
                _movieSlides.value = emptyList()
                _movieTrailerKeys.value = emptyMap()
                movieFacts.clear()
                _movieImdbRatings.value = emptyMap()
                loadMovieHighlights(scope)
                loadMovieSlides(scope)
            }
        }
        viewModelScope.launch {
            seriesScope.collect { scope ->
                seriesLoadingCats.clear()
                _seriesCatPreviews.value = emptyMap()
                _seriesArtwork.value = emptyMap()
                _seriesSlides.value = emptyList()
                _seriesTrailerKeys.value = emptyMap()
                seriesFacts.clear()
                _seriesImdbRatings.value = emptyMap()
                loadSeriesHighlights(scope)
                loadSeriesSlides(scope)
            }
        }
    }

    fun requestMovieCategoryPreview(categoryId: Long) {
        val scope = movieScope.value
        if (scope.profileId < 0 || categoryId in scope.blockedCategoryIds) return
        if (categoryId in _movieCatPreviews.value || !movieLoadingCats.add(categoryId)) return
        viewModelScope.launch {
            try {
                val items = previewGate.withPermit {
                    VodPerf.read("preview") { loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { movieDao.pagingByCategory(categoryId) } }
                }
                if (movieScope.value != scope) return@launch
                _movieCatPreviews.update { trimCache(it + (categoryId to items)) }
                warmMovieArtwork(items)
            } finally {
                movieLoadingCats.remove(categoryId)
            }
        }
    }

    fun requestSeriesCategoryPreview(categoryId: Long) {
        val scope = seriesScope.value
        if (scope.profileId < 0 || categoryId in scope.blockedCategoryIds) return
        if (categoryId in _seriesCatPreviews.value || !seriesLoadingCats.add(categoryId)) return
        viewModelScope.launch {
            try {
                val items = previewGate.withPermit {
                    VodPerf.read("preview") { loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { seriesDao.pagingByCategory(categoryId) } }
                }
                if (seriesScope.value != scope) return@launch
                _seriesCatPreviews.update { trimCache(it + (categoryId to items)) }
                warmSeriesArtwork(items)
            } finally {
                seriesLoadingCats.remove(categoryId)
            }
        }
    }

    private suspend fun rankedMovie(scope: ScopeKey, limit: Int): List<MovieEntity> = withContext(Dispatchers.IO) {
        VodPerf.read("ranked") { ratingDao.topRankedMovies(scope.sourceIds, limit * RANKED_COPIES) }
            .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
            .oncePerTitle { monoTitleKey(it.providerTmdbId, it.canonicalTitle, it.parsedYear, it.name) }
            .take(limit)
    }

    private suspend fun loadMovieHighlights(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) {
            _movieTopRated.value = emptyList()
            _movieRecent.value = emptyList()
            return
        }
        val blocked = scope.blockedCategoryIds
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val top = rankedMovie(scope, limit)
        val recent = VodPerf.read("recent") { loadOneShotPage(limit * 2) { movieDao.pagingAllDateAdded(scope.sourceIds) } }
            .filterNot { it.categoryId != null && it.categoryId in blocked }
            .take(limit)
        if (movieScope.value != scope) return
        _movieTopRated.value = top
        _movieRecent.value = recent
        warmMovieArtwork((top.take(10) + recent.take(10)).distinctBy { it.id })
    }

    private suspend fun rankedSeries(scope: ScopeKey, limit: Int): List<SeriesEntity> = withContext(Dispatchers.IO) {
        VodPerf.read("ranked") { ratingDao.topRankedSeries(scope.sourceIds, limit * RANKED_COPIES) }
            .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
            .oncePerTitle { monoTitleKey(it.providerTmdbId, it.canonicalTitle, it.parsedYear, it.name) }
            .take(limit)
    }

    private suspend fun loadSeriesHighlights(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) {
            _seriesTopRated.value = emptyList()
            _seriesRecent.value = emptyList()
            return
        }
        val blocked = scope.blockedCategoryIds
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val top = rankedSeries(scope, limit)
        val recent = VodPerf.read("recent") { loadOneShotPage(limit * 2) { seriesDao.pagingAllDateAdded(scope.sourceIds) } }
            .filterNot { it.categoryId != null && it.categoryId in blocked }
            .take(limit)
        if (seriesScope.value != scope) return
        _seriesTopRated.value = top
        _seriesRecent.value = recent
        warmSeriesArtwork((top.take(10) + recent.take(10)).distinctBy { it.id })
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

    private fun scopeFlow(type: MediaType) = activeProfileSources(settings, sourceDao).flatMapLatest { aps ->
        val ids = if (type == MediaType.MOVIE) aps.movieSourceIds else aps.seriesSourceIds
        if (aps.profileId < 0L || ids.isEmpty()) {
            flowOf(ScopeKey(aps.profileId, emptyList(), emptySet()))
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
                ScopeKey(aps.profileId, ids, hidden + cust.sealedCategoryIds)
            }
        }
    }.distinctUntilChanged()

    /** Level 1 hero slides: 5-8 standouts from the titles with enough votes to be ranked. */
    private suspend fun loadMovieSlides(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) return
        val ranked = rankedMovie(scope, SLIDE_CANDIDATES)
        // The newest of the well-voted titles, then the highest rated; without any, just the newest.
        val picked = (ranked.sortedByDescending { it.addedAt ?: 0L }.take(MonoBrowseMetrics.HeroSlideCount / 2) + ranked)
            .ifEmpty {
                loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { movieDao.pagingAllDateAdded(scope.sourceIds) }
                    .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
            }
            .distinctBy { it.id }
            .take(MonoBrowseMetrics.HeroSlideCount)
        if (movieScope.value != scope) return
        _movieSlides.value = picked
        warmMovieArtwork(picked)
    }

    private suspend fun loadSeriesSlides(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) return
        val ranked = rankedSeries(scope, SLIDE_CANDIDATES)
        // The newest of the well-voted titles, then the highest rated; without any, just the newest.
        val picked = (ranked.sortedByDescending { it.addedAt ?: 0L }.take(MonoBrowseMetrics.HeroSlideCount / 2) + ranked)
            .ifEmpty {
                loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { seriesDao.pagingAllDateAdded(scope.sourceIds) }
                    .filterNot { it.categoryId != null && it.categoryId in scope.blockedCategoryIds }
            }
            .distinctBy { it.id }
            .take(MonoBrowseMetrics.HeroSlideCount)
        if (seriesScope.value != scope) return
        _seriesSlides.value = picked
        warmSeriesArtwork(picked)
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

internal fun <K, V> trimCache(
    map: Map<K, V>,
    maxEntries: Int = MonoBrowseMetrics.MaxCachedCategoryPreviews,
): Map<K, V> {
    if (map.size <= maxEntries) return map
    val dropCount = map.size - maxEntries
    val out = LinkedHashMap<K, V>(maxEntries)
    var skipped = 0
    for ((k, v) in map) {
        if (skipped < dropCount) skipped++ else out[k] = v
    }
    return out
}

/** Where focus returns after Details or the player closes over the 2-level Movies or Series browse. */
internal sealed interface MonoVodRestore {
    /** The hero's Play (expanded hero) takes the focus back. */
    data object Hero : MonoVodRestore

    /** A hub row: [rowKey] is a `HUB_ROW_*`/category-row key, [cardKey] the item id (or a marker). */
    data class Hub(val rowKey: String, val cardKey: Any?) : MonoVodRestore

    /** A Level 2 grid card, and where it was in the whole list ([index]) in case it is gone by then. */
    data class Grid(val cardId: Long, val index: Int) : MonoVodRestore
}

