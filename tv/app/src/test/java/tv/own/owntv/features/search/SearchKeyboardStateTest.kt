package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.ui.components.TvImeMetrics
import tv.own.owntv.ui.components.mono.SearchEntry
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout

class SearchKeyboardStateTest {
    @Test
    fun `without a pick the layout follows the app language`() {
        assertEquals(SearchKeyboardLayout.ARABIC, keyboardLayoutFor(null, "ar"))
        assertEquals(SearchKeyboardLayout.ENGLISH, keyboardLayoutFor(null, "en"))
        assertEquals(SearchKeyboardLayout.GERMAN, keyboardLayoutFor(null, "de"))
    }

    @Test
    fun `a pick stays while the app language stays`() {
        val picked = PickedLayout(SearchKeyboardLayout.ENGLISH, "ar")
        assertEquals(SearchKeyboardLayout.ENGLISH, keyboardLayoutFor(picked, "ar"))
        assertEquals(SearchKeyboardLayout.TURKISH, keyboardLayoutFor(picked, "tr"))
    }

    @Test
    fun `a stored pick reads back and an unknown one counts as none`() {
        for (layout in SearchKeyboardLayout.entries) assertEquals(PickedLayout(layout, "ar"), pickedLayoutOf(layout.name, "ar"))
        assertNull(pickedLayoutOf("GONE", "ar"))
        assertNull(pickedLayoutOf(null, null))
        assertNull(pickedLayoutOf(SearchKeyboardLayout.ARABIC.name, null))
    }

    @Test
    fun `text from the system keyboard stays and our keys go on from it`() {
        val entry = SearchEntry("")
        entry.press(SearchKey.CharKey("n"))
        entry.text = "news"
        assertEquals("news", entry.result)
        entry.press(SearchKey.ActionKey(SearchKeyAction.SPACE))
        assertEquals("news", entry.result)
        entry.press(SearchKey.CharKey("2"))
        assertEquals("news 2", entry.result)
        entry.press(SearchKey.ActionKey(SearchKeyAction.BACKSPACE))
        entry.press(SearchKey.ActionKey(SearchKeyAction.CLEAR))
        assertEquals("", entry.result)
    }

    @Test
    fun `only a measured keyboard counts as on screen`() {
        assertTrue(imeOnScreen(TvImeMetrics.Source.IME_INSET))
        assertTrue(imeOnScreen(TvImeMetrics.Source.VISIBLE_FRAME))
        assertFalse(imeOnScreen(TvImeMetrics.Source.ESTIMATE))
        assertFalse(imeOnScreen(TvImeMetrics.Source.NONE))
    }
}
