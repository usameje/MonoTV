package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoPanelPagesTest {
    private val pages = panelPages(listOf("a", "b"), listOf(listOf("c", "d"), listOf("e")))

    @Test
    fun aSecondPageOfOneRowIsNone() {
        assertEquals(PanelPages(listOf("a", "b", "c", "d", "e")), panelPages(listOf("a", "b", "c", "d"), listOf(emptyList(), listOf("e"))))
        assertFalse(panelPages(listOf("a"), emptyList()).hasMore)
    }

    @Test
    fun whatDoesNotFitLeadsTheSecondPage() {
        val full = panelPages(listOf("a", "b", "c", "d", "e"), listOf(listOf("f")))
        assertEquals(listOf("a", "b", "c", "d"), full.first)
        assertEquals(listOf(listOf("e"), listOf("f")), full.more)
    }

    @Test
    fun okOnMoreOptionsGoesToItsFirstRow_backReturnsToMoreOptions_backAgainCloses() {
        val more = PanelSteps.more(pages, { it })
        assertEquals(PanelPlace(onMore = true, focus = "c"), more)
        val back = PanelSteps.back(more)
        assertEquals("null is the More options row", PanelPlace(onMore = false, focus = null), back)
        assertNull(PanelSteps.back(back!!))
    }

    @Test
    fun aGreyRowIsNotFocused() {
        assertEquals("d", PanelSteps.more(pages, { it }) { it != "c" }.focus)
    }

    @Test
    fun aPanelOpensOnItsFirstRow_orOnTheRowItComesBackTo() {
        assertEquals(PanelPlace(false, "a"), PanelSteps.open(pages, null) { it })
        assertEquals(PanelPlace(false, "b"), PanelSteps.open(pages, "b") { it })
        assertEquals(PanelPlace(true, "e"), PanelSteps.open(pages, "e") { it })
        assertEquals("a row that is gone", PanelPlace(false, "a"), PanelSteps.open(pages, "x") { it })
        assertTrue(pages.hasMore)
    }
}
