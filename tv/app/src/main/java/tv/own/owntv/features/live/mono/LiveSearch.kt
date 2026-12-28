package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.nameKeyOf
import tv.own.owntv.core.live.LiveAsks
import tv.own.owntv.core.live.LiveFound
import tv.own.owntv.core.live.LiveFoundPages
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveSearchRows
import tv.own.owntv.core.live.channelsInOrder
import tv.own.owntv.features.live.LiveRailItem

/** What a search found is remembered and played under this key, as if it were a list. */
internal val LIVE_SEARCH: LiveKey = LiveKey.Custom("live-search")

private val SPACES = Regex("\\s+")

/**
 * The categories [query] finds, in the list's order: each of its words is in the shown name, or is one of the
 * label's. A locked category is found too; the built-in lists have pills of their own.
 */
internal fun matchingCategories(items: List<LiveRailItem>, query: String): List<LiveRailItem> {
    val words = nameKeyOf(query.trim()).split(SPACES).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return items.filter { item ->
        val label = item.label.takeIf { item.key is LiveKey.Folder || item.key is LiveKey.Custom } ?: return@filter false
        val name = nameKeyOf(label.name)
        val detail = label.detail?.let { nameKeyOf(it).split(SPACES) }.orEmpty()
        words.all { it in name || it in detail }
    }
}

/** All that a search found. The two parts come together, so nothing moves down under the focus. */
internal data class LiveAnswer(val categories: List<LiveRailItem>, val channels: LiveFound)

/** One search. Its cards stay read while the page is off screen, so the player and another tab come back to them. */
@OptIn(ExperimentalCoroutinesApi::class)
@Stable
internal class LiveResults(val query: String, private val dao: LiveRowDao, parent: CoroutineScope, startAt: () -> Int) {
    private data class Held(val ids: List<Long>, val cust: SectionCustomizations)

    private val scope = CoroutineScope(parent.coroutineContext + Job(parent.coroutineContext[Job]))
    private val held = MutableStateFlow<Held?>(null)

    /** Null until it was read once. */
    var answer by mutableStateOf<LiveAnswer?>(null)
        private set

    /** The lists that were locked when it was read. */
    private var locked: Set<LiveKey> = emptySet()

    val pages: Flow<PagingData<ChannelEntity>> = held.filterNotNull().flatMapLatest { (ids, cust) ->
        Pager(PagingConfig(pageSize = PAGE, prefetchDistance = PAGE / 2, initialLoadSize = PAGE), (startAt() - PAGE / 2).coerceAtLeast(0)) {
            LiveFoundPages(dao, ids, cust)
        }.flow
    }.cachedIn(scope)

    /** Reads what the search finds, and again when it changes. No channel of a locked category is in it, also while the PIN has it open. */
    suspend fun follow(asks: Flow<LiveAsks>, rail: Flow<List<LiveRailItem>>) {
        val reader = LiveSearchRows(dao)
        val channels = asks.filter { it.profileId >= 0 }.map { it.allClosed() }.distinctUntilChanged()
            .flatMapLatest { ask -> reader.of(ask, query).map { ask.cust to it } }
        val lists = rail.map { items -> matchingCategories(items, query) to lockedOf(items) }.distinctUntilChanged()
        combine(channels, lists, ::Pair).flowOn(Dispatchers.Default).collect { (found, categories) ->
            locked = categories.second
            // Before the answer: who sees the answer can zap through what is held.
            held.value = Held(found.second.ids, found.first)
            answer = LiveAnswer(categories.first, found.second)
        }
    }

    /** Whether a list was locked since this was read, so what stands here may be of it. */
    fun outdated(rail: List<LiveRailItem>): Boolean = answer != null && !locked.containsAll(lockedOf(rail))

    /** The channels around [channelId] in the results' order, for CH+ and CH- in the player. */
    suspend fun around(channelId: Long): List<ChannelEntity> {
        val (ids, cust) = held.value ?: return emptyList()
        val at = ids.indexOf(channelId).takeIf { it >= 0 } ?: return emptyList()
        return dao.channelsInOrder(ids.subList((at - ZAP_REACH).coerceAtLeast(0), (at + ZAP_REACH + 1).coerceAtMost(ids.size)), cust)
    }

    fun close() = scope.cancel()

    private fun lockedOf(items: List<LiveRailItem>): Set<LiveKey> = items.filter { it.locked }.mapTo(HashSet()) { it.key }

    private companion object {
        const val PAGE = 80
        const val ZAP_REACH = 100
    }
}

/** The search of the Live page. [startAt] tells the card used last, so changed results are read around it. */
@Stable
internal class LiveSearch(private val dao: LiveRowDao, private val scope: CoroutineScope, private val startAt: () -> Int) {
    /** Null while nothing is searched. */
    var results by mutableStateOf<LiveResults?>(null)
        private set
    val query: String get() = results?.query.orEmpty()

    fun start(query: String) {
        results?.close()
        results = LiveResults(query, dao, scope, startAt)
    }

    fun end() {
        results?.close()
        results = null
    }

    /** Back on the page: with a list locked meanwhile, nothing found before is shown. */
    fun check(rail: List<LiveRailItem>) { results?.let { if (it.outdated(rail)) start(it.query) } }

    suspend fun around(channelId: Long): List<ChannelEntity> = results?.around(channelId).orEmpty()
}
