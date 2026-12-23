package tv.own.owntv.core.live

import androidx.paging.PagingSource
import androidx.paging.PagingState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.LiveRow
import tv.own.owntv.core.database.dao.LiveRowDao
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.nameKeyOf

/** What a search found: the channels in their order, and which of their names are [equal]. */
data class LiveFound(val ids: List<Long>, val equal: Map<Long, EqualName> = emptyMap())

/** The search of the Live page: over all channels the profile may see, by the provider's name and by the user's own. */
class LiveSearchRows(private val dao: LiveRowDao) {

    /** What [query] finds, and again when the channels change. Those the user gave a matching name come first. */
    fun of(asks: LiveAsks, query: String): Flow<LiveFound> = flow {
        val ask = asks.of(LiveKey.All, query.trim())
        dao.rows(ask).conflate().collect { rows ->
            val found = (renamed(ask) + rows).distinctBy { it.id }.filter { it.id !in ask.headings && ask.shows(it) }
            emit(LiveFound(found.map { it.id }, EqualNames.of(ask, found)))
            delay(REST_MS)
        }
    }.distinctUntilChanged().flowOn(Dispatchers.Default)

    /** The channels whose name by the user has the searched text in it, by that name. */
    private suspend fun renamed(ask: LiveListAsk): List<LiveRow> {
        val text = nameKeyOf(ask.query)
        val names = ask.cust.itemNames.mapValues { nameKeyOf(it.value) }.filterValues { text in it }
        val parts = names.keys.groupBy({ it.substringBefore(':').toLongOrNull() }, { it.substringAfter(':') })
        return ask.sourceIds.flatMap { source -> parts[source].orEmpty().chunked(CHUNK).flatMap { dao.byKey(source, it) } }
            .sortedBy { names[it.key] }
    }

    private companion object {
        /** Every name is asked for twice in one query, inside SQLite's variable limit. */
        const val CHUNK = 400

        /** A sync changes the list many times in a row. */
        const val REST_MS = 1_000L
    }
}

/** The channels [ids] in that order, read in blocks, under the names the user gave them. */
class LiveFoundPages(private val dao: LiveRowDao, private val ids: List<Long>, private val cust: SectionCustomizations) : PagingSource<Int, ChannelEntity>() {

    override fun getRefreshKey(state: PagingState<Int, ChannelEntity>): Int? =
        state.anchorPosition?.let { (it - state.config.initialLoadSize / 2).coerceAtLeast(0) }

    override suspend fun load(params: LoadParams<Int>): LoadResult<Int, ChannelEntity> {
        val key = params.key ?: 0
        val from = (if (params is LoadParams.Prepend) key - params.loadSize else key).coerceIn(0, ids.size)
        val to = (if (params is LoadParams.Prepend) key else from + params.loadSize).coerceIn(from, ids.size)
        return LoadResult.Page(
            data = dao.channelsInOrder(ids.subList(from, to), cust),
            prevKey = from.takeIf { it > 0 },
            nextKey = to.takeIf { it < ids.size },
            itemsBefore = from,
            itemsAfter = ids.size - to,
        )
    }
}

/** The whole channels of [ids] in that order, under the names the user gave them. Ask for a screenful. */
suspend fun LiveRowDao.channelsInOrder(ids: List<Long>, cust: SectionCustomizations): List<ChannelEntity> {
    if (ids.isEmpty()) return emptyList()
    val read = channels(ids).associateBy { it.id }
    return ids.mapNotNull(read::get).map(cust::renamed)
}
