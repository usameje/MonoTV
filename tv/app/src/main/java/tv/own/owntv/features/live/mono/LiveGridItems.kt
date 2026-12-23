package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.ItemSnapshotList
import androidx.paging.LoadState
import androidx.paging.PagingData
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveViewModel

/** The entries of the list [key], in [columns] columns: channels, and the [headings] between them. */
@Stable
internal class LiveRows(
    val key: LiveKey,
    val channels: LazyPagingItems<ChannelEntity>,
    val headings: Map<Long, ChannelHeading>,
    private val columns: Int,
) {
    val count: Int get() = channels.itemCount

    /** More may come: the first page is being read, or the pages read so far held nothing to show. */
    val loading: Boolean
        get() = channels.loadState.refresh is LoadState.Loading || (count == 0 && !channels.loadState.append.endOfPaginationReached)

    /** The ways through the grid, worked out again only when the list itself changes. */
    val steps: LiveGridSteps by derivedStateOf { LiveGridSteps(count, columns, headingRows(channels.itemSnapshotList)) }

    fun at(index: Int): ChannelEntity? = if (index in 0 until count) channels.peek(index) else null

    /** Has the row at [index] read, however far down it is. */
    fun read(index: Int) { if (count > 0) channels[index.coerceIn(0, count - 1)] }

    fun indexOf(channelId: Long): Int? = channels.itemSnapshotList.indexOfFirst { it?.id == channelId }.takeIf { it >= 0 }

    private fun headingRows(loaded: ItemSnapshotList<ChannelEntity>): IntArray {
        if (headings.isEmpty()) return NONE
        val found = ArrayList<Int>()
        loaded.items.forEachIndexed { i, channel -> if (channel.id in headings) found += loaded.placeholdersBefore + i }
        return found.toIntArray()
    }

    private companion object {
        val NONE = IntArray(0)
    }
}

/** The rows of the list [key]; none, and still loading, while the view model still holds another one's. */
@Composable
internal fun rememberLiveRows(liveVm: LiveViewModel, key: LiveKey, columns: Int): LiveRows {
    val listed by liveVm.list.collectAsStateWithLifecycle()
    val headings by liveVm.headings.collectAsStateWithLifecycle()
    val waiting = remember { emptyFlow<PagingData<ChannelEntity>>() }
    val channels = (if (listed.key == key) listed.pages else waiting).collectAsLazyPagingItems()
    return remember(key, channels, headings, columns) { LiveRows(key, channels, headings, columns) }
}

/** Focus wants into the list [key]. */
internal data class LiveEntry(val key: LiveKey, val target: GridTarget)

/** The grid on screen as [enterGrid] sees it. A list other than the [wanted] one still counts as loading. */
@Stable
internal class LiveGridPort(private val grid: LazyGridState, private val focusCard: (Int) -> Boolean, private val reopen: (LiveRows?, Int) -> Unit) : GridPort {
    /** The rows composed last. */
    var rows by mutableStateOf<LiveRows?>(null)
    var wanted: LiveKey? = null

    override fun state(index: Int): RowState {
        val rows = rows?.takeIf { it.key == wanted } ?: return RowState.LOADING
        return when {
            rows.count == 0 -> if (rows.loading) RowState.LOADING else RowState.EMPTY
            rows.at(index.coerceIn(0, rows.count - 1)) != null -> RowState.READY
            rows.loading -> RowState.LOADING
            else -> RowState.MISSING
        }
    }

    override fun reload(index: Int) = reopen(rows, index)

    override suspend fun awaitChange(index: Int, old: RowState) {
        snapshotFlow { state(index) }.first { it != old }
    }

    override fun indexOf(channelId: Long): Int? = rows?.indexOf(channelId)
    override fun nearest(index: Int): Int? = rows?.steps?.nearest(index)

    override suspend fun show(index: Int): Boolean {
        val reveal = rows?.steps?.revealOf(index) ?: index
        // The top row stays under the header, and a heading comes with its first row.
        if (!grid.showsWhole(reveal) || !grid.shows(index)) grid.scrollToItem(reveal)
        val placed = withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { grid.shows(index) }.first { it } }
        withFrameNanos { }
        return placed == true
    }

    override fun focus(index: Int): Boolean = focusCard(index)

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L
    }
}

internal fun LazyGridState.shows(index: Int): Boolean = layoutInfo.visibleItemsInfo.any { it.index == index }

/** The item is on screen and not cut at the top. */
internal fun LazyGridState.showsWhole(index: Int): Boolean =
    layoutInfo.visibleItemsInfo.any { it.index == index && it.offset.y >= 0 }
