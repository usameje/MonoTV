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
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.ProgressDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

/**
 * Shared Level 1 / Level 2 state & bounded lazy preview loader for Movies and Series in `MonoShell`.
 *
 * Guardrails:
 * - One-shot `PagingSource.load(Refresh(null, 20, false))` on `Dispatchers.IO` with bounded concurrency
 *   (`Semaphore(3)`) and zero retained `PagingSource` instances.
 * - Bounded LRU cache (max 40 categories) cleared immediately on profile/source/hidden/sealed changes.
 * - Strictly excludes hidden and PIN-locked/sealed categories from all Level 1 rows.
 * - Cache-only TMDB artwork and detail lookup for Hero slides and rows (zero bulk network calls);
 *   focused items may resolve over the network after the standard focus rest.
 */
internal class MonoVodHubViewModel(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val progressDao: ProgressDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
    private val metadata: MetadataRepository,
) : ViewModel() {

    private data class ScopeKey(
        val profileId: Long,
        val sourceIds: List<Long>,
        val blockedCategoryIds: Set<Long>,
    )

    private val previewGate = Semaphore(MonoBrowseMetrics.PreviewConcurrency)

    private val _movieLevel = MutableStateFlow<MonoBrowseLevel>(MonoBrowseLevel.Hub)
    val movieLevel: StateFlow<MonoBrowseLevel> = _movieLevel.asStateFlow()

    private val _seriesLevel = MutableStateFlow<MonoBrowseLevel>(MonoBrowseLevel.Hub)
    val seriesLevel: StateFlow<MonoBrowseLevel> = _seriesLevel.asStateFlow()

    var movieHubReturnRow: String? = null
    var movieHubReturnCard: Any? = null
    var seriesHubReturnRow: String? = null
    var seriesHubReturnCard: Any? = null

    fun openMovieGrid(key: LiveKey, rowKey: String?, cardKey: Any?) {
        movieHubReturnRow = rowKey
        movieHubReturnCard = cardKey
        _movieLevel.value = MonoBrowseLevel.Grid(key, rowKey, cardKey)
    }

    fun closeMovieGrid() {
        _movieLevel.value = MonoBrowseLevel.Hub
    }

    fun openSeriesGrid(key: LiveKey, rowKey: String?, cardKey: Any?) {
        seriesHubReturnRow = rowKey
        seriesHubReturnCard = cardKey
        _seriesLevel.value = MonoBrowseLevel.Grid(key, rowKey, cardKey)
    }

    fun closeSeriesGrid() {
        _seriesLevel.value = MonoBrowseLevel.Hub
    }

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

    /** Resume fraction (0..1) for the continue-watching row's 2:3 progress bars. */
    val movieContinueProgress: StateFlow<Map<Long, Float>> = movieScope
        .flatMapLatest { s ->
            if (s.profileId < 0) flowOf(emptyMap())
            else progressDao.observeMovieProgress(s.profileId).map { rows ->
                rows.filter { it.durationMs > 0 && it.positionMs > 0L &&
                    it.positionMs < (it.durationMs * 0.95f).toLong() }
                    .associate { it.itemId to it.positionMs.toFloat() / it.durationMs }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    val seriesContinueProgress: StateFlow<Map<Long, Float>> = seriesScope
        .flatMapLatest { s ->
            if (s.profileId < 0) flowOf(emptyMap())
            else progressDao.observeLatestEpisodeProgressPerSeries(s.profileId).map { rows ->
                rows.filter { it.durationMs > 0 && it.positionMs > 0L &&
                    it.positionMs < (it.durationMs * 0.95f).toLong() }
                    .associate { it.seriesId to it.positionMs.toFloat() / it.durationMs }
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    private val _movieContinue = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieContinue: StateFlow<List<MovieEntity>> = _movieContinue.asStateFlow()

    private val _movieTopRated = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieTopRated: StateFlow<List<MovieEntity>> = _movieTopRated.asStateFlow()

    private val _movieRecent = MutableStateFlow<List<MovieEntity>>(emptyList())
    val movieRecent: StateFlow<List<MovieEntity>> = _movieRecent.asStateFlow()

    private val _movieCatPreviews = MutableStateFlow<Map<Long, List<MovieEntity>>>(emptyMap())
    val movieCatPreviews: StateFlow<Map<Long, List<MovieEntity>>> = _movieCatPreviews.asStateFlow()
    private val movieLoadingCats = HashSet<Long>()

    private val _seriesContinue = MutableStateFlow<List<SeriesEntity>>(emptyList())
    val seriesContinue: StateFlow<List<SeriesEntity>> = _seriesContinue.asStateFlow()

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

    /** Where focus returns after Details or the player closes; it lives here, not in the screen, so it
     *  survives the shell swapping the detached details window over the browse screen. */
    private val _movieRestore = MutableStateFlow<MonoVodRestore?>(null)
    val movieRestore: StateFlow<MonoVodRestore?> = _movieRestore.asStateFlow()

    private val _seriesRestore = MutableStateFlow<MonoVodRestore?>(null)
    val seriesRestore: StateFlow<MonoVodRestore?> = _seriesRestore.asStateFlow()

    fun setMovieRestore(target: MonoVodRestore?) {
        _movieRestore.value = target
    }

    fun clearMovieRestore() {
        _movieRestore.value = null
    }

    fun setSeriesRestore(target: MonoVodRestore?) {
        _seriesRestore.value = target
    }

    fun clearSeriesRestore() {
        _seriesRestore.value = null
    }

    init {
        viewModelScope.launch {
            movieScope.collect { scope ->
                movieLoadingCats.clear()
                _movieCatPreviews.value = emptyMap()
                _movieArtwork.value = emptyMap()
                _movieSlides.value = emptyList()
                _movieTrailerKeys.value = emptyMap()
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
                    loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { movieDao.pagingByCategory(categoryId) }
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
                    loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { seriesDao.pagingByCategory(categoryId) }
                }
                if (seriesScope.value != scope) return@launch
                _seriesCatPreviews.update { trimCache(it + (categoryId to items)) }
                warmSeriesArtwork(items)
            } finally {
                seriesLoadingCats.remove(categoryId)
            }
        }
    }

    private suspend fun loadMovieHighlights(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) {
            _movieContinue.value = emptyList()
            _movieTopRated.value = emptyList()
            _movieRecent.value = emptyList()
            return
        }
        val blocked = scope.blockedCategoryIds
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val cont = withContext(Dispatchers.IO) {
            movieDao.recentlyWatchedSnapshot(scope.profileId, scope.sourceIds, limit)
                .filterNot { it.categoryId != null && it.categoryId in blocked }
        }
        val top = loadOneShotPage(limit * 2) { movieDao.pagingAllRating(scope.sourceIds) }
            .filter { m -> (m.categoryId == null || m.categoryId !in blocked) && monoValidRating(m.effectiveRatingX10, m.rating) != null }
            .take(limit)
        val recent = loadOneShotPage(limit * 2) { movieDao.pagingAllDateAdded(scope.sourceIds) }
            .filterNot { it.categoryId != null && it.categoryId in blocked }
            .take(limit)
        if (movieScope.value != scope) return
        _movieContinue.value = cont
        _movieTopRated.value = top
        _movieRecent.value = recent
        warmMovieArtwork((top.take(10) + recent.take(10) + cont.take(10)).distinctBy { it.id })
    }

    private suspend fun loadSeriesHighlights(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) {
            _seriesContinue.value = emptyList()
            _seriesTopRated.value = emptyList()
            _seriesRecent.value = emptyList()
            return
        }
        val blocked = scope.blockedCategoryIds
        val limit = MonoBrowseMetrics.RowPreviewLimit
        val cont = withContext(Dispatchers.IO) {
            seriesDao.recentlyWatchedSnapshot(scope.profileId, scope.sourceIds, limit)
                .filterNot { it.categoryId != null && it.categoryId in blocked }
        }
        val top = loadOneShotPage(limit * 2) { seriesDao.pagingAllRating(scope.sourceIds) }
            .filter { s -> (s.categoryId == null || s.categoryId !in blocked) && monoValidRating(s.effectiveRatingX10, s.rating) != null }
            .take(limit)
        val recent = loadOneShotPage(limit * 2) { seriesDao.pagingAllDateAdded(scope.sourceIds) }
            .filterNot { it.categoryId != null && it.categoryId in blocked }
            .take(limit)
        if (seriesScope.value != scope) return
        _seriesContinue.value = cont
        _seriesTopRated.value = top
        _seriesRecent.value = recent
        warmSeriesArtwork((top.take(10) + recent.take(10) + cont.take(10)).distinctBy { it.id })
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

    /**
     * Level 1 hero slides: the most-rated + recently-added standouts, clean titles, every one with a
     * valid `0 < rating <= 10.0`. Cache-only: no TMDB network here, ever.
     */
    private suspend fun loadMovieSlides(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) return
        val blocked = scope.blockedCategoryIds
        val candidates = withContext(Dispatchers.IO) {
            (loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { movieDao.pagingAllRating(scope.sourceIds) } +
                loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { movieDao.pagingAllDateAdded(scope.sourceIds) })
                .filterNot { it.categoryId != null && it.categoryId in blocked }
                .distinctBy { it.id }
        }
        val picked = candidates
            .filter { monoValidRating(it.effectiveRatingX10, it.rating) != null }
            .take(MonoBrowseMetrics.HeroSlideCount)
        if (movieScope.value != scope) return
        _movieSlides.value = picked
        warmMovieArtwork(picked)
    }

    private suspend fun loadSeriesSlides(scope: ScopeKey) {
        if (scope.profileId < 0 || scope.sourceIds.isEmpty()) return
        val blocked = scope.blockedCategoryIds
        val candidates = withContext(Dispatchers.IO) {
            (loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { seriesDao.pagingAllRating(scope.sourceIds) } +
                loadOneShotPage(MonoBrowseMetrics.RowPreviewLimit) { seriesDao.pagingAllDateAdded(scope.sourceIds) })
                .filterNot { it.categoryId != null && it.categoryId in blocked }
                .distinctBy { it.id }
        }
        val picked = candidates
            .filter { monoValidRating(it.effectiveRatingX10, it.rating) != null }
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

    /** A Level 2 grid card. */
    data class Grid(val cardId: Long) : MonoVodRestore
}

