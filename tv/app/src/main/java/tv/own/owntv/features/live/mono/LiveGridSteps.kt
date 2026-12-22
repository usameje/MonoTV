package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Immutable

/** A key's way through the card grid. */
internal enum class GridMove { UP, DOWN, START, END }

/** Where a key leads: to the card at [index] (with [reveal] in view first), or out of the grid. */
internal sealed interface GridStep {
    /** [reveal] is the heading right above the card's row, or the card itself. */
    data class To(val index: Int, val reveal: Int) : GridStep
    data object Stay : GridStep

    /** Up from the first row. */
    data object Above : GridStep

    /** Towards the start from the first card of a row. */
    data object Start : GridStep
}

/**
 * The grid as rows of [columns] cards; each of the [headings] (sorted positions) takes a row of its own and
 * starts a new one after it. Worked out from the numbers alone, so neither a heading nor a short last row can
 * swallow a press, whatever is on screen.
 */
@Immutable
internal class LiveGridSteps(private val count: Int, private val columns: Int, private val headings: IntArray = IntArray(0)) {

    fun isHeading(index: Int): Boolean = headings.binarySearch(index) >= 0

    /** The card nearest to [index]: that one, the next after it, else the one before; null without any card. */
    fun nearest(index: Int): Int? {
        if (count <= 0) return null
        val from = index.coerceIn(0, count - 1)
        return (from until count).firstOrNull { !isHeading(it) } ?: (from downTo 0).firstOrNull { !isHeading(it) }
    }

    /** Where the row of the card at [index] begins on screen: its heading when it is the first row under one, else the card. */
    fun revealOf(index: Int): Int {
        val start = sectionStart(index)
        return if (start > 0 && index - start < columns) start - 1 else index
    }

    /** The column of the card at [index], from the start side. */
    fun columnOf(index: Int): Int = (index - sectionStart(index)) % columns

    fun step(index: Int, move: GridMove): GridStep {
        val start = sectionStart(index)
        val end = sectionEnd(index)
        val column = columnOf(index)
        return when (move) {
            GridMove.START -> if (column == 0) GridStep.Start else to(index - 1)
            GridMove.END -> if (column < columns - 1 && index + 1 < end) to(index + 1) else GridStep.Stay
            GridMove.DOWN -> when {
                index + columns < end -> to(index + columns)
                index - column + columns < end -> to(end - 1)
                else -> below(end, column)
            }
            GridMove.UP -> if (index - columns >= start) to(index - columns) else above(start, column)
        }
    }

    private fun to(index: Int) = GridStep.To(index, revealOf(index))

    /** The first row under the next heading that has cards. */
    private fun below(end: Int, column: Int): GridStep {
        var start = end
        while (start < count && isHeading(start)) start++
        if (start >= count) return GridStep.Stay
        return to((start + column).coerceAtMost(sectionEnd(start) - 1))
    }

    /** The last row over this section's heading. */
    private fun above(start: Int, column: Int): GridStep {
        var last = start - 1
        while (last >= 0 && isHeading(last)) last--
        if (last < 0) return GridStep.Above
        val rowStart = last - (last - sectionStart(last)) % columns
        return to((rowStart + column).coerceAtMost(last))
    }

    /** The first card after the heading over [index]. */
    private fun sectionStart(index: Int): Int = before(index).let { if (it < 0) 0 else headings[it] + 1 }

    /** One past the last card before the heading under [index]. */
    private fun sectionEnd(index: Int): Int = headings.getOrElse(before(index) + 1) { count }

    /** The place in [headings] of the last one before [index]; -1 for none. */
    private fun before(index: Int): Int = headings.binarySearch(index).let { if (it >= 0) it - 1 else -it - 2 }
}
