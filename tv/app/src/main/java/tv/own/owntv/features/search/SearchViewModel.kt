@file:OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)

package tv.own.owntv.features.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.categorylock.onProfileSwitch
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.ChannelHeadingIndex

private const val SEARCH_DEBOUNCE_MS = 300L
private const val MIN_QUERY_LENGTH = 2
private const val POSTER_CACHE_LIMIT = 120
private const val META_CACHE_LIMIT = 60
private const val FLOW_KEEP_ALIVE_MS = 30_000L

/**
 * Cross-section search over a profile's channels, movies, series, and live guide programmes.
 *
 * Searching itself lives in `core/` [SearchReader] (FTS, hidden categories/items, kids filter,
 * Customize renames). What stays here is debounce, loading state, instant return-from-details
 * caching, recents, active kind filters, and lazy TMDB poster/metadata enrichment.
 */
class SearchViewModel(
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    @Suppress("unused") private val categoryDao: CategoryDao,
    private val settings: SettingsRepository,
    private val searchReader: SearchReader,
    private val metadata: MetadataRepository,
    private val headingIndex: ChannelHeadingIndex,
) : ViewModel() {

    private data class CachedQueryResults(
        val sources: ActiveProfileSources,
        val query: String,
        val hiddenGuides: Set<Long>,
        val results: SearchResults,
    )

    private data class CachedCuratedResults(
        val sources: ActiveProfileSources,
        val intent: SearchIntent,
        val results: SearchResults,
    )

    private val ctx: StateFlow<ActiveProfileSources> = activeProfileSources(settings, sourceDao)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ActiveProfileSources(-1L, emptyList()))

    private val headings: StateFlow<Map<Long, ChannelHeading>> = ctx
        .flatMapLatest { headingIndex.observe(it.profileId, it.liveSourceIds) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _intent = MutableStateFlow<SearchIntent?>(null)
    val intent: StateFlow<SearchIntent?> = _intent.asStateFlow()

    private val _isSearching = MutableStateFlow(false)
    val isSearching: StateFlow<Boolean> = _isSearching.asStateFlow()

    private val _isLoadingCurated = MutableStateFlow(false)
    val isLoadingCurated: StateFlow<Boolean> = _isLoadingCurated.asStateFlow()

    private var cachedQuery: CachedQueryResults? = null
    private var cachedCurated: CachedCuratedResults? = null

    val results: StateFlow<SearchResults> = combine(
        _query.map { it.trim() }.distinctUntilChanged(),
        ctx,
        searchReader.hiddenGuides,
        ::Triple,
    )
        .transformLatest { (q, sources, hidden) ->
            if (q.length < MIN_QUERY_LENGTH) {
                cachedQuery = null
                _isSearching.value = false
                emit(SearchResults())
                return@transformLatest
            }
            val hit = cachedQuery?.takeIf { it.sources == sources && it.query == q && it.hiddenGuides == hidden }
            if (hit != null) {
                _isSearching.value = false
                emit(hit.results)
                return@transformLatest
            }
            _isSearching.value = true
            delay(SEARCH_DEBOUNCE_MS)
            val found = search(q, sources)
            cachedQuery = CachedQueryResults(sources, q, hidden, found)
            emit(found)
            _isSearching.value = false
        }
        // A playlist's divider rows are no channels to find.
        .combine(headings) { found, h -> if (h.isEmpty()) found else found.copy(channels = found.channels.filterNot { it.channel.id in h }) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), SearchResults())

    val recentSearches: StateFlow<List<String>> = settings.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyList())

    val curatedResults: StateFlow<SearchResults> = combine(_intent, ctx) { i, c -> i to c }
        .transformLatest { (i, c) ->
            if (i == null || c.profileId < 0L) {
                cachedCurated = null
                _isLoadingCurated.value = false
                emit(SearchResults())
                return@transformLatest
            }
            val hit = cachedCurated?.takeIf { it.sources == c && it.intent == i }
            if (hit != null) {
                _isLoadingCurated.value = false
                emit(hit.results)
                return@transformLatest
            }
            _isLoadingCurated.value = true
            val found = searchReader.curated(c.profileId, c, i)
            cachedCurated = CachedCuratedResults(c, i, found)
            emit(found)
            _isLoadingCurated.value = false
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), SearchResults())

    private val _kinds = MutableStateFlow<Set<SearchKind>>(emptySet())
    val kinds: StateFlow<Set<SearchKind>> = _kinds.asStateFlow()

    /** Key of the last opened result (`c12`, `m34`, `s56`, `p78-9`) for focus restore on Back. */
    var lastFocusKey: String? = null

    val metadataMode: StateFlow<MetadataMode> = settings.metadataMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), MetadataMode.TMDB_ONLY)

    val cachedMoviePosters: StateFlow<Map<Long, String>> = combine(results, curatedResults) { a, b ->
        (a.movies + b.movies).distinctBy { it.id }.take(POSTER_CACHE_LIMIT)
    }
        .distinctUntilChanged { old, new -> old.map { it.id } == new.map { it.id } }
        .mapLatest { movies -> if (movies.isEmpty()) emptyMap() else metadata.cachedMoviePosters(movies) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    val cachedSeriesPosters: StateFlow<Map<Long, String>> = combine(results, curatedResults) { a, b ->
        (a.series + b.series).distinctBy { it.id }.take(POSTER_CACHE_LIMIT)
    }
        .distinctUntilChanged { old, new -> old.map { it.id } == new.map { it.id } }
        .mapLatest { series -> if (series.isEmpty()) emptyMap() else metadata.cachedSeriesPosters(series) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    private val catalogLocalImdbRatings: StateFlow<Map<String, Double>> = combine(results, curatedResults) { a, b ->
        ((a.movies + b.movies).distinctBy { it.id } to (a.series + b.series).distinctBy { it.id })
    }
        .distinctUntilChanged { old, new ->
            old.first.map { it.id } == new.first.map { it.id } && old.second.map { it.id } == new.second.map { it.id }
        }
        .flatMapLatest { (movies, series) -> observeCatalogLocalImdbRatings(movies, series) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    private val focusedLocalImdbRatings = MutableStateFlow<Map<String, Double>>(emptyMap())
    val localImdbRatings: StateFlow<Map<String, Double>> = combine(
        catalogLocalImdbRatings,
        focusedLocalImdbRatings,
    ) { catalog, focused -> catalog + focused }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    private val focusedLookup = tv.own.owntv.features.vod.mono.FocusedLookup()
    private val _focusedVod = MutableStateFlow<Any?>(null)
    private val _resolvedVodMeta = MutableStateFlow<Map<String, MetadataCacheEntity>>(emptyMap())
    val resolvedVodMeta: StateFlow<Map<String, MetadataCacheEntity>> = _resolvedVodMeta.asStateFlow()

    init {
        viewModelScope.onProfileSwitch(settings.activeProfileId) {
            setQuery("")
            setIntent(null)
            _kinds.value = emptySet()
            lastFocusKey = null
        }
        viewModelScope.launch {
            _focusedVod.collectLatest { item ->
                val key = vodFocusKey(item) ?: return@collectLatest
                if (key in _resolvedVodMeta.value) {
                    observeFocusedLocalRating(key, item)
                    return@collectLatest
                }
                focusedLookup.beforeStored()
                val cache = storedVodMetadata(item) ?: run {
                    focusedLookup.beforeNetwork()
                    resolveVodMetadata(item)
                }
                if (cache != null) {
                    _resolvedVodMeta.update { current ->
                        val next = if (current.size >= META_CACHE_LIMIT) {
                            current.entries.drop(1).associate { it.key to it.value }
                        } else {
                            current
                        }
                        next + (key to cache)
                    }
                }
                observeFocusedLocalRating(key, item)
            }
        }
    }

    private fun observeCatalogLocalImdbRatings(
        movies: List<MovieEntity>,
        series: List<SeriesEntity>,
    ): kotlinx.coroutines.flow.Flow<Map<String, Double>> {
        val keysByStream = mutableListOf<Map<String, String>>()
        val queries = mutableListOf<kotlinx.coroutines.flow.Flow<Map<String, Double>>>()
        movies.groupBy { it.sourceId }.forEach { (sourceId, items) ->
            val ids = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it)) to "m${it.id}"
            }
            val aliases = items.associate {
                MetadataRepository.movieLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it))
            }
            keysByStream += ids
            queries += metadata.localImdbRatingsFlow(sourceId, tv.own.owntv.core.model.MediaType.MOVIE.name, ids.keys.toList(), aliases)
        }
        series.groupBy { it.sourceId }.forEach { (sourceId, items) ->
            val ids = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it)) to "s${it.id}"
            }
            val aliases = items.associate {
                MetadataRepository.seriesLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it))
            }
            keysByStream += ids
            queries += metadata.localImdbRatingsFlow(sourceId, tv.own.owntv.core.model.MediaType.SERIES.name, ids.keys.toList(), aliases)
        }
        if (queries.isEmpty()) return flowOf(emptyMap())
        return combine(queries) { ratingsByQuery ->
            buildMap {
                ratingsByQuery.forEachIndexed { index, ratings ->
                    keysByStream[index].forEach { (streamId, key) ->
                        ratings[streamId]?.let { put(key, it) }
                    }
                }
            }
        }
    }

    private suspend fun observeFocusedLocalRating(key: String, item: Any?) {
        val query = when (item) {
            is MovieEntity -> Triple(
                item.sourceId,
                tv.own.owntv.core.model.MediaType.MOVIE.name,
                (item.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(item)) to MetadataRepository.movieLocalKey(item),
            )
            is SeriesEntity -> Triple(
                item.sourceId,
                tv.own.owntv.core.model.MediaType.SERIES.name,
                (item.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(item)) to MetadataRepository.seriesLocalKey(item),
            )
            else -> null
        } ?: return
        metadata.localImdbRatingsFlow(
            query.first,
            query.second,
            listOf(query.third.first),
            mapOf(query.third.second to query.third.first),
        ).collect { ratings ->
            focusedLocalImdbRatings.update { current ->
                val rating = ratings[query.third.first]
                if (rating == null) current - key else current + (key to rating)
            }
        }
    }

    fun setQuery(q: String) {
        if (q.trim() != _query.value.trim()) {
            lastFocusKey = null
            _resolvedVodMeta.value = emptyMap()
        }
        _query.value = q
        if (q.isNotBlank()) _intent.value = null
    }

    fun setIntent(i: SearchIntent?) {
        if (i != _intent.value) {
            lastFocusKey = null
            _resolvedVodMeta.value = emptyMap()
        }
        _intent.value = i
        if (i != null) _query.value = ""
    }

    fun clearRecentSearches() {
        viewModelScope.launch { settings.clearRecentSearches() }
    }

    fun rememberCurrentQuery() {
        viewModelScope.launch { settings.addRecentSearch(_query.value) }
    }

    fun toggleKind(k: SearchKind) {
        _kinds.value = if (k in _kinds.value) _kinds.value - k else _kinds.value + k
    }

    fun showOnly(k: SearchKind) {
        _kinds.value = setOf(k)
    }

    fun clearKinds() {
        _kinds.value = emptySet()
    }

    fun focusVod(item: Any?) {
        _focusedVod.value = item
    }

    private suspend fun search(q: String, sources: ActiveProfileSources): SearchResults {
        val pid = currentProfileId() ?: return SearchResults()
        return searchReader.search(pid, sources, q)
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }

    /** From this device only; null when TMDB would have to be asked. */
    private suspend fun storedVodMetadata(item: Any?): MetadataCacheEntity? = runCatching {
        when (item) {
            is MovieEntity -> metadata.storedDetails(item)
            is SeriesEntity -> metadata.storedDetails(item)
            else -> null
        }
    }.getOrNull()

    private suspend fun resolveVodMetadata(item: Any?): MetadataCacheEntity? = runCatching {
        when (item) {
            is MovieEntity -> metadata.resolveMovie(item)
            is SeriesEntity -> metadata.resolveSeries(item)
            else -> null
        }
    }.getOrNull()

    private fun vodFocusKey(item: Any?): String? = when (item) {
        is MovieEntity -> "m${item.id}"
        is SeriesEntity -> "s${item.id}"
        else -> null
    }
}
