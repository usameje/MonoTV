package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the category picker opens, and its two arrows. */
class PickerScrollTest {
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
}
