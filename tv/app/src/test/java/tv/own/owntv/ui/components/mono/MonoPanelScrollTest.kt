package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the category picker opens, and its two arrows. */
class MonoPanelScrollTest {
    private val row = 52
    private val viewport = 400

    /** A list of equal rows that stops at both ends, as the real one does. */
    private fun openAt(selected: Int, count: Int): Pair<Int, PickerMore> {
        val room = minOf(viewport, count * row)
        val last = (count * row - room).coerceAtLeast(0)
        val before = (selected * row).coerceAtMost(last)
        val scroll = (before + toCentre((selected * row - before).toFloat(), row.toFloat(), room.toFloat())).toInt().coerceIn(0, last)
        val first = scroll / row
        val end = ((scroll + room - 1) / row).coerceAtMost(count - 1)
        return scroll to PickerMore.of(first, first * row - scroll, end, (end + 1) * row - scroll, count, room)
    }

    @Test
    fun `in the middle of the list the shown category stands in the middle`() {
        val (scroll, more) = openAt(selected = 80, count = 160)
        assertEquals(viewport / 2, 80 * row - scroll + row / 2)
        assertEquals("three rows above", 3, (80 * row - scroll) / row)
        assertEquals("three rows below", 3, (viewport - (81 * row - scroll)) / row)
        assertEquals(PickerMore(above = true, below = true), more)
    }

    @Test
    fun `near the start and the end there is no empty room`() {
        assertEquals(0 to PickerMore(above = false, below = true), openAt(selected = 0, count = 160))
        assertEquals(0 to PickerMore(above = false, below = true), openAt(selected = 2, count = 160))
        val end = 160 * row - viewport
        assertEquals(end to PickerMore(above = true, below = false), openAt(selected = 159, count = 160))
        assertEquals(end to PickerMore(above = true, below = false), openAt(selected = 157, count = 160))
    }

    @Test
    fun `a short list stands still and has no arrows`() {
        for (selected in 0..3) assertEquals(0 to PickerMore(above = false, below = false), openAt(selected, count = 4))
    }

    @Test
    fun `a row cut off at an edge counts as more`() {
        assertEquals(PickerMore(above = true, below = true), PickerMore.of(0, -1, 9, viewport + 1, 10, viewport))
        assertEquals(PickerMore(above = false, below = false), PickerMore.of(0, 0, 9, viewport, 10, viewport))
    }

    @Test
    fun `only whole rows are drawn, clear of the arrows`() {
        val rows = listOf(-20..28, 32..80, 84..132, 136..184)
        assertEquals("cut above and below", 32..132, wholeRows(rows, viewport = 160, edge = 4))
        assertEquals("a row that touches the arrow is not drawn", 32..132, wholeRows(rows, viewport = 185, edge = 4))
        assertEquals("all whole", 4..52, wholeRows(listOf(4..52), viewport = 56, edge = 4))
        assertEquals("one row taller than the list", 0..40, wholeRows(listOf(-5..60), viewport = 40, edge = 4))
    }

    @Test
    fun `a long list takes an odd number of whole rows`() {
        fun height(rows: Int) = rows * 48 + (rows - 1) * 4 + 8
        assertEquals("6 fit, 5 stand", height(5), wholeRowsHeight(room = 330, count = 100, row = 48, gap = 4, edge = 4))
        assertEquals("7 fit", height(7), wholeRowsHeight(room = height(7), count = 100, row = 48, gap = 4, edge = 4))
        assertEquals("a short list keeps its room", 330, wholeRowsHeight(room = 330, count = 6, row = 48, gap = 4, edge = 4))
        val room = height(5)
        // The row in the middle: two whole rows above it and two below.
        val centred = toCentre((50 * 52).toFloat(), 48f, room.toFloat()).toInt()
        val drawn = (47..53).map { val top = it * 52 - centred; top..top + 48 }
        assertEquals(5 * 48 + 4 * 4, wholeRows(drawn, room, edge = 4).run { last - first })
    }

    @Test
    fun `the arrows have room only while the list scrolls`() {
        assertEquals("all in view and fitting", false, listScrolls(shown = 5, count = 5, tall = 220, room = 220))
        assertEquals("names that wrap make it too tall", true, listScrolls(shown = 5, count = 5, tall = 221, room = 220))
        assertEquals("rows out of view", true, listScrolls(shown = 4, count = 5, tall = 180, room = 220))
        assertEquals("nothing found", false, listScrolls(shown = 0, count = 0, tall = 0, room = 220))
        assertEquals(3 * 42 + 2 * 2 + 2 * 2, rowsTall(rows = 3, row = 42, gap = 2, edge = 2))
    }
}
