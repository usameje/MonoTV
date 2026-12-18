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
    fun stage1AnchorFallbackQuery_keepsUnambiguousAnchorsAndDropsAmbiguousTokens() {
        assertEquals("عينيك", TitleNormalizer.arabicAnchorFallbackQuery("اغمض عينيك"))
        assertEquals("الخروج البئر", TitleNormalizer.arabicAnchorFallbackQuery("الخروج الى البئر"))
        assertEquals("اليمامة", TitleNormalizer.arabicAnchorFallbackQuery("اخر ايام اليمامة"))
        assertEquals("العشاء", TitleNormalizer.arabicAnchorFallbackQuery("العشاء الاخير"))
        assertEquals("القديمة", TitleNormalizer.arabicAnchorFallbackQuery("مكتبه القديمة"))
        assertEquals("والقمر", TitleNormalizer.arabicAnchorFallbackQuery("انا والقمر"))
    }

    @Test
    fun stage1AnchorFallbackQuery_returnsNullWithoutAnchorsWithoutChangesOrTooShort() {
        for (input in listOf(
            "",
            "   ",
            "Dune: Part Two",
            "ابناء وامهات",
            "في اغمض",
            "الخروج إلى البئر",
            "انتقام",
            "سجين 9",
        )) {
            assertNull("Expected null for '$input'", TitleNormalizer.arabicAnchorFallbackQuery(input))
        }
    }

    @Test
    fun stage2OrthographicFallbackQueries_rewritesAlgorithmicallyWithOneWordAlefBelow() {
        assertEquals(listOf("أبناء وأمهات"), TitleNormalizer.arabicOrthographicFallbackQueries("ابناء وامهات"))
        assertEquals(listOf("أغمض عينيك"), TitleNormalizer.arabicOrthographicFallbackQueries("اغمض عينيك"))
        assertEquals(listOf("العشاء الأخير"), TitleNormalizer.arabicOrthographicFallbackQueries("العشاء الاخير"))
        assertEquals(listOf("مكتبة"), TitleNormalizer.arabicOrthographicFallbackQueries("مكتبه"))
        assertEquals(
            listOf("العشاء الأخير: الجزء الأول (2024)"),
            TitleNormalizer.arabicOrthographicFallbackQueries("العشاء الاخير: الجزء الاول (2024)"),
        )
        assertEquals(listOf("أنتقام", "إنتقام"), TitleNormalizer.arabicOrthographicFallbackQueries("انتقام"))
        assertEquals(listOf("الأنتظار", "الإنتظار"), TitleNormalizer.arabicOrthographicFallbackQueries("الانتظار"))
        assertEquals(listOf("أدارة", "إدارة"), TitleNormalizer.arabicOrthographicFallbackQueries("اداره"))
    }

    @Test
    fun stage2OrthographicFallbackQueries_returnsEmptyWhenUnchangedOrNonArabic() {
        for (input in listOf(
            "",
            "   ",
            "Dune: Part Two",
            "الخروج إلى البئر",
            "العشاء الأخير",
            "سجين 9",
            "فيلم مختلف",
        )) {
            assertTrue(
                "Expected empty for '$input'",
                TitleNormalizer.arabicOrthographicFallbackQueries(input).isEmpty(),
            )
        }
    }

    @Test
    fun stage1AnchorSearch_scoresAgainstFullOriginalQueryAndRejectsFalsePositives() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "عينيك") {
                listOf(
                    hit(901, type, "عينيك يا ليلى", 2024),
                    hit(247735, type, "أغمض عينيك", 2024),
                )
            } else {
                emptyList()
            }
        }

        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider, "اغمض عينيك", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(247735, outcome.best?.result?.tmdbId)
        assertEquals(listOf("اغمض عينيك", "عينيك"), provider.calls.map { it.query })
    }

    @Test
    fun stage1AnchorSearch_rejectsUnrelatedHitOnlyMatchingAnchorAndFallsThroughToStage2() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            when (query) {
                "عينيك" -> listOf(hit(901, type, "عينيك يا ليلى", 2024))
                "أغمض عينيك" -> listOf(hit(247735, type, "أغمض عينيك", 2024))
                else -> emptyList()
            }
        }

        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider, "اغمض عينيك", 2024, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(247735, outcome.best?.result?.tmdbId)
        assertEquals(listOf("اغمض عينيك", "عينيك", "أغمض عينيك"), provider.calls.map { it.query })
    }

    @Test
    fun stage1SkippedWhenNoAnchors_stage2MatchesDirectlyInTwoCalls() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "أبناء وأمهات") listOf(hit(503, type, "أبناء وأمهات", 1993)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider, "ابناء وامهات", 1993, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(503, outcome.best?.result?.tmdbId)
        assertEquals(listOf("ابناء وامهات", "أبناء وأمهات"), provider.calls.map { it.query })
    }

    @Test
    fun singleWordAlefBelowFallback_triesAboveThenBelowForLeadingAndAlPrefix() = runTest {
        val bareProvider = RecordingProvider { type, query, _ ->
            if (query == "إنتقام") listOf(hit(801, type, "إنتقام", 2022)) else emptyList()
        }
        val bareOutcome = MetadataSearchResolver.resolveMovieSearch(
            bareProvider, "انتقام", 2022, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(801, bareOutcome.best?.result?.tmdbId)
        assertEquals(listOf("انتقام", "أنتقام", "إنتقام"), bareProvider.calls.map { it.query })

        val alProvider = RecordingProvider { type, query, _ ->
            if (query == "الإنتظار") listOf(hit(802, type, "الإنتظار", 2020)) else emptyList()
        }
        val alOutcome = MetadataSearchResolver.resolveSeriesSearch(
            alProvider, "الانتظار", 2020, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(802, alOutcome.best?.result?.tmdbId)
        assertEquals(listOf("الانتظار", "الأنتظار", "الإنتظار"), alProvider.calls.map { it.query })
    }

    @Test
    fun colonPrefixAndMixedScript_useTwoStageArabicFallbackOnMiss() = runTest {
        val seriesProvider = RecordingProvider { type, query, _ ->
            if (query == "الخروج البئر") listOf(hit(313858, type, "الخروج إلى البئر", 2026)) else emptyList()
        }
        val seriesOutcome = MetadataSearchResolver.resolveSeriesSearch(
            seriesProvider, "AR-SHAM: الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(313858, seriesOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf(
                SearchCall(MetadataType.TV, "AR-SHAM: الخروج الى البئر", null),
                SearchCall(MetadataType.TV, "الخروج الى البئر", null),
                SearchCall(MetadataType.TV, "الخروج البئر", null),
            ),
            seriesProvider.calls,
        )

        val bilingualProvider = RecordingProvider { type, query, _ ->
            if (query == "العشاء الأخير") listOf(hit(1561834, type, "العشاء الأخير", 2026)) else emptyList()
        }
        val bilingualOutcome = MetadataSearchResolver.resolveMovieSearch(
            bilingualProvider, "Son Yemek العشاء الاخير", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(1561834, bilingualOutcome.best?.result?.tmdbId)
        assertEquals(
            listOf("Son Yemek العشاء الاخير", "Son Yemek", "العشاء الاخير", "العشاء", "العشاء الأخير"),
            bilingualProvider.calls.map { it.query },
        )
    }

    @Test
    fun multiWordMiss_isCappedAtStage1PlusStage2() = runTest {
        val provider = RecordingProvider { _, _, _ -> emptyList() }
        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider, "اخر ايام اليمامة", 2004, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertNull(outcome.best)
        assertEquals(
            listOf("اخر ايام اليمامة", "اليمامة", "أخر أيام اليمامة"),
            provider.calls.map { it.query },
        )
    }

    @Test
    fun primaryHitAndUnchangedArabicMiss_makeZeroExtraCalls() = runTest {
        val hitProvider = RecordingProvider { type, _, _ ->
            listOf(hit(701, type, "الخروج إلى البئر", 2026))
        }
        val hitOutcome = MetadataSearchResolver.resolveMovieSearch(
            hitProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(701, hitOutcome.best?.result?.tmdbId)
        assertEquals(listOf("الخروج الى البئر"), hitProvider.calls.map { it.query })

        val alreadyHamzaProvider = RecordingProvider { _, _, _ -> emptyList() }
        val missOutcome = MetadataSearchResolver.resolveMovieSearch(
            alreadyHamzaProvider, "الخروج إلى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(missOutcome.best)
        assertEquals(listOf("الخروج إلى البئر"), alreadyHamzaProvider.calls.map { it.query })
    }

    @Test
    fun overrideTransientBackoffAndCancellation_areGuarded() = runTest {
        val overrideProvider = RecordingProvider { _, _, _ -> emptyList() }
        val overrideOutcome = MetadataSearchResolver.resolveMovieSearch(
            overrideProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = true, lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(overrideOutcome.best)
        assertEquals(listOf("الخروج الى البئر"), overrideProvider.calls.map { it.query })

        val primaryFailProvider = RecordingProvider { _, _, _ -> null }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                primaryFailProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("الخروج الى البئر"), primaryFailProvider.calls.map { it.query })

        val stage1FailProvider = RecordingProvider { _, query, _ ->
            if (query == "الخروج الى البئر") emptyList() else null
        }
        assertTrue(
            MetadataSearchResolver.resolveMovieSearch(
                stage1FailProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("الخروج الى البئر", "الخروج البئر"), stage1FailProvider.calls.map { it.query })

        val stage2FailProvider = RecordingProvider { _, query, _ ->
            if (query == "أبناء وأمهات") null else emptyList()
        }
        assertTrue(
            MetadataSearchResolver.resolveSeriesSearch(
                stage2FailProvider, "ابناء وامهات", 1993, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(listOf("ابناء وامهات", "أبناء وأمهات"), stage2FailProvider.calls.map { it.query })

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
                backoffProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
            ) is MetadataRepository.SearchOutcome.TransportFailure,
        )
        assertEquals(1, networkHits)
        assertEquals(listOf("الخروج الى البئر"), backoffProvider.calls.map { it.query })

        val cancellingProvider = RecordingProvider { _, _, _ -> throw CancellationException("cancelled") }
        try {
            MetadataSearchResolver.resolveMovieSearch(
                cancellingProvider, "الخروج الى البئر", 2026, includeAdult = false, isOverride = false, lang = "",
            )
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertEquals(listOf("الخروج الى البئر"), cancellingProvider.calls.map { it.query })
        }
    }
}
