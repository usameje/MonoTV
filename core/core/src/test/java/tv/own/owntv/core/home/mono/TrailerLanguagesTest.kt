package tv.own.owntv.core.home.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.TrailerKeys

class TrailerLanguagesTest {

    private fun c(key: String, lang: String?, tier: Int = 0) = TrailerCandidate(key, lang, tier)

    @Test
    fun oldUntaggedValueParsesAsUntaggedKeysAndIsLegacy() {
        val parsed = TrailerLanguages.parse("a,b")
        assertEquals(listOf(StoredTrailer("a", null, false), StoredTrailer("b", null, false)), parsed)
        assertTrue(TrailerLanguages.isLegacy("a,b"))
        assertEquals(listOf("a", "b"), TrailerKeys.split("a,b"))
    }

    @Test
    fun taggedValueParsesLanguagesAndIsNotLegacy() {
        val parsed = TrailerLanguages.parse("a|ar,b|EN")
        assertEquals(listOf(StoredTrailer("a", "ar", true), StoredTrailer("b", "en", true)), parsed)
        assertFalse(TrailerLanguages.isLegacy("a|ar,b|en"))
        assertEquals(listOf("a", "b"), TrailerKeys.split("a|ar,b|en"))
    }

    @Test
    fun emptyLanguageTagIsTaggedWithNoLanguage() {
        assertEquals(listOf(StoredTrailer("a", null, true)), TrailerLanguages.parse("a|"))
        assertFalse(TrailerLanguages.isLegacy("a|"))
        assertEquals(listOf("a"), TrailerKeys.split("a|"))
        assertEquals(emptyList<String>(), TrailerLanguages.languages(TrailerLanguages.parse("a|,b|")))
    }

    @Test
    fun mixedValueWithOneUntaggedKeyIsLegacy() = assertTrue(TrailerLanguages.isLegacy("a|ar,b"))

    @Test
    fun nullAndBlankParseEmpty() {
        assertEquals(emptyList<StoredTrailer>(), TrailerLanguages.parse(null))
        assertEquals(emptyList<StoredTrailer>(), TrailerLanguages.parse(" , |"))
        assertFalse(TrailerLanguages.isLegacy(null))
    }

    @Test
    fun orderIsMineThenOriginalThenEnglishThenRestThenNone_tierInsideEach() {
        val stored = TrailerLanguages.encode(
            listOf(
                c("none", null, 0), c("fr", "fr", 0), c("enTeaser", "en", 2), c("enOfficial", "en", 0),
                c("koTrailer", "ko", 1), c("koOfficial", "ko", 0), c("ar", "ar", 2),
            ),
            mine = "ar", original = "ko",
        )
        assertEquals("ar|ar,koOfficial|ko,koTrailer|ko,enOfficial|en,enTeaser|en,fr|fr,none|", stored)
    }

    @Test
    fun originalSameAsMineOrEnglishKeepsOneGroup() {
        assertEquals(0, TrailerLanguages.languageRank("ar", "ar", "ar"))
        assertEquals(1, TrailerLanguages.languageRank("en", "ar", "en"))
        assertEquals(2, TrailerLanguages.languageRank("en", "ar", null))
        assertEquals(3, TrailerLanguages.languageRank("de", "ar", "ko"))
        assertEquals(4, TrailerLanguages.languageRank(null, "ar", "ko"))
        assertEquals(4, TrailerLanguages.languageRank("null", "ar", "ko"))
    }

    @Test
    fun capKeepsTheBestKeyOfEveryLanguageBeforeBackups() {
        val many = List(10) { c("en$it", "en", 1) } + c("ko0", "ko", 2)
        val stored = TrailerLanguages.parse(TrailerLanguages.encode(many, mine = "en", original = "ko"))
        assertTrue(stored.size <= TrailerLanguages.MAX)
        assertEquals(listOf("en", "ko"), TrailerLanguages.languages(stored))
        assertEquals(TrailerLanguages.PER_LANGUAGE, stored.count { it.language == "en" })
    }

    @Test
    fun encodeDropsDuplicateKeysAndNothingIsNull() {
        assertEquals("a|ar", TrailerLanguages.encode(listOf(c("a", "ar"), c("a", "en"), c(" ", "en")), "ar", null))
        assertNull(TrailerLanguages.encode(emptyList(), "ar", null))
    }

    @Test
    fun markUntaggedAsNoLanguageKeepsKeysAndTags() {
        assertEquals("a|,b|ar", TrailerLanguages.markUntaggedAsNoLanguage("a,b|ar"))
        assertFalse(TrailerLanguages.isLegacy(TrailerLanguages.markUntaggedAsNoLanguage("a,b")))
        assertNull(TrailerLanguages.markUntaggedAsNoLanguage(null))
    }
}
