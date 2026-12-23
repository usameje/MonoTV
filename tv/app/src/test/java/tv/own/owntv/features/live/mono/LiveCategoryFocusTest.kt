package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.vod.mono.placeAfterChange

/** Focus in a list of categories that changes under it: by a move, by hiding one, by a restore. */
class LiveCategoryFocusTest {
    private val news = LiveKey.Folder(1)
    private val sport = LiveKey.Folder(2)
    private val films = LiveKey.Folder(3)

    @Test
    fun `an entry keeps its focus or leaves it to its neighbour`() {
        assertEquals("moved", 2, listOf("a", "c", "b").placeAfterChange("b", 1))
        assertEquals("gone", 1, listOf("a", "c").placeAfterChange("b", 1))
        assertEquals("the last one gone", 1, listOf("a", "b").placeAfterChange("c", 2))
        assertEquals(0, emptyList<String>().placeAfterChange("a", 3))
    }

    @Test
    fun `a hidden category does not send focus to the top`() {
        val focus = LiveCategoryFocus()
        focus.focused(sport, 1)
        assertEquals(1, focus.placeOf(sport, listOf(news, films)))
        assertEquals("one that was never focused", 0, focus.placeOf(LiveKey.Folder(9), listOf(news, films)))
    }

    @Test
    fun `focus is sent after a category only when it had it`() {
        val focus = LiveCategoryFocus()
        focus.focused(sport, 1)
        assertNull("focus is elsewhere", focus.displaced(listOf(news, films, sport)))
        focus.hasFocus = true
        assertNull("it still stands there", focus.displaced(listOf(films, sport, news)))
        assertEquals("moved", sport, focus.displaced(listOf(news, films, sport)))
        assertEquals("gone", sport, focus.displaced(listOf(news, films)))
    }

    @Test
    fun `the page waits while something is moved`() {
        val overlay = MonoLiveOverlayState()
        overlay.categoryListShown = true
        assertTrue(overlay.hasAnyModal)
        overlay.categoryListShown = false
        overlay.moves.saving = true
        assertTrue("focus comes back once the order is stored", overlay.hasAnyModal)
    }
}
