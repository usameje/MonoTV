package tv.own.owntv.ui.shared.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchKeyboardModelTest {

    @Test
    fun englishRowsKeepStandardQwertyAndDigitsOrder() {
        val rows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.ENGLISH)
        assertEquals(4, rows.size)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), rows[0])
        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), rows[1])
        assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"), rows[2])
        assertEquals(listOf("z", "x", "c", "v", "b", "n", "m"), rows[3])
    }

    @Test
    fun arabicRowsCoverAlphabetWithoutDuplicatesAndUseWesternDigits() {
        val rows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.ARABIC)
        assertEquals(4, rows.size)
        assertEquals(listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0"), rows[0])
        val letters = rows.drop(1).flatten()
        assertEquals(letters.distinct().size, letters.size)
        val required = listOf(
            "ا", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر", "ز", "س", "ش", "ص",
            "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ك", "ل", "م", "ن", "ه", "و", "ي",
            "أ", "ى", "ة", "ئ", "ؤ", "ء",
        )
        assertTrue(letters.containsAll(required))
    }

    @Test
    fun defaultAndToggleRespectLanguageCode() {
        assertEquals(SearchKeyboardLayout.ARABIC, SearchKeyboardLayouts.defaultForLanguage("ar"))
        assertEquals(SearchKeyboardLayout.ARABIC, SearchKeyboardLayouts.defaultForLanguage("ar-SA"))
        assertEquals(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayouts.defaultForLanguage("en"))
        assertEquals(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayouts.defaultForLanguage("de"))
        assertEquals(SearchKeyboardLayout.ARABIC, SearchKeyboardLayouts.toggle(SearchKeyboardLayout.ENGLISH))
        assertEquals(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayouts.toggle(SearchKeyboardLayout.ARABIC))
    }

    @Test
    fun queryEditorHandlesAppendSpaceDeleteClearAndLengthLimit() {
        var q = ""
        q = SearchQueryEditor.apply(q, SearchKey.ActionKey(SearchKeyAction.SPACE))
        assertEquals("", q)

        q = SearchQueryEditor.apply(q, SearchKey.CharKey("م"))
        q = SearchQueryEditor.apply(q, SearchKey.CharKey("ح"))
        q = SearchQueryEditor.apply(q, SearchKey.ActionKey(SearchKeyAction.SPACE))
        q = SearchQueryEditor.apply(q, SearchKey.ActionKey(SearchKeyAction.SPACE))
        assertEquals("مح ", q)

        q = SearchQueryEditor.apply(q, SearchKey.ActionKey(SearchKeyAction.BACKSPACE))
        assertEquals("مح", q)

        // Surrogate pair deletion removes a full code point cleanly.
        val emoji = "\uD83C\uDFAC"
        assertEquals("a", SearchQueryEditor.deleteLast("a$emoji"))
        assertEquals("", SearchQueryEditor.deleteLast(""))

        assertEquals("ab", SearchQueryEditor.appendChar("ab", "c", maxLength = 2))
        assertEquals("", SearchQueryEditor.apply("abc", SearchKey.ActionKey(SearchKeyAction.CLEAR)))
    }
}
