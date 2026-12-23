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

    @Test
    fun aJoinedRowNeedsTwoParts() {
        assertNull(joined("move", emptyList<String>()))
        assertEquals("one is done directly", PanelRow("place"), joined("move", listOf("place")))
        val move = joined("move", listOf("place", "category"))!!
        assertEquals(PanelRow("move", listOf("place", "category")), move)
        assertEquals(listOf("a", "move", "place", "category", "b"), PanelPages(listOf(PanelRow("a"), move), listOf(listOf(PanelRow("b")))).all())
    }

    @Test
    fun okOnAJoinedRowOpensItsParts_backReturnsToThatRow_onBothPages() {
        for (onMore in listOf(false, true)) {
            val open = PanelSteps.join(PanelPlace(onMore, "move"), "move", listOf("place", "category"))
            assertEquals(PanelPlace(onMore, "place", joined = "move"), open)
            assertEquals(PanelPlace(onMore, "move"), PanelSteps.back(open))
        }
    }

    @Test
    fun thePanelAlwaysHasARowToFocus() {
        val rows = listOf("a", "b")
        assertEquals("b", PanelSteps.focusOf("b", rows, hasMoreRow = true))
        assertNull("More options", PanelSteps.focusOf(null, rows, hasMoreRow = true))
        assertEquals("the wanted row is gone, and there is no More options", "a", PanelSteps.focusOf("x", rows, hasMoreRow = false))
        assertEquals("a", PanelSteps.focusOf(null, rows, hasMoreRow = false))
    }

    @Test
    fun `a stored own order or hidden row is never read on TV`() {
        val main = java.io.File("src/main/java")
        assertTrue(main.isDirectory)
        val readers = main.walkTopDown().filter { it.extension == "kt" }
            .filter { file -> Regex("""\b(menuLayout|setMenuLayout|ContentMenu)\b""").containsMatchIn(file.readText()) }
            .map { it.name }.toList()
        assertEquals(emptyList<String>(), readers)
    }
}
