package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import tv.own.owntv.ui.components.MenuAction

class MonoVodSidePanelTest {
    private val film = actions(
        "tmdb_details", "favourite", "mark_watched", "play_trailer", "download", "external", "rename", "remove_history",
        "delete_subtitles", "hide",
    )

    private fun actions(vararg keys: String) = keys.map { MenuAction(it, it) {} }

    private fun pages(
        actions: List<MenuAction> = film,
        disabled: Set<String> = emptySet(),
        continueCard: Boolean = false,
        arranged: List<MenuAction> = arrangeable(actions),
        shippedOrder: Boolean = false,
    ) = vodPanelPages(actions, arranged, shippedOrder, disabled, continueCard).map { it.key }

    @Test
    fun aFilmOrSeries() {
        val pages = pages()
        assertEquals(listOf("tmdb_details", "favourite", "mark_watched", "play_trailer"), pages.first)
        assertEquals(listOf("download", "external", "rename", "remove_history", "delete_subtitles", "hide"), pages.more.flatten())
        assertEquals("Hide stands alone at the end", listOf("hide"), pages.more.last())
    }

    @Test
    fun withoutATrailer_thereIsNoRowForIt() {
        val pages = pages(disabled = setOf("play_trailer", "delete_subtitles"))
        assertEquals(listOf("tmdb_details", "favourite", "mark_watched"), pages.first)
        assertFalse("play_trailer" in pages.more.flatten())
        assertFalse("delete_subtitles" in pages.more.flatten())
    }

    @Test
    fun aContinueWatchingCard_isRemovedWhereTheTrailerWas() {
        val pages = pages(continueCard = true)
        assertEquals(listOf("tmdb_details", "favourite", "mark_watched", "remove_history"), pages.first)
        assertEquals("nothing gets lost", true, "play_trailer" in pages.more.flatten())
    }

    @Test
    fun aHomeCardHasItsOwnWayOut() {
        val home = actions("tmdb_details", "favourite", "remove_continue", "download", "rename", "hide")
        assertEquals(listOf("tmdb_details", "favourite", "remove_continue"), pages(home, continueCard = true).first)
    }

    @Test
    fun theUsersOrderAndHiddenActionsStillCount() {
        val own = arrangeable(film).filterNot { it.key == "download" }.reversed()
        val pages = pages(arranged = own)
        assertFalse("download" in pages.more.flatten())
        assertEquals(listOf("remove_history", "rename", "external"), pages.more.flatten().take(3))
        assertEquals("the first page keeps its order", listOf("tmdb_details", "favourite", "mark_watched", "play_trailer"), pages.first)
    }

    @Test
    fun aShortMenuHasOnePage() {
        val pages = pages(actions("tmdb_details", "favourite", "hide"))
        assertEquals(listOf("tmdb_details", "favourite", "hide"), pages.first)
        assertFalse(pages.hasMore)
    }
}
