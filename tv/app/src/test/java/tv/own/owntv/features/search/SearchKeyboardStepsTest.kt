package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts

class SearchKeyboardStepsTest {
    private fun sizes(layout: SearchKeyboardLayout) =
        SearchKeyboardLayouts.rowsFor(layout).map { it.size } + SearchKeyboardLayouts.actions().size

    private fun places(sizes: List<Int>) = sizes.flatMapIndexed { row, size -> List(size) { KeyPlace(row, it) } }

    private fun key(row: Int, col: Int) = KeyTarget.Key(KeyPlace(row, col))

    @Test
    fun `up from the first row is the field and down from the last row leaves the keyboard`() {
        for (layout in SearchKeyboardLayout.entries) {
            val sizes = sizes(layout)
            repeat(sizes.first()) { assertEquals(KeyTarget.Field, keyTarget(KeyPlace(0, it), KeyStep.UP, sizes, false)) }
            repeat(sizes.last()) { assertEquals(KeyTarget.Below, keyTarget(KeyPlace(sizes.lastIndex, it), KeyStep.DOWN, sizes, false)) }
        }
    }

    @Test
    fun `every step inside the keyboard lands on a key that exists`() {
        for (layout in SearchKeyboardLayout.entries) for (rtl in listOf(false, true)) {
            val sizes = sizes(layout)
            for (from in places(sizes)) for (step in KeyStep.entries) {
                val target = keyTarget(from, step, sizes, rtl)
                if (target is KeyTarget.Key) assertEquals(true, target.place.col in 0 until sizes[target.place.row])
            }
        }
    }

    @Test
    fun `a step sideways and back returns to the same key in both directions`() {
        val sizes = sizes(SearchKeyboardLayout.ARABIC)
        for (rtl in listOf(false, true)) for (from in places(sizes)) {
            val right = keyTarget(from, KeyStep.RIGHT, sizes, rtl) as? KeyTarget.Key ?: continue
            assertEquals(from.col + 1, right.place.col)
            assertEquals(KeyTarget.Key(from), keyTarget(right.place, KeyStep.LEFT, sizes, rtl))
        }
    }

    @Test
    fun `the results lie right in a left-to-right app and left in a right-to-left one`() {
        val sizes = listOf(10, 9, 4)
        for (row in sizes.indices) {
            val first = KeyPlace(row, 0)
            val last = KeyPlace(row, sizes[row] - 1)
            assertEquals(KeyTarget.Results, keyTarget(last, KeyStep.RIGHT, sizes, uiIsRtl = false))
            assertEquals(KeyTarget.Free, keyTarget(first, KeyStep.LEFT, sizes, uiIsRtl = false))
            assertEquals(KeyTarget.Results, keyTarget(first, KeyStep.LEFT, sizes, uiIsRtl = true))
            assertEquals(KeyTarget.Free, keyTarget(last, KeyStep.RIGHT, sizes, uiIsRtl = true))
        }
    }

    @Test
    fun `rows of different length meet at the nearest key`() {
        val sizes = listOf(10, 4)
        assertEquals(key(1, 0), keyTarget(KeyPlace(0, 0), KeyStep.DOWN, sizes, false))
        assertEquals(key(1, 3), keyTarget(KeyPlace(0, 9), KeyStep.DOWN, sizes, false))
        assertEquals(key(0, 9), keyTarget(KeyPlace(1, 3), KeyStep.UP, sizes, false))
    }
}
