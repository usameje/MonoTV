package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.paging.LoadState
import kotlinx.coroutines.flow.collectLatest

/** Focus left the grid: on purpose when the focused card [isThere], else because the card itself left. */
internal fun MonoGridFocus.onGridLeft(isThere: (Long) -> Boolean) {
    if (card?.let { isThere(it.cardId) } == true) card = null
}

/** Keeps focus on the focused card while the list changes under it (hidden, moved, taken off My List). */
@Composable
internal fun <T : Any> FollowFocusedCard(ui: MonoGridUi<T>, cards: MonoCardTraits<T>, focus: MonoGridFocus) {
    val items = ui.items
    LaunchedEffect(items, ui.gridState) {
        snapshotFlow { items.itemSnapshotList to (items.loadState.refresh is LoadState.Loading) }.collectLatest { (list, loading) ->
            val card = focus.card
            if (card == null || loading) return@collectLatest
            if (list.isEmpty()) {
                focus.card = null
                focus.toToolbar()
                return@collectLatest
            }
            val at = list.items.indexOfFirst { cards.id(it) == card.cardId }
            if (at < 0) {
                focus.lost = card
                return@collectLatest
            }
            val now = card.copy(index = list.placeholdersBefore + at)
            if (now == card) return@collectLatest
            focus.card = now
            // The grid lays the new order out first.
            repeat(2) { withFrameNanos { } }
            if (!ui.gridState.shows(now.index)) focus.lost = now
        }
    }
}

private fun LazyGridState.shows(index: Int): Boolean = layoutInfo.run {
    visibleItemsInfo.any { it.index == index && it.offset.y >= viewportStartOffset && it.offset.y + it.size.height <= viewportEndOffset }
}
