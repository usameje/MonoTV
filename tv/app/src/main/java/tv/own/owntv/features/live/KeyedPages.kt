package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.LoadStates
import androidx.paging.PagingData
import androidx.paging.cachedIn
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.transformLatest
import tv.own.owntv.core.live.LiveKey

/** The list of one category, together with the category it belongs to. */
class KeyedPages<T : Any>(val key: LiveKey?, val pages: Flow<PagingData<T>>)

/** Which category is chosen, and whether it is closed behind the PIN. Another [visit] reads the same list afresh. */
data class ShownCategory(val key: LiveKey, val sealed: Boolean, val visit: Int = 0)

/**
 * The list of the category chosen now. Paging keeps the old rows on screen until the new ones are read, so
 * each choice gets a list of its own: the rows of the category just left are never shown under another
 * one's name, and a closed category has none and reads none. Refreshes inside one choice keep their rows.
 */
@OptIn(ExperimentalCoroutinesApi::class)
fun <T : Any> Flow<ShownCategory>.keyedPages(scope: CoroutineScope, pagesOf: (LiveKey) -> Flow<PagingData<T>>): StateFlow<KeyedPages<T>> =
    distinctUntilChanged().transformLatest<ShownCategory, KeyedPages<T>> { shown ->
        if (shown.sealed) emit(KeyedPages(shown.key, flowOf(PagingData.empty(NOTHING_TO_LOAD))))
        else coroutineScope {
            emit(KeyedPages(shown.key, pagesOf(shown.key).cachedIn(this)))
            awaitCancellation()
        }
    }.stateIn(scope, SharingStarted.Eagerly, KeyedPages(null, emptyFlow()))

private val NOTHING_TO_LOAD = LoadState.NotLoading(endOfPaginationReached = true).let { LoadStates(it, it, it) }

/** The rows of [key]; none, and still loading, while this still holds another category's. */
@Composable
fun <T : Any> StateFlow<KeyedPages<T>>.collectRowsOf(key: LiveKey): LazyPagingItems<T> {
    val listed by collectAsStateWithLifecycle()
    val waiting = remember { emptyFlow<PagingData<T>>() }
    return (if (listed.key == key) listed.pages else waiting).collectAsLazyPagingItems()
}

/** Whether going from [old] to [new] in this list leaves a locked category or meets a closed one. */
internal fun List<LiveRailItem>.lockBetween(old: LiveKey, new: LiveKey): Boolean =
    old != new && any { (it.key == old && it.locked) || (it.key == new && it.sealed) }

/** The most rows of a Live list kept in memory. */
internal const val LIST_MAX_ROWS = 2_000

/** How a list's first page is read: from row [key] (null: the top) and [size] rows. */
internal data class ListStart(val key: Int?, val size: Int)

/**
 * The first page of a list entered at row [at]. Everything above it is read with it when that is not too much,
 * so headings and hidden channels up there are known and no card changes its column later.
 */
internal fun listStart(at: Int): ListStart = when {
    at <= 0 -> ListStart(null, FIRST_ROWS)
    at + FIRST_ROWS <= MAX_FROM_TOP -> ListStart(null, at + FIRST_ROWS)
    else -> ListStart(at - FIRST_ROWS / 2, FIRST_ROWS)
}

private const val FIRST_ROWS = 120
private const val MAX_FROM_TOP = 1_500
