package tv.own.owntv.core.metadata

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TmdbImageSelectorTest {

    @Test
    fun includeImageLanguage_ordersAndDeduplicates() {
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", null))
        assertEquals("en,null", TmdbImageSelector.buildIncludeImageLanguage("en-US", null))
        assertEquals("en,null", TmdbImageSelector.buildIncludeImageLanguage("", null))
        assertEquals("ar,en,tr,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "tr"))
        assertEquals("en,tr,null", TmdbImageSelector.buildIncludeImageLanguage("en", "tr"))
        assertEquals("tr,en,null", TmdbImageSelector.buildIncludeImageLanguage("tr-TR", "tr"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "en"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar-SA", "ar"))
        assertEquals("pt,en,ko,null", TmdbImageSelector.buildIncludeImageLanguage("PT-br", " KO_kr "))
    }

    @Test
    fun includeImageLanguage_rejectsInvalidBlankAndInjectedTags() {
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", ""))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "null"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "xx"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "und"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "tr,ru"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "tr&x=1"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "a"))
        assertEquals("ar,en,null", TmdbImageSelector.buildIncludeImageLanguage("ar", "abcd"))
        assertEquals("en,null", TmdbImageSelector.buildIncludeImageLanguage("xx", "und"))
    }

    @Test
    fun selectLogoPath_picksOriginalLanguageWhenUiAndEnMissing() {
        val trLogos = listOf(
            TmdbImageCandidate("/tr_low.png", "tr", voteAverage = 4.0, width = 800),
            TmdbImageCandidate("/tr_high.png", "tr", voteAverage = 5.5, width = 500),
        )
        assertEquals("/tr_high.png", TmdbImageSelector.selectLogoPath(trLogos, "en", "tr"))

        for (lang in listOf("ko", "ja", "fr", "ar")) {
            val logos = listOf(TmdbImageCandidate("/$lang.png", lang, voteAverage = 5.0, width = 500))
            assertEquals("/$lang.png", TmdbImageSelector.selectLogoPath(logos, "en-US", lang))
        }
    }

    @Test
    fun selectLogoPath_respectsLanguageHierarchyAndSkipsSvg() {
        val logos = listOf(
            TmdbImageCandidate("/svg_ui.svg", "ar", voteAverage = 9.9, width = 2000),
            TmdbImageCandidate("/null.png", null, voteAverage = 9.0, width = 1200),
            TmdbImageCandidate("/tr.png", "tr", voteAverage = 8.0, width = 1000),
            TmdbImageCandidate("/en.png", "en", voteAverage = 7.0, width = 900),
            TmdbImageCandidate("/ar.png", "ar", voteAverage = 6.0, width = 800),
        )
        assertEquals("/ar.png", TmdbImageSelector.selectLogoPath(logos, "ar-SA", "tr"))
        assertEquals("/en.png", TmdbImageSelector.selectLogoPath(logos.filter { it.language != "ar" }, "ar", "tr"))
        assertEquals("/tr.png", TmdbImageSelector.selectLogoPath(logos.filter { it.language !in listOf("ar", "en") }, "ar", "tr"))
        assertEquals("/null.png", TmdbImageSelector.selectLogoPath(logos.filter { it.language == null }, "ar", "tr"))
    }

    @Test
    fun selectLogoPath_rejectsUnrelatedThirdPartyLanguages() {
        val logos = listOf(
            TmdbImageCandidate("/ru.png", "ru", voteAverage = 9.5, width = 1500),
            TmdbImageCandidate("/de.png", "de", voteAverage = 8.0, width = 1200),
            TmdbImageCandidate("/xx.png", "xx", voteAverage = 7.0, width = 1000),
        )
        assertNull(TmdbImageSelector.selectLogoPath(logos, "en", "tr"))
        assertNull(TmdbImageSelector.selectLogoPath(logos, "ar", "tr"))
    }

    @Test
    fun selectLogoPath_tieBreaksByVoteAverageThenWidth() {
        val logos = listOf(
            TmdbImageCandidate("/w1000.png", "tr", voteAverage = 5.0, width = 1000),
            TmdbImageCandidate("/w1500.png", "tr", voteAverage = 5.0, width = 1500),
        )
        assertEquals("/w1500.png", TmdbImageSelector.selectLogoPath(logos, "en", "tr"))
    }

    @Test
    fun selectBackdropPath_keepsTextlessOverOriginalLanguage() {
        val backdrops = listOf(
            TmdbImageCandidate("/tr_titled.jpg", "tr", voteAverage = 9.5, width = 1920),
            TmdbImageCandidate("/textless.jpg", null, voteAverage = 5.0, width = 1280),
        )
        assertEquals(
            "/textless.jpg",
            TmdbImageSelector.selectBackdropPath(backdrops, "/tr_titled.jpg", "ar", "tr"),
        )
        assertEquals(
            "/textless.jpg",
            TmdbImageSelector.selectBackdropPath(backdrops, null, "en", "tr"),
        )
    }

    @Test
    fun selectBackdropPath_preservesUntaggedFallbackAndRejectsUnrelatedOnFallback() {
        val backdrops = listOf(
            TmdbImageCandidate("/tr_titled.jpg", "tr", voteAverage = 8.0, width = 1920),
        )
        assertEquals(
            "/primary_unlisted.jpg",
            TmdbImageSelector.selectBackdropPath(backdrops, "/primary_unlisted.jpg", "ar", "tr"),
        )
        assertEquals(
            "/primary_only.jpg",
            TmdbImageSelector.selectBackdropPath(emptyList(), "/primary_only.jpg", "ar", "tr"),
        )
        val unrelatedOnly = listOf(TmdbImageCandidate("/ru.jpg", "ru", voteAverage = 9.0, width = 1920))
        assertNull(TmdbImageSelector.selectBackdropPath(unrelatedOnly, null, "en", "tr"))
    }

    @Test
    fun selectPosterPath_preservesFallbackAndFallsBackInOrder() {
        val posters = listOf(
            TmdbImageCandidate("/ru.jpg", "ru", voteAverage = 9.5, width = 1000),
            TmdbImageCandidate("/tr.jpg", "tr", voteAverage = 7.0, width = 1000),
            TmdbImageCandidate("/null.jpg", null, voteAverage = 8.0, width = 1000),
        )
        assertEquals("/primary.jpg", TmdbImageSelector.selectPosterPath(posters, "/primary.jpg", "ar", "tr"))
        assertEquals("/tr.jpg", TmdbImageSelector.selectPosterPath(posters, null, "ar", "tr"))
        assertNull(
            TmdbImageSelector.selectPosterPath(
                listOf(TmdbImageCandidate("/ru.jpg", "ru", voteAverage = 9.0, width = 1000)),
                null,
                "en",
                "tr",
            ),
        )
    }

    @Test
    fun parseCandidates_keepsNullVsTagSeparate() {
        val arr = JSONArray()
            .put(JSONObject().put("file_path", "/a.png").put("iso_639_1", JSONObject.NULL).put("vote_average", 5.2).put("width", 600))
            .put(JSONObject().put("file_path", "/b.png").put("iso_639_1", "xx").put("vote_average", 4.0).put("width", 500))
            .put(JSONObject().put("file_path", "/c.png").put("iso_639_1", "TR-tr").put("width", 700))
            .put(JSONObject().put("file_path", "null").put("iso_639_1", "en"))

        val parsed = TmdbImageSelector.parseCandidates(arr)
        assertEquals(3, parsed.size)
        assertNull(parsed[0].language)
        assertEquals(5.2, parsed[0].voteAverage, 0.001)
        assertEquals(600, parsed[0].width)
        assertEquals("xx", parsed[1].language)
        assertEquals("tr", parsed[2].language)
    }
}
