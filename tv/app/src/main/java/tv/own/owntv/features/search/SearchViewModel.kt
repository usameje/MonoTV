@file:OptIn(ExperimentalCoroutinesApi::class)

package tv.own.owntv.features.search

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import kotlinx.coroutines.launch
import tv.own.owntv.core.categorylock.onProfileSwitch
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchReader
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.ChannelHeadingIndex
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.ActiveProfileSources
import tv.own.owntv.core.repository.activeProfileSources
import tv.own.owntv.core.settings.SettingsRepository

private const val SEARCH_DEBOUNCE_MS = 300L
private const val FLOW_KEEP_ALIVE_MS = 30_000L

/**
 * The typed text, what it finds in the profile's channels, movies, series and guide, and the kind on show.
 *
 * Searching itself lives in `core/` [SearchReader] (FTS, hidden categories/items, kids filter, Customize
 * renames). What stays here is the wait while someone types and the results that are there again after Details.
 */
class SearchViewModel(
    private val profileDao: ProfileDao,
    sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val searchReader: SearchReader,
    private val customize: CustomizationStore,
    headingIndex: ChannelHeadingIndex,
) : ViewModel() {

    /** Everything but the text that decides what is found: a change of it searches again. */
    private data class Scope(val sources: ActiveProfileSources, val hiddenGuides: Set<Long>, val edits: List<SectionCustomizations>)

    private class Kept(val scope: Scope, val found: FoundResults)

    private val sources: StateFlow<ActiveProfileSources> = activeProfileSources(settings, sourceDao)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.Eagerly, ActiveProfileSources(-1L, emptyList()))

    private val scope: Flow<Scope> = sources.flatMapLatest { active ->
        // A title hidden or renamed from its own menu here is gone, or has its new name, at once.
        val edits = combine(listOf(MediaType.LIVE, MediaType.MOVIE, MediaType.SERIES).map { customize.observeVisible(active.profileId, it) }) { it.toList() }
        combine(searchReader.hiddenGuides, edits) { hidden, now -> Scope(active, hidden, now) }
    }.distinctUntilChanged()

    private val headings: StateFlow<Map<Long, ChannelHeading>> = sources
        .flatMapLatest { headingIndex.observe(it.profileId, it.liveSourceIds) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), emptyMap())

    private val _query = MutableStateFlow("")
    val query: StateFlow<String> = _query.asStateFlow()

    private val _kind = MutableStateFlow<SearchKind?>(null)
    val kind: StateFlow<SearchKind?> = _kind.asStateFlow()

    private var kept: Kept? = null

    /** Null until there is an answer to a text long enough to search for. */
    internal val found: StateFlow<FoundResults?> = combine(_query.map { it.trim() }.distinctUntilChanged(), scope, ::Pair)
        .transformLatest { (query, scope) ->
            if (query.length < MIN_QUERY_LENGTH) {
                kept = null
                emit(null)
                return@transformLatest
            }
            val last = kept
            if (last?.found?.query == query && last.scope == scope) {
                emit(last.found)
                return@transformLatest
            }
            if (last?.found?.query != query) delay(SEARCH_DEBOUNCE_MS)
            val found = FoundResults(query, search(query, scope.sources))
            kept = Kept(scope, found)
            emit(found)
        }
        // A playlist's divider rows are no channels to find.
        .combine(headings) { found, dividers -> found?.without(dividers) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), null)

    /** Null until it was read. */
    val recentSearches: StateFlow<List<String>?> = settings.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(FLOW_KEEP_ALIVE_MS), null)

    /** The card last opened, for the way back to it; whoever moves focus there takes it. */
    private var openedKey: String? = null

    init {
        viewModelScope.onProfileSwitch(settings.activeProfileId) { setQuery("") }
    }

    /** Emptying the text starts the page over. */
    fun setQuery(text: String) {
        if (text.isBlank()) _kind.value = null
        if (text.isBlank() || text.trim() != _query.value.trim()) openedKey = null
        _query.value = text
    }

    fun setKind(kind: SearchKind?) {
        _kind.value = kind
    }

    /** Card [key] is opened: its search is worth keeping. */
    fun onOpened(key: String) {
        openedKey = key
        viewModelScope.launch { settings.addRecentSearch(_query.value) }
    }

    fun takeOpenedKey(): String? = openedKey.also { openedKey = null }

    fun clearRecentSearches() {
        viewModelScope.launch { settings.clearRecentSearches() }
    }

    private suspend fun search(query: String, sources: ActiveProfileSources): SearchResults {
        val preferred = settings.activeProfileId.first()
        val profile = (if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null) ?: return SearchResults()
        return searchReader.search(profile, sources, query)
    }

    private fun FoundResults.without(dividers: Map<Long, ChannelHeading>): FoundResults =
        if (dividers.isEmpty()) this
        else copy(results = results.copy(channels = results.channels.filterNot { it.channel.id in dividers }))
}
