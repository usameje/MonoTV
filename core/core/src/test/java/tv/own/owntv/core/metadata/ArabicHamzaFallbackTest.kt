package tv.own.owntv.core.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ArabicHamzaFallbackTest {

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
    fun arabicHamzaFallbackQuery_restoresCommonExamplesAndPreservesPunctuation() {
        assertEquals("الخروج إلى البئر", TitleNormalizer.arabicHamzaFallbackQuery("الخروج الى البئر"))
        assertEquals("العشاء الأخير", TitleNormalizer.arabicHamzaFallbackQuery("العشاء الاخير"))
        assertEquals("الطريق إلى الأرض", TitleNormalizer.arabicHamzaFallbackQuery("الطريق الى الارض"))
        assertEquals(
            "العشاء الأخير: الجزء الأول (2024)",
            TitleNormalizer.arabicHamzaFallbackQuery("العشاء الاخير: الجزء الاول (2024)"),
        )
        assertEquals("ألوان الألوان", TitleNormalizer.arabicHamzaFallbackQuery("الوان الالوان"))
        assertEquals(
            "أب أم أميرة أحمد آدم الإخوة الأيام",
            TitleNormalizer.arabicHamzaFallbackQuery("اب ام اميرة احمد ادم الاخوة الايام"),
        )
        assertEquals(
            "أنا أنت أنتم أمام أكثر أو أقل أبدا",
            TitleNormalizer.arabicHamzaFallbackQuery("انا انت انتم امام اكثر او اقل ابدا"),
        )
    }

    @Test
    fun arabicHamzaFallbackQuery_returnsNullWhenUnchangedOrNonArabic() {
        for (input in listOf(
            "",
            "   ",
            "Dune: Part Two",
            "الخروج إلى البئر",
            "العشاء الأخير",
            "سجين 9",
            "فيلم مختلف",
            "الالى",
        )) {
            assertNull("Expected null for '$input'", TitleNormalizer.arabicHamzaFallbackQuery(input))
        }
    }

    @Test
    fun movieAndSeriesResolver_retriesHamzaRestoredQueryOnMiss() = runTest {
        val movieProvider = RecordingProvider { type, query, _ ->
            if (query == "الخروج إلى البئر") listOf(hit(501, type, "الخروج إلى البئر", 2024)) else emptyList()
        }
        val movieOutcome = MetadataSearchResolver.resolveMovieSearch(
            movieProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(501, movieOutcome.best?.result?.tmdbId)
        assertEquals(listOf("الخروج الى البئر", "الخروج إلى البئر"), movieProvider.calls.map { it.query })

        val seriesProvider = RecordingProvider { type, query, _ ->
            if (query == "الخروج إلى البئر") listOf(hit(502, type, "الخروج إلى البئر", 2024)) else emptyList()
        }
        val seriesOutcome = MetadataSearchResolver.resolveSeriesSearch(
            seriesProvider, "AR-SHAM: الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(502, seriesOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf(
                SearchCall(MetadataType.TV, "AR-SHAM: الخروج الى البئر", null),
                SearchCall(MetadataType.TV, "الخروج الى البئر", null),
                SearchCall(MetadataType.TV, "الخروج إلى البئر", null),
            ),
            seriesProvider.calls,
        )
    }

    @Test
    fun bilingualMixedScript_retriesArabicSegmentWithHamzaWhenLatinAndRawArabicMiss() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "العشاء الأخير") listOf(hit(601, type, "العشاء الأخير", 2026)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(601, outcome.best?.result?.tmdbId)
        assertEquals(
            listOf("Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير", "العشاء الأخير"),
            provider.calls.map { it.query },
        )
    }

    @Test
    fun primaryHitAndUnchangedArabicMiss_makeZeroExtraCalls() = runTest {
        val hitProvider = RecordingProvider { type, _, _ ->
            listOf(hit(701, type, "الخروج إلى البئر", 2024))
        }
        val hitOutcome = MetadataSearchResolver.resolveMovieSearch(
            hitProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(701, hitOutcome.best?.result?.tmdbId)
        assertEquals(listOf("الخروج الى البئر"), hitProvider.calls.map { it.query })

        val alreadyHamzaProvider = RecordingProvider { _, _, _ -> emptyList() }
        val missOutcome = MetadataSearchResolver.resolveMovieSearch(
            alreadyHamzaProvider, "الخروج إلى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(missOutcome.best)
        assertEquals(listOf("الخروج إلى البئر"), alreadyHamzaProvider.calls.map { it.query })
    }

    @Test
    fun overrideTransientBackoffAndCancellation_areGuarded() = runTest {
        val overrideProvider = RecordingProvider { _, _, _ -> emptyList() }
        val overrideOutcome = MetadataSearchResolver.resolveMovieSearch(
            overrideProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = true, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(overrideOutcome.best)
        assertEquals(listOf("الخروج الى البئر"), overrideProvider.calls.map { it.query })

        val primaryFailProvider = RecordingProvider { _, _, _ -> null }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                primaryFailProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("الخروج الى البئر"), primaryFailProvider.calls.map { it.query })

        val retryFailProvider = RecordingProvider { _, query, _ ->
            if (query == "الخروج الى البئر") emptyList() else null
        }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                retryFailProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("الخروج الى البئر", "الخروج إلى البئر"), retryFailProvider.calls.map { it.query })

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
                backoffProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(1, networkHits)
        assertEquals(listOf("الخروج الى البئر"), backoffProvider.calls.map { it.query })

        val cancellingProvider = RecordingProvider { _, _, _ -> throw CancellationException("cancelled") }
        try {
            MetadataSearchResolver.resolveMovieSearch(
                cancellingProvider, "الخروج الى البئر", 2024, includeAdult = false, isOverride = false, lang = "",
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertEquals(listOf("الخروج الى البئر"), cancellingProvider.calls.map { it.query })
        }
    }
}
