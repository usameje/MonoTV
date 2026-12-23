package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlin.math.abs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Where focus is in the row of categories a search found. */
@Stable
internal class LiveChipFocus(private val scope: CoroutineScope) {
    val list = LazyListState()
    private val chips = HashMap<Int, FocusRequester>()
    private var step: Job? = null

    /** The chip a step is on its way to; a held key goes on from there. */
    private var pending: Int? = null

    /** How many there are; none while no search is on show. */
    var count = 0

    /** The chip focus is on, or was on last. */
    var at = 0

    fun requester(index: Int): FocusRequester = chips.getOrPut(index) { FocusRequester() }

    /** To the chip used last; false without any. */
    fun enter(): Boolean = go(at.coerceIn(0, (count - 1).coerceAtLeast(0)))

    /** To the chip nearest above a card in [column] of [columns]; false without any. */
    fun enterAbove(column: Int, columns: Int): Boolean {
        val place = (column + 0.5f) / columns.coerceAtLeast(1)
        val nearest = list.layoutInfo.visibleItemsInfo.minByOrNull { abs(shareOf(it.offset, it.size) - place) }?.index
        return go(nearest ?: at)
    }

    /** One step along the row; false at its end. */
    fun step(towardsEnd: Boolean): Boolean = go((pending ?: at) + if (towardsEnd) 1 else -1)

    /** The focused chip's middle as a share of the row's width from the start side. */
    fun share(): Float = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == at }?.let { shareOf(it.offset, it.size) } ?: 0f

    /** Focus goes elsewhere: nothing on its way may bring it back. */
    fun leave() {
        step?.cancel()
        pending = null
    }

    /** Another search. */
    fun reset() {
        leave()
        count = 0
        at = 0
        list.requestScrollToItem(0)
    }

    private fun shareOf(offset: Int, size: Int): Float {
        val info = list.layoutInfo
        return (offset - info.viewportStartOffset + size / 2f) / (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    }

    private fun go(index: Int): Boolean {
        if (index !in 0 until count) return false
        leave()
        if (list.layoutInfo.visibleItemsInfo.any { it.index == index } && request(index)) return true
        pending = index
        step = scope.launch {
            list.scrollToItem(index)
            withFrameNanos { }
            request(index)
            pending = null
        }
        return true
    }

    private fun request(index: Int): Boolean = runCatching { requester(index).requestFocus() }.getOrDefault(false)
}
