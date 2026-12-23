package tv.own.owntv.core.metadata

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.entity.ImdbRatingEntity
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.MediaImdbRatingProjection
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity

class ProviderTmdbIdResolverTest {

    private class FakeMetadataDao : MetadataDao {
        val matches = LinkedHashMap<String, MetadataMatchEntity>()
        val caches = LinkedHashMap<String, MetadataCacheEntity>()

        override suspend fun upsertExternalIds(rows: List<MediaExternalIdEntity>) = Unit
        override suspend fun externalIds(
            sourceId: Long,
            contentType: String,
            streamIds: List<String>,
        ): List<MediaExternalIdEntity> = emptyList()
        override suspend fun deleteExternalIds(sourceId: Long, contentType: String, streamIds: List<String>) = Unit
        override suspend fun unresolvedExternalIds(olderThan: Long, limit: Int): List<MediaExternalIdEntity> = emptyList()
        override suspend fun saveResolvedImdbId(sourceId: Long, contentType: String, streamId: String, imdbId: Long, updatedAt: Long) = Unit
        override suspend fun markExternalIdAttempted(sourceId: Long, contentType: String, streamId: String, updatedAt: Long) = Unit
        override suspend fun imdbRatings(ids: List<Long>): List<ImdbRatingEntity> = emptyList()
        override suspend fun imdbRatingsForStreams(
            sourceId: Long,
            contentType: String,
            streamIds: List<String>,
        ): List<MediaImdbRatingProjection> = emptyList()
        override fun observeImdbRatingsForStreams(
            sourceId: Long,
            contentType: String,
            streamIds: List<String>,
        ): kotlinx.coroutines.flow.Flow<List<MediaImdbRatingProjection>> =
            kotlinx.coroutines.flow.flowOf(emptyList())
        override suspend fun insertImdbRatingBatch(rows: List<ImdbRatingStagingEntity>) = Unit
        override suspend fun clearImdbRatingStaging() = Unit
        override suspend fun clearImdbRatings() = Unit
        override suspend fun copyStagingRatingsToActive() = Unit

        override suspend fun getMatch(localKey: String): MetadataMatchEntity? = matches[localKey]
        override suspend fun getMatches(keys: List<String>): List<MetadataMatchEntity> =
            keys.mapNotNull { matches[it] }

        override suspend fun upsertMatch(match: MetadataMatchEntity) {
            matches[match.localKey] = match
        }

        override suspend fun upsertMatches(matches: List<MetadataMatchEntity>) {
            matches.forEach { this.matches[it.localKey] = it }
        }

        override suspend fun deleteMatch(localKey: String) {
            matches.remove(localKey)
        }

        override suspend fun getCache(key: String): MetadataCacheEntity? = caches[key]
        override suspend fun getCaches(keys: List<String>): List<MetadataCacheEntity> =
            keys.mapNotNull { caches[it] }

        override suspend fun upsertCache(entity: MetadataCacheEntity) {
            caches[entity.key] = entity
        }

        override suspend fun upsertCaches(entities: List<MetadataCacheEntity>) {
            entities.forEach { caches[it.key] = it }
        }

        override suspend fun deleteCache(key: String) {
            caches.remove(key)
        }

        override suspend fun clearCache() = caches.clear()

        override suspend fun clearNegativeMatches() {
            matches.entries.removeIf { it.value.tmdbId == null }
        }

        override suspend fun clearNonEnglishMissingLogoCache() = Unit
        override suspend fun evictCacheOlderThan(cutoff: Long): Int = 0
        override suspend fun evictMatchesOlderThan(cutoff: Long): Int = 0
    }

    private class FakeMetadataProvider(
        private val onMovieDetails: suspend (Int, String?) -> DetailsOutcome = { _, _ -> DetailsOutcome.NotFound },
        private val onTvDetails: suspend (Int, String?) -> DetailsOutcome = { _, _ -> DetailsOutcome.NotFound },
        private val onSearchMovie: suspend (String, Int?, Boolean, String?) -> List<MetadataSearchResult>? = { _, _, _, _ -> emptyList() },
        private val onSearchTv: suspend (String, Int?, Boolean, String?) -> List<MetadataSearchResult>? = { _, _, _, _ -> emptyList() },
    ) : MetadataProvider {
        val movieDetailsCalls = mutableListOf<Pair<Int, String?>>()
        val tvDetailsCalls = mutableListOf<Pair<Int, String?>>()
        val searchMovieCalls = mutableListOf<String>()
        val searchTvCalls = mutableListOf<String>()

        override suspend fun trendingPage(type: MetadataType, page: Int): TrendingFeedPage? = null

        override suspend fun searchMovie(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult>? {
            searchMovieCalls += title
            return onSearchMovie(title, year, includeAdult, languageOverride)
        }

        override suspend fun searchTv(
            title: String,
            year: Int?,
            includeAdult: Boolean,
            languageOverride: String?,
        ): List<MetadataSearchResult>? {
            searchTvCalls += title
            return onSearchTv(title, year, includeAdult, languageOverride)
        }

        override suspend fun movieDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? =
            (fetchMovieDetails(tmdbId, originalLanguage) as? DetailsOutcome.Found)?.details

        override suspend fun tvDetails(tmdbId: Int, originalLanguage: String?): MovieDetails? =
            (fetchTvDetails(tmdbId, originalLanguage) as? DetailsOutcome.Found)?.details

        override suspend fun fetchMovieDetails(tmdbId: Int, originalLanguage: String?): DetailsOutcome {
            movieDetailsCalls += tmdbId to originalLanguage
            return onMovieDetails(tmdbId, originalLanguage)
        }

        override suspend fun fetchTvDetails(tmdbId: Int, originalLanguage: String?): DetailsOutcome {
            tvDetailsCalls += tmdbId to originalLanguage
            return onTvDetails(tmdbId, originalLanguage)
        }

        override suspend fun tvSeasonBundle(tvId: Int, seasons: List<Int>): List<SeasonEpisode>? = null
    }

    private fun sampleDetails(
        id: Int,
        title: String,
        year: Int?,
        originalTitle: String? = null,
        originalLanguage: String? = "en",
        logoPath: String? = "/logo.png",
        adult: Boolean = false,
        translatedTitles: List<String> = emptyList(),
    ) = MovieDetails(
        tmdbId = id,
        imdbId = "tt$id",
        title = title,
        year = year,
        overview = "Overview for $title",
        posterPath = "/poster_$id.jpg",
        backdropPath = "/backdrop_$id.jpg",
        rating = 7.5,
        genres = listOf("Drama"),
        cast = listOf(CastMember("Actor", "/actor.jpg")),
        trailerKey = "yt$id",
        logoPath = logoPath,
        originalLanguage = originalLanguage,
        originalTitle = originalTitle,
        adult = adult,
        translatedTitles = translatedTitles,
    )

    private fun sampleSearchHit(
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
        overview = "Search overview",
        posterPath = "/search_$id.jpg",
        popularity = 50.0,
    )

    private suspend fun runResolve(
        provider: MetadataProvider,
        dao: FakeMetadataDao,
        type: MetadataType,
        providerTmdbId: Int?,
        query: MetadataRepository.ResolvedQuery,
        providerOriginalTitle: String? = null,
        includeAdult: Boolean = true,
        matchKey: String = "${if (type == MetadataType.TV) "tv" else "movie"}:1:item",
        lang: String = "ar",
        now: Long = 100_000L,
    ): MetadataCacheEntity? = ProviderTmdbIdResolver.resolveWithFallback(
        provider = provider,
        dao = dao,
        type = type,
        providerTmdbId = providerTmdbId,
        matchKey = matchKey,
        lang = lang,
        now = now,
        query = query,
        providerOriginalTitle = providerOriginalTitle,
        includeAdult = includeAdult,
        positiveTtlMs = 180L * 24 * 3600 * 1000,
        isUsable = { !MetadataCast.isLegacyFormat(it.castJson) },
    ) { hit ->
        val cacheKey = if (type == MetadataType.TV) MetadataRepository.tvCacheKey(hit.tmdbId, lang)
        else MetadataRepository.cacheKey(hit.tmdbId, lang)
        MetadataCacheEntity(
            key = cacheKey,
            tmdbId = hit.tmdbId,
            imdbId = null,
            type = if (type == MetadataType.TV) "tv" else "movie",
            title = hit.title,
            year = hit.year,
            overview = hit.overview,
            posterPath = hit.posterPath,
            backdropPath = null,
            rating = null,
            genresJson = null,
            castJson = null,
            trailerKey = null,
            logoPath = null,
            originalLanguage = hit.originalLanguage,
            updatedAt = now,
        ).also { dao.upsertCache(it) }
    }

    @Test
    fun validMovieProviderTmdbId_skipsSearchAndPersistsMatchAndCache() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(id, title = "أغمض عينيك", year = 2024, originalTitle = "أغمض عينيك", originalLanguage = "ar"),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery("اغمض عينيك", 2024, isOverride = false)

        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 247735, q)

        assertNotNull(resolved)
        assertEquals(247735, resolved!!.tmdbId)
        assertEquals(listOf(247735 to null), provider.movieDetailsCalls)
        assertTrue(provider.searchMovieCalls.isEmpty())

        val storedMatch = dao.getMatch("movie:1:item")
        assertNotNull(storedMatch)
        assertEquals(247735, storedMatch!!.tmdbId)
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, storedMatch.source)
        assertEquals(1.0, storedMatch.confidence, 1e-6)
        assertNotNull(dao.getCache(MetadataRepository.cacheKey(247735, "ar")))

        // Subsequent direct resolve hits cached details without a second network call.
        val second = ProviderTmdbIdResolver.resolveDirect(
            provider = provider,
            dao = dao,
            type = MetadataType.MOVIE,
            providerTmdbId = 247735,
            matchKey = "movie:1:item2",
            lang = "ar",
            now = 100_500L,
            query = q,
            providerOriginalTitle = null,
            includeAdult = true,
            positiveTtlMs = 180L * 24 * 3600 * 1000,
            isUsable = { !MetadataCast.isLegacyFormat(it.castJson) },
        )
        assertTrue(second is ProviderTmdbIdResolver.DirectLookupOutcome.Matched)
        assertEquals(1, provider.movieDetailsCalls.size)
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, dao.getMatch("movie:1:item2")?.source)
    }

    @Test
    fun validSeriesProviderTmdbId_usesOriginalNameAndSkipsTvSearch() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onTvDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(id, title = "الوافد", year = 2020, originalTitle = "Breaking Bad", originalLanguage = "en"),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery("Breaking Bad", 2020, isOverride = false)

        val resolved = runResolve(provider, dao, MetadataType.TV, 1396, q)

        assertNotNull(resolved)
        assertEquals(1396, resolved!!.tmdbId)
        assertEquals(listOf(1396 to null), provider.tvDetailsCalls)
        assertTrue(provider.searchTvCalls.isEmpty())
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, dao.getMatch("tv:1:item")?.source)
    }

    @Test
    fun invalidOrNonPositiveProviderTmdbIds_skipDirectLookupAndRunSearch() = runTest {
        for (badId in listOf(null, 0, -1, -42)) {
            val dao = FakeMetadataDao()
            val provider = FakeMetadataProvider(
                onSearchMovie = { _, _, _, _ -> listOf(sampleSearchHit(550, MetadataType.MOVIE, "Fight Club", 1999)) },
            )
            val q = MetadataRepository.ResolvedQuery("Fight Club", 1999, isOverride = false)

            val resolved = runResolve(provider, dao, MetadataType.MOVIE, badId, q)

            assertNotNull("Expected search fallback for id=$badId", resolved)
            assertTrue(provider.movieDetailsCalls.isEmpty())
            assertEquals(listOf("Fight Club"), provider.searchMovieCalls)
            assertEquals(ProviderTmdbIdResolver.SOURCE_SEARCH, dao.getMatch("movie:1:item")?.source)
        }
    }

    @Test
    fun noisyBilingualAndColonPrefixedTitles_passCrossValidation() = runTest {
        val norm = TitleNormalizer.normalize("AR-TR-S: Recep Ivedik 8 - Part 1: On Tab (2026) رجب افديك")
        assertEquals(2026, norm.year)

        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(id, title = "Recep İvedik 8", year = 2026, originalTitle = "Recep İvedik 8", originalLanguage = "tr"),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery(norm.query, norm.year, isOverride = false)
        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 1584720, q)
        assertNotNull(resolved)
        assertEquals(1584720, resolved!!.tmdbId)
        assertTrue(provider.searchMovieCalls.isEmpty())
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, dao.getMatch("movie:1:item")?.source)

        // Rare colon prefix + mixed script also strips colon before splitting scripts.
        val daoColon = FakeMetadataDao()
        val qColon = MetadataRepository.ResolvedQuery("VIP-X: Recep Ivedik 8 - Part 1 رجب افديك", 2026, isOverride = false)
        val resolvedColon = runResolve(provider, daoColon, MetadataType.MOVIE, 1584720, qColon)
        assertNotNull(resolvedColon)
        assertEquals(1584720, resolvedColon!!.tmdbId)
    }

    @Test
    fun providerOriginalTitleIsNormalizedBeforeScoring() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(id, title = "Recep İvedik 8", year = 2026, originalTitle = "Recep İvedik 8"),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery("فيلم مختلف", 2026, isOverride = false)
        val resolved = runResolve(
            provider = provider,
            dao = dao,
            type = MetadataType.MOVIE,
            providerTmdbId = 1584720,
            query = q,
            providerOriginalTitle = "4K| Recep Ivedik 8 (2026)",
        )
        assertNotNull(resolved)
        assertEquals(1584720, resolved!!.tmdbId)
        assertTrue(provider.searchMovieCalls.isEmpty())
    }

    @Test
    fun badProviderId_unrelatedTitleWrongYearOrAdultOnKids_rejectsAndFallsBackToSearch() = runTest {
        // 1. Completely unrelated title
        val daoUnrelated = FakeMetadataDao()
        val providerUnrelated = FakeMetadataProvider(
            onMovieDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = "Completely Different Movie", year = 2021)) },
            onSearchMovie = { _, _, _, _ -> listOf(sampleSearchHit(438631, MetadataType.MOVIE, "Dune", 2021)) },
        )
        val res1 = runResolve(providerUnrelated, daoUnrelated, MetadataType.MOVIE, 999, MetadataRepository.ResolvedQuery("Dune", 2021, false))
        assertEquals(438631, res1?.tmdbId)
        assertEquals(listOf("Dune"), providerUnrelated.searchMovieCalls)
        assertEquals(ProviderTmdbIdResolver.SOURCE_SEARCH, daoUnrelated.getMatch("movie:1:item")?.source)

        // 2. Wrong year (diff > 1)
        val daoWrongYear = FakeMetadataDao()
        val providerWrongYear = FakeMetadataProvider(
            onMovieDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = "Dune", year = 1984)) },
            onSearchMovie = { _, _, _, _ -> listOf(sampleSearchHit(438631, MetadataType.MOVIE, "Dune", 2021)) },
        )
        val res2 = runResolve(providerWrongYear, daoWrongYear, MetadataType.MOVIE, 841, MetadataRepository.ResolvedQuery("Dune", 2021, false))
        assertEquals(438631, res2?.tmdbId)
        assertEquals(listOf("Dune"), providerWrongYear.searchMovieCalls)

        // 3. Adult details on Kids profile (movie and series)
        val daoKids = FakeMetadataDao()
        val providerKids = FakeMetadataProvider(
            onTvDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = "Adult Show", year = 2023, adult = true)) },
            onSearchTv = { _, _, _, _ -> emptyList() },
        )
        val res3 = runResolve(
            provider = providerKids,
            dao = daoKids,
            type = MetadataType.TV,
            providerTmdbId = 777,
            query = MetadataRepository.ResolvedQuery("Adult Show", 2023, false),
            includeAdult = false,
        )
        assertNull(res3)
        assertEquals(listOf("Adult Show", "Adult Show"), providerKids.searchTvCalls)
        assertNull(daoKids.getCache(MetadataRepository.tvCacheKey(777, "ar")))
    }

    @Test
    fun notFound404_fallsBackToSearchWithoutCachingEarlyNegative() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { _, _ -> DetailsOutcome.NotFound },
            onSearchMovie = { _, _, _, _ -> listOf(sampleSearchHit(603, MetadataType.MOVIE, "The Matrix", 1999)) },
        )
        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 12345, MetadataRepository.ResolvedQuery("The Matrix", 1999, false))
        assertEquals(603, resolved?.tmdbId)
        assertEquals(listOf("The Matrix"), provider.searchMovieCalls)
        assertEquals(ProviderTmdbIdResolver.SOURCE_SEARCH, dao.getMatch("movie:1:item")?.source)

        // When search also finds nothing, negative cache is written only after search ran.
        val daoMiss = FakeMetadataDao()
        val providerMiss = FakeMetadataProvider(
            onMovieDetails = { _, _ -> DetailsOutcome.NotFound },
            onSearchMovie = { _, _, _, _ -> emptyList() },
        )
        val miss = runResolve(providerMiss, daoMiss, MetadataType.MOVIE, 12345, MetadataRepository.ResolvedQuery("Unknown Film", 2024, false))
        assertNull(miss)
        assertEquals(listOf("Unknown Film", "Unknown Film"), providerMiss.searchMovieCalls)
        val negMatch = daoMiss.getMatch("movie:1:item")
        assertNotNull(negMatch)
        assertNull(negMatch!!.tmdbId)
        assertEquals(ProviderTmdbIdResolver.SOURCE_SEARCH, negMatch.source)
    }

    @Test
    fun transportFailureAndCancellation_doNotFallBackOrNegativeCache() = runTest {
        val dao = FakeMetadataDao()
        val providerFail = FakeMetadataProvider(
            onMovieDetails = { _, _ -> DetailsOutcome.TransportFailure },
            onSearchMovie = { _, _, _, _ ->
                fail("Search must not run after TransportFailure")
                emptyList()
            },
        )
        val res = runResolve(providerFail, dao, MetadataType.MOVIE, 550, MetadataRepository.ResolvedQuery("Fight Club", 1999, false))
        assertNull(res)
        assertTrue(providerFail.searchMovieCalls.isEmpty())
        assertNull(dao.getMatch("movie:1:item"))

        val providerCancel = FakeMetadataProvider(
            onMovieDetails = { _, _ -> throw CancellationException("cancelled") },
        )
        var cancelled = false
        try {
            runResolve(providerCancel, dao, MetadataType.MOVIE, 550, MetadataRepository.ResolvedQuery("Fight Club", 1999, false))
        } catch (_: CancellationException) {
            cancelled = true
        }
        assertTrue(cancelled)
        assertTrue(providerCancel.searchMovieCalls.isEmpty())
    }

    @Test
    fun userOverrideBeatsProviderTmdbIdAndMarksSourceOverride() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { _, _ ->
                fail("Direct providerTmdbId lookup must be skipped when override is active")
                DetailsOutcome.NotFound
            },
            onSearchMovie = { _, _, _, _ -> listOf(sampleSearchHit(27205, MetadataType.MOVIE, "Inception", 2010)) },
        )
        val overrideQuery = MetadataRepository.ResolvedQuery("Inception", 2010, isOverride = true)

        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 99999, overrideQuery)

        assertNotNull(resolved)
        assertEquals(27205, resolved!!.tmdbId)
        assertTrue(provider.movieDetailsCalls.isEmpty())
        assertEquals(listOf("Inception"), provider.searchMovieCalls)
        assertEquals(ProviderTmdbIdResolver.SOURCE_OVERRIDE, dao.getMatch("movie:1:item")?.source)
    }

    @Test
    fun translatedSubtitleMismatch_acceptedViaGuardedHeadFallback() = runTest {
        val norm = TitleNormalizer.normalize("AR-TR-S: Recep Ivedik 8 - Part 1: On Tab (2026) رجب افديك")
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(
                        id,
                        title = "Recep İvedik 8 - Bölüm 1: Veresiye",
                        year = 2026,
                        originalTitle = "Recep İvedik 8 - Bölüm 1: Veresiye",
                        originalLanguage = "tr",
                    ),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery(norm.query, norm.year, isOverride = false)
        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 1584720, q)
        assertNotNull(resolved)
        assertEquals(1584720, resolved!!.tmdbId)
        assertTrue(provider.searchMovieCalls.isEmpty())
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, dao.getMatch("movie:1:item")?.source)
    }

    @Test
    fun headFallback_rejectsConflictingSubtitlePartNumbersInSameYear() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(id, title = "Recep İvedik 8 - Bölüm 2: Başka Bir Şey", year = 2026),
                )
            },
            onSearchMovie = { _, _, _, _ -> emptyList() },
        )
        val q = MetadataRepository.ResolvedQuery("Recep Ivedik 8 - Part 1: On Tab رجب افديك", 2026, isOverride = false)
        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 1584720, q, lang = "en")
        assertNull(resolved)
        assertTrue(provider.searchMovieCalls.isNotEmpty())
        assertEquals("Recep Ivedik 8 - Part 1: On Tab رجب افديك", provider.searchMovieCalls.first())

        // Arabic-Indic digits in subtitle ("٢" -> "2") also conflict with "1".
        val daoArabicDigit = FakeMetadataDao()
        val providerArabicDigit = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(sampleDetails(id, title = "Recep İvedik 8 - الجزء ٢", year = 2026))
            },
            onSearchMovie = { _, _, _, _ -> emptyList() },
        )
        val resArabic = runResolve(providerArabicDigit, daoArabicDigit, MetadataType.MOVIE, 1584720, q, lang = "en")
        assertNull(resArabic)
        assertTrue(providerArabicDigit.searchMovieCalls.isNotEmpty())
    }

    @Test
    fun headFallback_rejectsMissingOrMismatchedYearAndShortHeads() = runTest {
        val daoNoYear = FakeMetadataDao()
        val providerMismatch = FakeMetadataProvider(
            onMovieDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = "Recep İvedik 8 - Bölüm 1: Veresiye", year = 2026)) },
            onSearchMovie = { _, _, _, _ -> emptyList() },
        )
        assertNull(runResolve(providerMismatch, daoNoYear, MetadataType.MOVIE, 1584720, MetadataRepository.ResolvedQuery("Recep Ivedik 8 - Part 1: On Tab", null, false), lang = "en"))
        assertTrue(providerMismatch.searchMovieCalls.isNotEmpty())

        val daoBadYear = FakeMetadataDao()
        val providerBadYear = FakeMetadataProvider(
            onMovieDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = "Recep İvedik 8 - Bölüm 1: Veresiye", year = 2024)) },
            onSearchMovie = { _, _, _, _ -> emptyList() },
        )
        assertNull(runResolve(providerBadYear, daoBadYear, MetadataType.MOVIE, 1584720, MetadataRepository.ResolvedQuery("Recep Ivedik 8 - Part 1: On Tab", 2026, false), lang = "en"))
        assertTrue(providerBadYear.searchMovieCalls.isNotEmpty())

        for ((itemTitle, tmdbTitle) in listOf(
            "IT: Chapter One" to "IT: Something Completely Different",
            "Dune: Part One" to "Dune: Prophecy of Arrakis",
        )) {
            val daoShort = FakeMetadataDao()
            val providerShort = FakeMetadataProvider(
                onMovieDetails = { id, _ -> DetailsOutcome.Found(sampleDetails(id, title = tmdbTitle, year = 2024)) },
                onSearchMovie = { _, _, _, _ -> emptyList() },
            )
            assertNull(runResolve(providerShort, daoShort, MetadataType.MOVIE, 555, MetadataRepository.ResolvedQuery(itemTitle, 2024, false), lang = "en"))
            assertTrue("Expected search fallback for '$itemTitle'", providerShort.searchMovieCalls.isNotEmpty())
        }
    }

    @Test
    fun crossLanguageMatch_acceptedViaTranslatedTitles() = runTest {
        val dao = FakeMetadataDao()
        val provider = FakeMetadataProvider(
            onMovieDetails = { id, _ ->
                DetailsOutcome.Found(
                    sampleDetails(
                        id,
                        title = "Recep İvedik 8 - Bölüm 1: Veresiye",
                        year = 2026,
                        originalTitle = "Recep İvedik 8 - Bölüm 1: Veresiye",
                        translatedTitles = listOf("رجب إيفيديك 8", "Recep Ivedik 8: On Tab"),
                    ),
                )
            },
        )
        val q = MetadataRepository.ResolvedQuery("رجب افديك 8", 2026, isOverride = false)
        val resolved = runResolve(provider, dao, MetadataType.MOVIE, 1584720, q)
        assertNotNull(resolved)
        assertEquals(1584720, resolved!!.tmdbId)
        assertTrue(provider.searchMovieCalls.isEmpty())
        assertEquals(ProviderTmdbIdResolver.SOURCE_PROVIDER_ID, dao.getMatch("movie:1:item")?.source)
    }

    @Test
    fun matchHeuristicsVersion_bumpedToEleven() {
        assertEquals(11, MetadataRepository.MATCH_HEURISTICS_VERSION)
    }
}
