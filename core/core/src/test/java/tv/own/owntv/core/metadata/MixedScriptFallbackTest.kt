package tv.own.owntv.core.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class MixedScriptFallbackTest {

    private data class SearchCall(val type: MetadataType, val query: String, val langOverride: String?)

    private class RecordingProvider(
        private val onSearch: suspend (MetadataType, String, String?) -> List<MetadataSearchResult>?,
    ) : MetadataProvider {
        val calls = mutableListOf<SearchCall>()

        override suspend fun trendingPage(type: MetadataType, page: Int): TrendingFeedPage? = null

        override suspend fun searchMovie(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult>? {
            calls += SearchCall(MetadataType.MOVIE, title, languageOverride)
            return onSearch(MetadataType.MOVIE, title, languageOverride)
        }

        override suspend fun searchTv(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult>? {
            calls += SearchCall(MetadataType.TV, title, languageOverride)
            return onSearch(MetadataType.TV, title, languageOverride)
        }

        override suspend fun movieDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? = null
        override suspend fun tvDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? = null
        override suspend fun tvSeasonBundle(tvId: Int, seasons: List<Int>): List<SeasonEpisode>? = null
    }

    private fun hit(
        id: Int,
        type: MetadataType,
        title: String,
        year: Int?,
        originalTitle: String? = null,
    ) = MetadataSearchResult(
        tmdbId = id,
        type = type,
        title = title,
        originalTitle = originalTitle,
        year = year,
        overview = null,
        posterPath = "/poster.jpg",
        popularity = 50.0,
    )

    @Test
    fun splitsArabicMixedScriptExamplesLatinFirst() {
        assertEquals(
            listOf("Son Yemek", "العشاء الاخير"),
            TitleNormalizer.splitMixedScriptFallbackQueries("Son Yemek العشاء الاخير"),
        )
        assertEquals(
            listOf("Recep Ivedik 8 - Part 1: On Tab", "رجب افديك"),
            TitleNormalizer.splitMixedScriptFallbackQueries("Recep Ivedik 8 - Part 1: On Tab رجب افديك"),
        )
        assertEquals(
            listOf("Siccin 9", "سجين 9"),
            TitleNormalizer.splitMixedScriptFallbackQueries("Siccin 9 سجين 9"),
        )
        assertEquals(
            listOf("Son Yemek", "العشاء الاخير"),
            TitleNormalizer.splitMixedScriptFallbackQueries("العشاء الاخير - Son Yemek"),
        )
        assertEquals(
            listOf("2001: A Space Odyssey", "أوديسا الفضاء"),
            TitleNormalizer.splitMixedScriptFallbackQueries("2001: A Space Odyssey أوديسا الفضاء"),
        )
    }

    @Test
    fun trimsBoundarySeparatorsAndBracketsAroundSegments() {
        val expected = listOf("Son Yemek", "العشاء الاخير")
        for (input in listOf(
            "Son Yemek (العشاء الاخير)",
            "Son Yemek / العشاء الاخير",
            "Son Yemek | العشاء الاخير",
            "Son Yemek • العشاء الاخير",
            "Son Yemek, العشاء الاخير",
        )) {
            assertEquals("Failed for $input", expected, TitleNormalizer.splitMixedScriptFallbackQueries(input))
        }
    }

    @Test
    fun splitsNonArabicMixedScriptsLatinFirst() {
        assertEquals(listOf("Brother", "Брат"), TitleNormalizer.splitMixedScriptFallbackQueries("Brother Брат"))
        assertEquals(listOf("Brother", "Брат"), TitleNormalizer.splitMixedScriptFallbackQueries("Брат - Brother"))
        assertEquals(
            listOf("Spirited Away", "千と千尋の神隠し"),
            TitleNormalizer.splitMixedScriptFallbackQueries("Spirited Away 千と千尋の神隠し"),
        )
        assertEquals(
            listOf("In the Mood for Love", "花樣年華"),
            TitleNormalizer.splitMixedScriptFallbackQueries("In the Mood for Love 花樣年華"),
        )
        assertEquals(listOf("Parasite", "기생충"), TitleNormalizer.splitMixedScriptFallbackQueries("Parasite 기생충"))
        assertEquals(listOf("Dangal", "दंगल"), TitleNormalizer.splitMixedScriptFallbackQueries("Dangal दंगल"))
        assertEquals(listOf("Dogtooth", "Κυνόδοντας"), TitleNormalizer.splitMixedScriptFallbackQueries("Dogtooth Κυνόδοντας"))
        assertEquals(listOf("Fauda", "פאודה"), TitleNormalizer.splitMixedScriptFallbackQueries("Fauda פאודה"))
        assertEquals(listOf("Ong-Bak", "องค์บาก"), TitleNormalizer.splitMixedScriptFallbackQueries("Ong-Bak องค์บาก"))
    }

    @Test
    fun returnsEmptyForSingleScriptStrayCharOrBlankQueries() {
        for (input in listOf(
            "Dune: Part Two",
            "العشاء الاخير",
            "سجين 9",
            "X العشاء",
            "Son Yemek ق",
            "",
            "   ",
            "2001",
            "Брат 2",
            "千と千尋の神隠し",
        )) {
            assertTrue("Expected empty for '$input'", TitleNormalizer.splitMixedScriptFallbackQueries(input).isEmpty())
        }
    }

    @Test
    fun movieBilingualFallbackMatchesLatinAndStopsBeforeNonLatin() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            when (query) {
                "Son Yemek" -> listOf(hit(1001, type, "Son Yemek", 2026))
                "Recep Ivedik 8 - Part 1: On Tab" -> listOf(hit(1002, type, "Recep Ivedik 8 - Part 1: On Tab", 2026))
                else -> emptyList()
            }
        }

        val first = MetadataSearchResolver.resolveMovieSearch(
            provider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(1001, first.best?.result?.tmdbId)
        assertEquals(listOf("Son Yemek العشاء الاخير", "Son Yemek"), provider.calls.map { it.query })

        provider.calls.clear()
        val second = MetadataSearchResolver.resolveMovieSearch(
            provider, "Recep Ivedik 8 - Part 1: On Tab رجب افديك", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(1002, second.best?.result?.tmdbId)
        assertEquals(
            listOf("Recep Ivedik 8 - Part 1: On Tab رجب افديك", "Recep Ivedik 8 - Part 1: On Tab"),
            provider.calls.map { it.query },
        )
    }

    @Test
    fun seriesBilingualFallbackMatchesLatinViaSearchTvAndStops() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "Fauda") listOf(hit(65460, type, "Fauda", 2015)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider, "Fauda פאודה", 2015, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(65460, outcome.best?.result?.tmdbId)
        assertEquals(
            listOf(SearchCall(MetadataType.TV, "Fauda פאודה", null), SearchCall(MetadataType.TV, "Fauda", null)),
            provider.calls,
        )
    }

    @Test
    fun nonLatinFallbackSucceedsWhenLatinMissesForMovieAndSeries() = runTest {
        val movieProvider = RecordingProvider { type, query, _ ->
            if (query == "العشاء الاخير") listOf(hit(2001, type, "العشاء الاخير", 2026)) else emptyList()
        }
        val movieOutcome = MetadataSearchResolver.resolveMovieSearch(
            movieProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(2001, movieOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf("Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير"),
            movieProvider.calls.map { it.query },
        )

        val seriesProvider = RecordingProvider { type, query, _ ->
            if (query == "Брат") listOf(hit(2002, type, "Брат", 1997)) else emptyList()
        }
        val seriesOutcome = MetadataSearchResolver.resolveSeriesSearch(
            seriesProvider, "Brother Брат", 1997, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(2002, seriesOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf(
                SearchCall(MetadataType.TV, "Brother Брат", null),
                SearchCall(MetadataType.TV, "Brother", null),
                SearchCall(MetadataType.TV, "Брат", null),
            ),
            seriesProvider.calls,
        )
    }

    @Test
    fun weakOrYearMismatchedHitsOnBothCandidatesReturnNullMatch() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            when (query) {
                "Son Yemek" -> listOf(hit(901, type, "Son Yemek Documentary", 1990))
                "العشاء الاخير" -> listOf(hit(902, type, "فيلم مختلف تماما", 1990))
                else -> emptyList()
            }
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertNull(outcome.best)
        assertEquals(
            listOf("Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير", "العشاء", "العشاء الأخير"),
            provider.calls.map { it.query },
        )
    }

    @Test
    fun primaryMatchSucceedsWithZeroFallbackCalls() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            listOf(hit(3001, type, query, 2026))
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(3001, outcome.best?.result?.tmdbId)
        assertEquals(listOf("Son Yemek العشاء الاخير"), provider.calls.map { it.query })
    }

    @Test
    fun combinedRareColonPrefixAndBilingualTitleUsesStrippedQuery() = runTest {
        val latinFallbackProvider = RecordingProvider { type, query, _ ->
            if (query == "Son Yemek") listOf(hit(4001, type, "Son Yemek", 2026)) else emptyList()
        }
        val latinOutcome = MetadataSearchResolver.resolveMovieSearch(
            latinFallbackProvider, "XYZ: Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(4001, latinOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf("XYZ: Son Yemek العشاء الاخير", "Son Yemek العشاء الاخير", "Son Yemek"),
            latinFallbackProvider.calls.map { it.query },
        )

        val colonMatchProvider = RecordingProvider { type, query, _ ->
            if (query == "Son Yemek العشاء الاخير") listOf(hit(4002, type, query, 2026)) else emptyList()
        }
        val colonOutcome = MetadataSearchResolver.resolveMovieSearch(
            colonMatchProvider, "XYZ: Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(4002, colonOutcome.best?.result?.tmdbId)
        assertEquals(listOf("XYZ: Son Yemek العشاء الاخير", "Son Yemek العشاء الاخير"), colonMatchProvider.calls.map { it.query })

        val nonLatinProvider = RecordingProvider { type, query, _ ->
            if (query == "العشاء الاخير") listOf(hit(4003, type, "العشاء الاخير", 2026)) else emptyList()
        }
        val nonLatinOutcome = MetadataSearchResolver.resolveMovieSearch(
            nonLatinProvider, "XYZ: Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(4003, nonLatinOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf("XYZ: Son Yemek العشاء الاخير", "Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير"),
            nonLatinProvider.calls.map { it.query },
        )
    }

    @Test
    fun singleScriptMissesMakeZeroExtraCalls() = runTest {
        for (single in listOf("Dune: Part Two", "العشاء الأخير", "X العشاء")) {
            val provider = RecordingProvider { _, _, _ -> emptyList() }
            val outcome = MetadataSearchResolver.resolveMovieSearch(
                provider, single, 2024, includeAdult = false, isOverride = false, lang = "",
            ) as MetadataRepository.SearchOutcome.Resolved
            assertNull(outcome.best)
            assertEquals(listOf(single), provider.calls.map { it.query })
        }
    }

    @Test
    fun overrideAndTransientFailuresOnPrimaryOrFallbackCandidatesAreGuarded() = runTest {
        val overrideProvider = RecordingProvider { _, _, _ -> emptyList() }
        val overrideOutcome = MetadataSearchResolver.resolveMovieSearch(
            overrideProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = true, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(overrideOutcome.best)
        assertEquals(listOf("Son Yemek العشاء الاخير"), overrideProvider.calls.map { it.query })

        val primaryFailProvider = RecordingProvider { _, _, _ -> null }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                primaryFailProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("Son Yemek العشاء الاخير"), primaryFailProvider.calls.map { it.query })

        val latinFailProvider = RecordingProvider { _, query, _ ->
            if (query == "Son Yemek العشاء الاخير") emptyList() else null
        }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                latinFailProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("Son Yemek العشاء الاخير", "Son Yemek"), latinFailProvider.calls.map { it.query })

        val nonLatinFailProvider = RecordingProvider { _, query, _ ->
            if (query == "العشاء الاخير") null else emptyList()
        }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                nonLatinFailProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(
            listOf("Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير"),
            nonLatinFailProvider.calls.map { it.query },
        )
    }

    @Test
    fun backoffAndCancellationStopWithoutMixedScriptRetries() = runTest {
        val backoff = TmdbBackoff { 1_000L }
        val cfg = MetadataConfig(builtInKey = "built-in")
        var networkHits = 0
        val backoffProvider = RecordingProvider { _, _, _ ->
            TmdbProvider.resolveEndpoint(cfg, backoff) ?: return@RecordingProvider null
            networkHits++
            backoff.onFailure(TmdbBackoff.Source.BUILT_IN, "", 429)
            null
        }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                backoffProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(1, networkHits)
        assertEquals(listOf("Son Yemek العشاء الاخير"), backoffProvider.calls.map { it.query })

        val cancellingProvider = RecordingProvider { _, _, _ -> throw CancellationException("cancelled") }
        try {
            MetadataSearchResolver.resolveMovieSearch(
                cancellingProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertEquals(listOf("Son Yemek العشاء الاخير"), cancellingProvider.calls.map { it.query })
        }
    }
}
