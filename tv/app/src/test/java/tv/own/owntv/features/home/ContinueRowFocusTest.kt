package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ContinueRowFocusTest {
    private fun focused(row: ContinueRowFocus, card: Any) = row.apply { follow(listOf(1L, 2L, 3L)); onCardFocused(card) }

    @Test fun `a card that left hands focus to its neighbour`() {
        assertEquals(3L, focused(ContinueRowFocus(toNeighbour = true), 2L).apply { follow(listOf(1L, 3L)) }.successor)
        assertEquals(2L, focused(ContinueRowFocus(toNeighbour = true), 3L).apply { follow(listOf(1L, 2L)) }.successor)
    }

    @Test fun `For you hands it to the first card`() {
        assertEquals(1L, focused(ContinueRowFocus(), 3L).apply { follow(listOf(1L, 2L)) }.successor)
    }

    @Test fun `a card that moved keeps focus, and See all never leaves`() {
        val moved = focused(ContinueRowFocus(toNeighbour = true), 1L)
        assertEquals(2, moved.follow(listOf(2L, 3L, 1L)))
        assertNull(moved.successor)
        assertNull(focused(ContinueRowFocus(toNeighbour = true), "__see_all__").apply { follow(listOf(1L)) }.successor)
    }
}
