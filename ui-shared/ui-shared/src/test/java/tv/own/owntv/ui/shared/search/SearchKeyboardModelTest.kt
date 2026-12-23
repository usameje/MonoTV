package tv.own.owntv.ui.shared.search

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchKeyboardModelTest {

    private val expectedDigits = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0")
    private val expectedPunctuation = listOf(".", ",", ":", "-", "'", "&", "?", "/", "(", ")")

    @Test
    fun everyLayoutHasFiveRowsWesternDigitsPunctuationUniqueKeysAndIsoCodes() {
        assertEquals(14, SearchKeyboardLayout.entries.size)
        val isoRegex = Regex("^[A-Z]{2}$")
        val isoCodes = mutableSetOf<String>()
        for (layout in SearchKeyboardLayout.entries) {
            assertTrue("invalid isoCode '${layout.isoCode}' for $layout", isoRegex.matches(layout.isoCode))
            assertTrue("duplicate isoCode '${layout.isoCode}' for $layout", isoCodes.add(layout.isoCode))
            assertTrue("blank endonym for $layout", layout.endonym.isNotBlank())
            val rows = SearchKeyboardLayouts.rowsFor(layout)
            assertEquals("row count for $layout", 5, rows.size)
            assertEquals("digits for $layout", expectedDigits, rows[0])
            assertEquals("punctuation for $layout", expectedPunctuation, rows[4])
            val letterRows = rows.subList(1, 4)
            for ((index, row) in letterRows.withIndex()) {
                assertTrue("empty row ${index + 1} for $layout", row.isNotEmpty())
                assertTrue("row ${index + 1} too wide for $layout: ${row.size}", row.size <= 12)
            }
            val letters = letterRows.flatten()
            assertEquals("duplicate keys in $layout", letters.distinct().size, letters.size)
        }
    }

    @Test
    fun everyLayoutExposesExpectedTwoLetterIsoCode() {
        val expected = mapOf(
            SearchKeyboardLayout.ENGLISH to "EN",
            SearchKeyboardLayout.ARABIC to "AR",
            SearchKeyboardLayout.KURDISH to "KU",
            SearchKeyboardLayout.GERMAN to "DE",
            SearchKeyboardLayout.FRENCH to "FR",
            SearchKeyboardLayout.SPANISH to "ES",
            SearchKeyboardLayout.PORTUGUESE to "PT",
            SearchKeyboardLayout.TURKISH to "TR",
            SearchKeyboardLayout.NORDIC to "NO",
            SearchKeyboardLayout.SWEDISH to "SV",
            SearchKeyboardLayout.POLISH to "PL",
            SearchKeyboardLayout.QWERTZ to "CS",
            SearchKeyboardLayout.RUSSIAN to "RU",
            SearchKeyboardLayout.UKRAINIAN to "UK",
        )
        assertEquals(SearchKeyboardLayout.entries.size, expected.size)
        for ((layout, code) in expected) {
            assertEquals("isoCode for $layout", code, layout.isoCode)
        }
    }

    @Test
    fun codesNameEveryLanguageOfALayoutInLatinCapitals() {
        assertEquals("DA / NO", SearchKeyboardLayout.NORDIC.codes)
        assertEquals("CS / HU", SearchKeyboardLayout.QWERTZ.codes)
        for (layout in SearchKeyboardLayout.entries) {
            val codes = layout.codes.split(" / ")
            assertTrue("codes '${layout.codes}' for $layout", codes.all { Regex("^[A-Z]{2}$").matches(it) })
            assertTrue("the language key's code is one of them for $layout", layout.isoCode in codes)
            assertEquals("one code per name for $layout", layout.endonym.split(" / ").size, codes.size)
        }
    }

    @Test
    fun englishRowsKeepStandardQwertyOrder() {
        val rows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.ENGLISH)
        assertEquals(listOf("q", "w", "e", "r", "t", "y", "u", "i", "o", "p"), rows[1])
        assertEquals(listOf("a", "s", "d", "f", "g", "h", "j", "k", "l"), rows[2])
        assertEquals(listOf("z", "x", "c", "v", "b", "n", "m"), rows[3])
    }

    @Test
    fun arabicAndKurdishRowsCoverFullAlphabets() {
        val arLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.ARABIC).subList(1, 4).flatten()
        val arRequired = listOf(
            "ا", "ب", "ت", "ث", "ج", "ح", "خ", "د", "ذ", "ر", "ز", "س", "ش", "ص",
            "ض", "ط", "ظ", "ع", "غ", "ف", "ق", "ك", "ل", "م", "ن", "ه", "و", "ي",
            "أ", "ى", "ة", "ئ", "ؤ", "ء",
        )
        assertEquals(34, arLetters.size)
        assertTrue(arLetters.containsAll(arRequired))

        val ckbLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.KURDISH).subList(1, 4).flatten()
        val ckbRequired = listOf(
            "ق", "و", "ە", "ر", "ت", "ی", "ئ", "ح", "ۆ", "پ", "چ",
            "ا", "س", "د", "ف", "گ", "ه", "ج", "ک", "ل", "ڵ", "ڕ",
            "ز", "خ", "ع", "ڤ", "ب", "ن", "م", "ش", "غ", "ژ", "ێ",
        )
        assertEquals(33, ckbLetters.size)
        assertTrue(ckbLetters.containsAll(ckbRequired))
    }

    @Test
    fun europeanAndCyrillicLayoutsContainExpectedSpecialKeys() {
        val deRows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.GERMAN)
        assertEquals("z", deRows[1][5])
        assertEquals("y", deRows[3][0])
        assertTrue(deRows.subList(1, 4).flatten().containsAll(listOf("ä", "ö", "ü", "ß")))

        val frRows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.FRENCH)
        assertEquals(listOf("a", "z", "e", "r", "t", "y", "u", "i", "o", "p"), frRows[1])
        assertTrue(frRows.subList(1, 4).flatten().containsAll(listOf("é", "è", "ç", "à")))

        assertTrue(SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.SPANISH).subList(1, 4).flatten().contains("ñ"))
        assertTrue(SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.PORTUGUESE).subList(1, 4).flatten().contains("ç"))

        val trLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.TURKISH).subList(1, 4).flatten()
        assertTrue(trLetters.containsAll(listOf("ı", "i", "ğ", "ü", "ş", "ö", "ç")))

        val noLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.NORDIC).subList(1, 4).flatten()
        assertTrue(noLetters.containsAll(listOf("å", "ø", "æ")))

        val svLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.SWEDISH).subList(1, 4).flatten()
        assertTrue(svLetters.containsAll(listOf("å", "ö", "ä")))

        val plLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.POLISH).subList(1, 4).flatten()
        assertTrue(plLetters.containsAll(listOf("ł", "ó", "ż")))

        val qwertzRows = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.QWERTZ)
        assertEquals("z", qwertzRows[1][5])
        assertEquals("y", qwertzRows[3][0])

        val ruLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.RUSSIAN).subList(1, 4).flatten()
        assertEquals(33, ruLetters.size)
        assertTrue(ruLetters.containsAll(listOf("й", "ъ", "ы", "э", "ё")))

        val ukLetters = SearchKeyboardLayouts.rowsFor(SearchKeyboardLayout.UKRAINIAN).subList(1, 4).flatten()
        assertEquals(33, ukLetters.size)
        assertTrue(ukLetters.containsAll(listOf("ї", "і", "є", "ґ")))
    }

    @Test
    fun defaultLayoutMatchesEveryShippedLocale() {
        val expected = mapOf(
            "en-US" to SearchKeyboardLayout.ENGLISH,
            "en-GB" to SearchKeyboardLayout.ENGLISH,
            "ar" to SearchKeyboardLayout.ARABIC,
            "ar-SA" to SearchKeyboardLayout.ARABIC,
            "ckb" to SearchKeyboardLayout.KURDISH,
            "de" to SearchKeyboardLayout.GERMAN,
            "fr" to SearchKeyboardLayout.FRENCH,
            "es-ES" to SearchKeyboardLayout.SPANISH,
            "es-US" to SearchKeyboardLayout.SPANISH,
            "pt-BR" to SearchKeyboardLayout.PORTUGUESE,
            "pt-PT" to SearchKeyboardLayout.PORTUGUESE,
            "tr" to SearchKeyboardLayout.TURKISH,
            "da" to SearchKeyboardLayout.NORDIC,
            "nb" to SearchKeyboardLayout.NORDIC,
            "sv" to SearchKeyboardLayout.SWEDISH,
            "pl" to SearchKeyboardLayout.POLISH,
            "cs" to SearchKeyboardLayout.QWERTZ,
            "hu" to SearchKeyboardLayout.QWERTZ,
            "ru" to SearchKeyboardLayout.RUSSIAN,
            "uk" to SearchKeyboardLayout.UKRAINIAN,
            "nl" to SearchKeyboardLayout.ENGLISH,
            "it" to SearchKeyboardLayout.ENGLISH,
            "eu" to SearchKeyboardLayout.ENGLISH,
            "zh-CN" to SearchKeyboardLayout.ENGLISH,
            "zh-TW" to SearchKeyboardLayout.ENGLISH,
            "ja" to SearchKeyboardLayout.ENGLISH,
            "ko" to SearchKeyboardLayout.ENGLISH,
            "hi" to SearchKeyboardLayout.ENGLISH,
            "bn" to SearchKeyboardLayout.ENGLISH,
            "ml" to SearchKeyboardLayout.ENGLISH,
            "" to SearchKeyboardLayout.ENGLISH,
            "zz" to SearchKeyboardLayout.ENGLISH,
        )
        for ((tag, layout) in expected) {
            assertEquals("locale $tag", layout, SearchKeyboardLayouts.defaultForLanguage(tag))
        }
    }

    @Test
    fun nextCyclesAllLayoutsAndFastCycleTogglesBetweenPrimaryAndEnglish() {
        val visited = mutableListOf<SearchKeyboardLayout>()
        var current = SearchKeyboardLayout.ENGLISH
        repeat(SearchKeyboardLayout.entries.size) {
            visited += current
            current = SearchKeyboardLayouts.next(current)
        }
        assertEquals(SearchKeyboardLayout.entries, visited)
        assertEquals(SearchKeyboardLayout.ENGLISH, current)

        assertEquals(
            listOf(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayout.ARABIC),
            SearchKeyboardLayouts.cycleForLanguage("en"),
        )
        assertEquals(
            listOf(SearchKeyboardLayout.ARABIC, SearchKeyboardLayout.ENGLISH),
            SearchKeyboardLayouts.cycleForLanguage("ar"),
        )
        assertEquals(
            listOf(SearchKeyboardLayout.GERMAN, SearchKeyboardLayout.ENGLISH),
            SearchKeyboardLayouts.cycleForLanguage("de"),
        )
        assertEquals(
            listOf(SearchKeyboardLayout.RUSSIAN, SearchKeyboardLayout.ENGLISH),
            SearchKeyboardLayouts.cycleForLanguage("ru"),
        )
        assertEquals(
            listOf(SearchKeyboardLayout.KURDISH, SearchKeyboardLayout.ENGLISH),
            SearchKeyboardLayouts.cycleForLanguage("ckb"),
        )
        assertEquals(
            SearchKeyboardLayout.ENGLISH,
            SearchKeyboardLayouts.nextForLanguage(SearchKeyboardLayout.GERMAN, "de"),
        )
        assertEquals(
            SearchKeyboardLayout.GERMAN,
            SearchKeyboardLayouts.nextForLanguage(SearchKeyboardLayout.ENGLISH, "de"),
        )
        assertEquals(
            SearchKeyboardLayout.GERMAN,
            SearchKeyboardLayouts.nextForLanguage(SearchKeyboardLayout.ARABIC, "de"),
        )
        assertEquals(SearchKeyboardLayout.ARABIC, SearchKeyboardLayouts.toggle(SearchKeyboardLayout.ENGLISH))
        assertEquals(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayouts.toggle(SearchKeyboardLayout.ARABIC))
        assertEquals(SearchKeyboardLayout.ENGLISH, SearchKeyboardLayouts.toggle(SearchKeyboardLayout.FRENCH))
    }

    @Test
    fun adjacentColumnMapsEdgesAndProportionalPositions() {
        assertEquals(0, SearchKeyboardLayouts.adjacentColumn(0, 10, 4))
        assertEquals(3, SearchKeyboardLayouts.adjacentColumn(9, 10, 4))
        assertEquals(0, SearchKeyboardLayouts.adjacentColumn(5, 10, 1))
        assertEquals(0, SearchKeyboardLayouts.adjacentColumn(0, 1, 7))
        assertEquals(5, SearchKeyboardLayouts.adjacentColumn(5, 10, 10))
        assertEquals(3, SearchKeyboardLayouts.adjacentColumn(5, 10, 7))
        assertEquals(9, SearchKeyboardLayouts.adjacentColumn(15, 10, 10))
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
