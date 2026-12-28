package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.features.details.shared.yearDigits
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import java.util.Locale

class TextWindowTest {
    private fun SearchEntry.keys(letters: String) = letters.forEach { press(SearchKey.CharKey(it.toString())) }

    @Test
    fun `a name starts with a capital, by the language's own rules`() {
        val english = SearchEntry("", capitals = Locale.ENGLISH).apply { keys("ice"); press(SearchKey.ActionKey(SearchKeyAction.SPACE)); keys("tv") }
        assertEquals("Ice tv", english.text)
        assertEquals("İzle", SearchEntry("", capitals = Locale.forLanguageTag("tr")).apply { keys("izle") }.text)
    }

    @Test
    fun `a search keeps the letters as typed`() {
        assertEquals("ice", SearchEntry("").apply { keys("ice") }.text)
    }

    @Test
    fun `the year takes four digits only`() {
        val year = SearchEntry("", accept = ::yearDigits)
        year.keys("a20b245")
        assertEquals("2024", year.text)
        year.type("19 99")
        assertEquals("1999", year.text)
    }

    @Test
    fun `buttons stand side by side only when every label fits`() {
        assertTrue(buttonsFit(listOf(100, 190), share = 190))
        assertFalse(buttonsFit(listOf(100, 191), share = 190))
    }
}
