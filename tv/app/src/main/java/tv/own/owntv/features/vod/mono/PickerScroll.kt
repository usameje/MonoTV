package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.lazy.LazyListLayoutInfo

/** How far a list scrolls so that a row [offset] from its top, [size] tall, stands in the middle of [viewport]. */
internal fun toCentre(offset: Float, size: Float, viewport: Float): Float = offset + size / 2f - viewport / 2f

/** Focus stays in the middle while the list has more to show; at its ends the list stops and focus goes on. */
@OptIn(ExperimentalFoundationApi::class)
internal val centreScrollSpec = object : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float = toCentre(offset, size, containerSize)
}

/** Whether rows lie above and below what the picker shows. */
internal data class PickerMore(val above: Boolean, val below: Boolean) {
    companion object {
        /** From the first and the last row on screen: their places in the list of [count], and their edges in a [viewport]. */
        fun of(first: Int, firstTop: Int, last: Int, lastBottom: Int, count: Int, viewport: Int) =
            PickerMore(above = first > 0 || firstTop < 0, below = last < count - 1 || lastBottom > viewport)
    }
}

internal fun LazyListLayoutInfo.pickerMore(): PickerMore {
    val first = visibleItemsInfo.firstOrNull() ?: return PickerMore(above = false, below = false)
    val last = visibleItemsInfo.last()
    return PickerMore.of(first.index, first.offset, last.index, last.offset + last.size, totalItemsCount, viewportEndOffset)
}
