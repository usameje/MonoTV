package tv.own.owntv.features.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.MoveKind

class CustomizeOrderTest {
    private fun row(key: String, favourite: Boolean = false, hidden: Boolean = false) =
        CustomizeCatRow(key, 1, key, key, hidden = hidden, renamed = false, favourite = favourite)

    private val stored = listOf(row("a"), row("F1", favourite = true), row("h", hidden = true), row("b"), row("F2", favourite = true))

    @Test
    fun favouritesStandFirst_asOnTheHomePages() {
        assertEquals(listOf("F1", "F2", "a", "h", "b"), customizeRows(stored, CustomizeVisibilityFilter.ALL).map { it.key })
        assertEquals(listOf("F1", "F2", "a", "b"), customizeRows(stored, CustomizeVisibilityFilter.VISIBLE).map { it.key })
    }

    @Test
    fun aMoveIsSavedInTheWholeOrder_theFilterLosesNothing() {
        val shown = customizeRows(stored, CustomizeVisibilityFilter.VISIBLE)
        val move = customizeMove(stored, shown, 1, 1, MoveKind.UP)!!
        assertEquals(listOf("F2", "F1", "a", "b"), move.items)
        assertEquals(listOf("a", "F2", "F1", "h", "b"), move.keys)
        assertEquals(setOf("F2"), move.carried)
        assertNull("a favourite stays among the favourites", customizeMove(stored, shown, 1, 1, MoveKind.DOWN))
        assertNull(customizeMove(stored, shown, 2, 2, MoveKind.TOP))
    }
}
