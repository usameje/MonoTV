package tv.own.owntv.core.live

import androidx.paging.PagingSource
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.dao.CustomMember
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity

/** One row of the Live page's Home: the first channels of the list [key], which of their names are [equal], and whether the list has [more] than these. */
data class LiveHomeRow(val key: LiveKey, val channels: List<ChannelEntity>, val equal: Map<Long, EqualName> = emptyMap(), val more: Boolean = false)

/**
 * Reads the rows of the Live page's Home: Favourites, Recently watched, the first favourite categories, then the
 * categories watched most, so that with favourites the page is no longer than without. Each row
 * reads only the first channels of its list, with the query of that list itself ([open]).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveHomeRows(private val dao: LiveRowDao, private val open: (LiveListAsk) -> PagingSource<Int, ChannelEntity>) {

    /** The rows, all at once, and again when one changes. [lists] are the lists there are, without locked categories; [favourites] the favourite categories among them, in their order. */
    fun of(asks: LiveAsks, lists: List<LiveKey>, nowMs: Long, favourites: List<LiveKey> = emptyList()): Flow<List<LiveHomeRow>> {
        val first = favourites.take(MOST_FAVOURITES)
        val since = nowMs - WATCHED_WITHIN_MS
        val watched = dao.watchedSince(asks.profileId, asks.sourceIds.ifEmpty { listOf(-1L) }, since)
        return combine(watched, dao.watchedInCustom(asks.profileId, since)) { rows, members ->
            listOf(LiveKey.Favorites, LiveKey.History).filter { it in lists } + first +
                mostWatched(asks, lists - first.toSet(), rows, members).take(MOST_CATEGORIES - first.size)
        }.distinctUntilChanged().flatMapLatest { keys ->
            if (keys.isEmpty()) flowOf(emptyList())
            else combine(keys.map { row(asks.of(it)) }) { rows -> rows.filter { it.channels.isNotEmpty() } }
        }.distinctUntilChanged().flowOn(Dispatchers.Default)
    }

    private fun row(ask: LiveListAsk): Flow<LiveHomeRow> = flow {
        while (true) {
            val source = open(ask)
            val changed = CompletableDeferred<Unit>()
            source.registerInvalidatedCallback { changed.complete(Unit) }
            val row = read(source, ask)
            // Null: the list changed while it was read, so its answer would be half old.
            if (row != null) {
                emit(row)
                changed.await()
            }
            delay(REST_MS)
        }
    }.distinctUntilChanged()

    /** The first [ROW_SIZE] channels the list shows, and one more read to know whether there are more; null when the list changed meanwhile. */
    private suspend fun read(source: PagingSource<Int, ChannelEntity>, ask: LiveListAsk): LiveHomeRow? {
        val found = ArrayList<ChannelEntity>(ROW_SIZE + 1)
        var seen = 0
        var next: Int? = null
        do {
            // Nearly always the first block is enough; past hidden channels the blocks grow.
            val size = if (seen == 0) ROW_SIZE + 1 else BLOCK
            val params: PagingSource.LoadParams<Int> = next?.let { PagingSource.LoadParams.Append(it, size, false) } ?: PagingSource.LoadParams.Refresh(null, size, false)
            val page = when (val result = source.load(params)) {
                is PagingSource.LoadResult.Page -> result
                is PagingSource.LoadResult.Invalid -> return null
                is PagingSource.LoadResult.Error -> throw result.throwable
            }
            page.data.filterTo(found) { ask.shows(it) }
            seen += page.data.size
            next = page.nextKey
        } while (found.size <= ROW_SIZE && next != null && seen < MOST_READ)
        val channels = found.take(ROW_SIZE).map(ask.cust::renamed)
        // What was not searched to its end counts as more: See all is then the way to the rest.
        return LiveHomeRow(ask.key, channels, EqualNames.ofChannels(channels, ask.cust.itemNames), more = found.size > ROW_SIZE || next != null)
    }

    companion object {
        const val ROW_SIZE = 20
        const val MOST_CATEGORIES = 4

        /** Of [MOST_CATEGORIES], how many can be favourites. */
        const val MOST_FAVOURITES = 3
        const val LEAST_WATCHED = 2
        const val WATCHED_WITHIN_MS = 30L * 24 * 60 * 60 * 1000
        private const val BLOCK = 100

        /** A list whose first channels are all hidden is not searched to its end. */
        private const val MOST_READ = 2_000

        /** A sync changes a list many times in a row. */
        private const val REST_MS = 1_000L

        /** The categories of [lists] with enough channels [watched] (the last one first), the most watched first; equal ones by the last watched. */
        internal fun mostWatched(asks: LiveAsks, lists: List<LiveKey>, watched: List<LiveRow>, members: List<CustomMember>): List<LiveKey> {
            val custom = members.groupBy({ it.itemId }, { LiveKey.Custom(it.contextKey) })
            val counts = LinkedHashMap<LiveKey, Int>()
            val shown = HashMap<LiveKey, LiveListAsk>()
            for (row in watched) {
                if (row.id in asks.headings) continue
                val keys = listOfNotNull(row.categoryId?.let(LiveKey::Folder)) + custom[row.id].orEmpty()
                for (key in keys) if (shown.getOrPut(key) { asks.of(key) }.shows(row)) counts[key] = (counts[key] ?: 0) + 1
            }
            val there = lists.toSet()
            return counts.entries.filter { it.key in there && it.value >= LEAST_WATCHED }.sortedByDescending { it.value }.take(MOST_CATEGORIES).map { it.key }
        }
    }
}

/** Whether the list shows [channel]; its headings are no channels. */
private fun LiveListAsk.shows(channel: ChannelEntity): Boolean =
    channel.id !in headings && isChannelVisible(channel, cust, hiddenCats, key) &&
        (contextKey == null || cust.movedFromOrigin[CustomizeKeys.channel(channel)] != contextKey)
