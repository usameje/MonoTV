package tv.own.owntv.core.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class ColonPrefixRetryTest {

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
    fun helperStripsSingleAndStackedUppercaseColonTagsWhenSuffixValid() {
        assertEquals("Inception", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: Inception"))
        assertEquals("The Matrix", TitleNormalizer.stripLeadingColonPrefixForRetry("XYZ: The Matrix"))
        assertEquals("Fallout", TitleNormalizer.stripLeadingColonPrefixForRetry("4K-OSN+: Fallout"))
        assertEquals("Film", TitleNormalizer.stripLeadingColonPrefixForRetry("AR-ST: Film"))
        assertEquals("Inception", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP : Inception"))
        assertEquals("Inception", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: 4K: Inception"))
        assertEquals("The Matrix", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: XYZ: The Matrix"))
        assertEquals("Dune: Part Two", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: Dune: Part Two"))
        assertEquals("Up", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: Up"))
        assertEquals("1917", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: 1917"))
        assertEquals("الفيلم", TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: الفيلم"))
    }

    @Test
    fun helperRejectsMixedCaseNonColonTooShortAndOutOfGrammarPrefixes() {
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("Dune: Part Two"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("Mission: Impossible"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("Vip: Inception"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("Inception"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("VIP:"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("VIP:   "))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: A"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: !!"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("VIP: 1!"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("ABCDEFGHI: Inception"))
        assertNull(TitleNormalizer.stripLeadingColonPrefixForRetry("A-B-C-D: Inception"))
    }

    @Test
    fun movieRarePrefixRetrySucceedsAndScoresAgainstStrippedSuffix() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "Inception") listOf(hit(27205, type, "Inception", 2010)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider = provider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )

        val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
        assertEquals(27205, resolved.best?.result?.tmdbId)
        assertEquals(1.0, resolved.best?.score ?: 0.0, 0.001)
        assertEquals(listOf("XYZ: Inception", "Inception"), provider.calls.map { it.query })
    }

    @Test
    fun movieRetryStillRejectsWeakOrYearMismatchedCandidates() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "Inception") listOf(hit(999, type, "The Inception Story", 1995)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider = provider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )

        val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
        assertNull(resolved.best)
        assertEquals(listOf("XYZ: Inception", "Inception"), provider.calls.map { it.query })
    }

    @Test
    fun primaryMatchSucceedsWithZeroRetryForRealColonMoviesAndSeries() = runTest {
        val movieProvider = RecordingProvider { type, query, _ ->
            listOf(hit(474350, type, query, 2019))
        }
        val movieOutcome = MetadataSearchResolver.resolveMovieSearch(
            provider = movieProvider,
            query = "IT: Chapter Two",
            year = 2019,
            includeAdult = false,
            isOverride = false,
            lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertEquals(474350, movieOutcome.best?.result?.tmdbId)
        assertEquals(listOf("IT: Chapter Two"), movieProvider.calls.map { it.query })

        for (seriesTitle in listOf("CSI: Miami", "NCIS: Los Angeles", "FBI: Most Wanted")) {
            val seriesProvider = RecordingProvider { type, query, _ ->
                listOf(hit(1620, type, query, 2002))
            }
            val seriesOutcome = MetadataSearchResolver.resolveSeriesSearch(
                provider = seriesProvider,
                query = seriesTitle,
                year = 2002,
                includeAdult = false,
                isOverride = false,
                lang = "",
            ) as MetadataRepository.SearchOutcome.Resolved
            assertEquals(1620, seriesOutcome.best?.result?.tmdbId)
            assertEquals(listOf(seriesTitle), seriesProvider.calls.map { it.query })
        }
    }

    @Test
    fun mixedCaseColonTitleDoesNotRetryWhenPrimaryHasNoMatch() = runTest {
        val provider = RecordingProvider { _, _, _ -> emptyList() }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider = provider,
            query = "Dune: Part Two",
            year = 2024,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )

        val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
        assertNull(resolved.best)
        assertEquals(listOf("Dune: Part Two"), provider.calls.map { it.query })
    }

    @Test
    fun seriesRarePrefixRetrySucceedsViaSearchTv() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "Fallout") listOf(hit(106379, type, "Fallout", 2024)) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveSeriesSearch(
            provider = provider,
            query = "XYZ: Fallout",
            year = 2024,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )

        val resolved = outcome as MetadataRepository.SearchOutcome.Resolved
        assertEquals(106379, resolved.best?.result?.tmdbId)
        assertEquals(listOf(SearchCall(MetadataType.TV, "XYZ: Fallout", null), SearchCall(MetadataType.TV, "Fallout", null)), provider.calls)
    }

    @Test
    fun transientNetworkAndTmdbBackoffErrorsReturnTransportFailureWithoutRetry() = runTest {
        val netProvider = RecordingProvider { _, _, _ -> null }
        val netOutcome = MetadataSearchResolver.resolveMovieSearch(
            provider = netProvider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )
        assertTrue(netOutcome is MetadataRepository.SearchOutcome.TransportFailure)
        assertEquals(listOf("XYZ: Inception"), netProvider.calls.map { it.query })

        var now = 1_000L
        val backoff = TmdbBackoff { now }
        val cfg = MetadataConfig(builtInKey = "built-in")
        var networkHits = 0
        val backoffProvider = RecordingProvider { _, _, _ ->
            TmdbProvider.resolveEndpoint(cfg, backoff) ?: return@RecordingProvider null
            networkHits++
            backoff.onFailure(TmdbBackoff.Source.BUILT_IN, "", 429)
            null
        }

        val first = MetadataSearchResolver.resolveMovieSearch(backoffProvider, "XYZ: Inception", 2010, false, false, "")
        assertTrue(first is MetadataRepository.SearchOutcome.TransportFailure)
        assertTrue(backoff.isPaused(TmdbBackoff.Source.BUILT_IN))
        assertEquals(1, networkHits)
        assertEquals(listOf("XYZ: Inception"), backoffProvider.calls.map { it.query })

        val second = MetadataSearchResolver.resolveMovieSearch(backoffProvider, "XYZ: Inception", 2010, false, false, "")
        assertTrue(second is MetadataRepository.SearchOutcome.TransportFailure)
        assertEquals(1, networkHits)
    }

    @Test
    fun transientFailureOnRetryReturnsTransportFailureNotMiss() = runTest {
        val provider = RecordingProvider { _, query, _ ->
            if (query == "XYZ: Inception") emptyList() else null
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider = provider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = false,
            lang = "",
        )

        assertTrue(outcome is MetadataRepository.SearchOutcome.TransportFailure)
        assertEquals(listOf("XYZ: Inception", "Inception"), provider.calls.map { it.query })
    }

    @Test
    fun cancellationPropagatesWithoutRetryAndOverridesNeverRetry() = runTest {
        val cancellingProvider = RecordingProvider { _, _, _ -> throw CancellationException("cancelled") }
        try {
            MetadataSearchResolver.resolveMovieSearch(cancellingProvider, "XYZ: Inception", 2010, false, false, "")
            fail("Expected CancellationException")
        } catch (_: CancellationException) {
            assertEquals(listOf("XYZ: Inception"), cancellingProvider.calls.map { it.query })
        }

        val overrideProvider = RecordingProvider { _, _, _ -> emptyList() }
        val overrideOutcome = MetadataSearchResolver.resolveMovieSearch(
            provider = overrideProvider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = true,
            lang = "",
        ) as MetadataRepository.SearchOutcome.Resolved
        assertNull(overrideOutcome.best)
        assertEquals(listOf("XYZ: Inception"), overrideProvider.calls.map { it.query })
    }

    @Test
    fun nonEnglishLocaleTriesEnglishFallbackBeforeSingleColonPrefixRetry() = runTest {
        val provider = RecordingProvider { type, query, _ ->
            if (query == "Inception") listOf(hit(27205, type, "تلقين", 2010, originalTitle = "Inception")) else emptyList()
        }

        val outcome = MetadataSearchResolver.resolveMovieSearch(
            provider = provider,
            query = "XYZ: Inception",
            year = 2010,
            includeAdult = false,
            isOverride = false,
            lang = "ar",
        ) as MetadataRepository.SearchOutcome.Resolved

        assertEquals(27205, outcome.best?.result?.tmdbId)
        assertEquals(
            listOf(
                SearchCall(MetadataType.MOVIE, "XYZ: Inception", null),
                SearchCall(MetadataType.MOVIE, "XYZ: Inception", "en-US"),
                SearchCall(MetadataType.MOVIE, "Inception", null),
            ),
            provider.calls,
        )
    }
}
