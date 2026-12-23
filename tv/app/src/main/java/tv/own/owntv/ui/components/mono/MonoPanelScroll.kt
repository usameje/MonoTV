package tv.own.owntv.ui.components.mono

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

/**
 * Where the TV brings a focused card [size] tall in a grid [viewport] tall: its top a third down, or as low as it fits.
 * It stops [room] before the grid's lower edge, which would cut the border and the growth of the card.
 */
internal fun cardTop(size: Float, viewport: Float, room: Float): Float =
    (viewport * 0.3f).coerceAtMost(viewport - size - room).coerceAtLeast(0f)

/** [cardTop] for a grid of large cards. */
@OptIn(ExperimentalFoundationApi::class)
internal class CardRoomScrollSpec(private val roomPx: Float) : BringIntoViewSpec {
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        offset - cardTop(size, containerSize, roomPx)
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

/**
 * The top and the bottom of the rows that are whole in a [viewport], from the drawn edges of all rows on screen
 * ([rows], top to bottom). [edge] is the room kept free of rows at both ends, so none touches an arrow.
 * Nothing whole: the viewport itself.
 */
internal fun wholeRows(rows: List<IntRange>, viewport: Int, edge: Int): IntRange {
    // A pixel of tolerance: centring rounds.
    val whole = rows.filter { it.first >= edge - 1 && it.last <= viewport - edge + 1 }
    if (whole.isEmpty()) return 0..viewport
    return whole.first().first..whole.last().last
}

/** [rows] equal rows with the [gap] between them and [edge] at both ends. */
internal fun rowsTall(rows: Int, row: Int, gap: Int, edge: Int): Int = rows * row + (rows - 1).coerceAtLeast(0) * gap + edge * 2

/** Whether the rows do not fit into [room]. One that is not all in view counts as such: it has the arrows, or needs them. */
internal fun LazyListLayoutInfo.needsMoreThan(room: Int): Boolean {
    val first = visibleItemsInfo.firstOrNull() ?: return false
    val last = visibleItemsInfo.last()
    return listScrolls(visibleItemsInfo.size, totalItemsCount, last.offset + last.size - first.offset + beforeContentPadding + afterContentPadding, room)
}

/** [shown] of [count] rows are in view, [tall] with the room at both ends, in a list that may be [room] tall. */
internal fun listScrolls(shown: Int, count: Int, tall: Int, room: Int): Boolean = shown < count || tall > room

/**
 * The height for a list of [count] equal rows in [room]: all of them when they fit, else an odd number of whole
 * rows, so that the row in the middle has whole rows on both sides.
 */
internal fun wholeRowsHeight(room: Int, count: Int, row: Int, gap: Int, edge: Int): Int {
    fun height(rows: Int) = rowsTall(rows, row, gap, edge)
    if (height(count) <= room) return room
    val fitting = (room - edge * 2 + gap) / (row + gap)
    if (fitting < 1) return room
    return height(if (fitting % 2 == 0) fitting - 1 else fitting)
}
