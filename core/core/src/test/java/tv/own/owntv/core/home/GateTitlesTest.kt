package tv.own.owntv.core.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.TrendingItemEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.model.MediaType

class GateTitlesTest {

    private val defaultAgeTier: (String?) -> Int? = { cert ->
        when (cert) {
            "G" -> 0
            "PG" -> 6
            "PG-13" -> 12
            "16" -> 16
            "R", "18", "NC-17" -> 18
            else -> null
        }
    }

    @Test
    fun `metadata disabled returns empty`() {
        val m = movie(1)
        val result = selectGateTitles(
            input(
                metadataEnabled = false,
                snapshots = listOf(snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1)),
                movies = listOf(m),
                metadata = listOf(cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13")),
            ),
            defaultAgeTier,
        )
        assertEquals(emptyList<GateTitle>(), result)
    }

    @Test
    fun `playlist inactive for section is excluded`() {
        val m = movie(1, sourceId = 1)
        val s = series(2, sourceId = 1)
        val result = selectGateTitles(
            input(
                activeMovieSources = setOf(1L),
                activeSeriesSources = emptySet(),
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, sourceId = 1, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.SERIES, sourceId = 1, tmdbId = 200, rank = 1),
                ),
                movies = listOf(m),
                series = listOf(s),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13"),
                    cache(MediaType.SERIES, tmdbId = 200, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(1L), result.map { it.itemId })
    }

    @Test
    fun `age unknown is excluded`() {
        val m1 = movie(1)
        val m2 = movie(2)
        val result = selectGateTitles(
            input(
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
                ),
                movies = listOf(m1, m2),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = null),
                    // m2 has no cached details row at all
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(emptyList<GateTitle>(), result)
    }

    @Test
    fun `age 18 is excluded even without kids profile`() {
        val m = movie(1)
        val result = selectGateTitles(
            input(
                hasKidsProfile = false,
                snapshots = listOf(snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1)),
                movies = listOf(m),
                metadata = listOf(cache(MediaType.MOVIE, tmdbId = 100, certification = "18")),
            ),
            defaultAgeTier,
        )
        assertEquals(emptyList<GateTitle>(), result)
    }

    @Test
    fun `age 16 is included without kids profile and excluded with a kids profile`() {
        val m16 = movie(1)
        val m12 = movie(2)
        val snapshots = listOf(
            snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
            snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
        )
        val metadata = listOf(
            cache(MediaType.MOVIE, tmdbId = 100, certification = "16"),
            cache(MediaType.MOVIE, tmdbId = 101, certification = "PG-13"),
        )
        val withoutKids = selectGateTitles(
            input(hasKidsProfile = false, snapshots = snapshots, movies = listOf(m16, m12), metadata = metadata),
            defaultAgeTier,
        )
        assertEquals(listOf(1L, 2L), withoutKids.map { it.itemId })

        val withKids = selectGateTitles(
            input(hasKidsProfile = true, snapshots = snapshots, movies = listOf(m16, m12), metadata = metadata),
            defaultAgeTier,
        )
        assertEquals(listOf(2L), withKids.map { it.itemId })
    }

    @Test
    fun `hidden title or hidden category by one profile is excluded`() {
        val catHidden = category(10, MediaType.MOVIE, "Drama")
        val catOk = category(11, MediaType.MOVIE, "Action")
        val mHiddenItem = movie(1, categoryId = catOk.id)
        val mHiddenCat = movie(2, categoryId = catHidden.id)
        val mVisible = movie(3, categoryId = catOk.id)

        val profile1 = SectionCustomizations()
        val profile2 = SectionCustomizations(
            hiddenItems = mapOf(CustomizeKeys.movie(mHiddenItem) to mHiddenItem.name),
            hiddenCategories = setOf(CustomizeKeys.category(catHidden)),
        )
        val result = selectGateTitles(
            input(
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
                    snapshot(3, MediaType.MOVIE, tmdbId = 102, rank = 3),
                ),
                movies = listOf(mHiddenItem, mHiddenCat, mVisible),
                movieCategories = listOf(catHidden, catOk),
                movieCustomizations = listOf(profile1, profile2),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13"),
                    cache(MediaType.MOVIE, tmdbId = 101, certification = "PG-13"),
                    cache(MediaType.MOVIE, tmdbId = 102, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(3L), result.map { it.itemId })
    }

    @Test
    fun `locked category by one profile is excluded`() {
        val catLocked = category(10, MediaType.MOVIE, "Private")
        val catOpen = category(11, MediaType.MOVIE, "Action")
        val mLocked = movie(1, categoryId = catLocked.id)
        val mOpen = movie(2, categoryId = catOpen.id)

        val profile1 = SectionCustomizations()
        val profile2 = SectionCustomizations(lockedCategories = setOf(CustomizeKeys.category(catLocked)))
        val result = selectGateTitles(
            input(
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
                ),
                movies = listOf(mLocked, mOpen),
                movieCategories = listOf(catLocked, catOpen),
                movieCustomizations = listOf(profile1, profile2),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13"),
                    cache(MediaType.MOVIE, tmdbId = 101, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(2L), result.map { it.itemId })
    }

    @Test
    fun `adult category is excluded even without kids profile`() {
        val catAdult = category(10, MediaType.MOVIE, "18+ Movies")
        val catOk = category(11, MediaType.MOVIE, "Action")
        val mAdult = movie(1, categoryId = catAdult.id)
        val mOk = movie(2, categoryId = catOk.id)
        val result = selectGateTitles(
            input(
                hasKidsProfile = false,
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
                ),
                movies = listOf(mAdult, mOk),
                movieCategories = listOf(catAdult, catOk),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13"),
                    cache(MediaType.MOVIE, tmdbId = 101, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(2L), result.map { it.itemId })
    }

    @Test
    fun `missing category id is excluded`() {
        val mMissing = movie(1, categoryId = 999L)
        val mOk = movie(2, categoryId = 10L)
        val result = selectGateTitles(
            input(
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2),
                ),
                movies = listOf(mMissing, mOk),
                movieCategories = listOf(category(10L, MediaType.MOVIE, "Action")),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, certification = "PG-13"),
                    cache(MediaType.MOVIE, tmdbId = 101, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(2L), result.map { it.itemId })
    }

    @Test
    fun `no backdrop is excluded and details backdrop falls back to trending backdrop`() {
        val result = selectGateTitles(
            input(
                metadataLanguage = "ar-SA",
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, tmdbId = 100, rank = 1, backdropPath = null),
                    snapshot(2, MediaType.MOVIE, tmdbId = 101, rank = 2, localizedTitle = "Fallback Title", backdropPath = "/snap.jpg"),
                    snapshot(3, MediaType.MOVIE, tmdbId = 102, rank = 3, localizedTitle = "Snap Title", backdropPath = "/snap2.jpg"),
                ),
                movies = listOf(movie(1), movie(2), movie(3)),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 100, lang = "ar-SA", certification = "PG-13", backdropPath = null),
                    cache(MediaType.MOVIE, tmdbId = 101, lang = "ar-SA", title = "", certification = "PG-13", backdropPath = null, genresJson = "[\"Drama\",\"Sci-Fi\"]", logoPath = null),
                    cache(MediaType.MOVIE, tmdbId = 102, lang = "ar-SA", title = "Details Title", certification = "PG", backdropPath = "/details.jpg", genresJson = "[\"Action\"]", logoPath = "/logo.png"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(2L, 3L), result.map { it.itemId })
        assertEquals(
            GateTitle(1L, 2L, MediaType.MOVIE, "Fallback Title", listOf("Drama", "Sci-Fi"), 12, "/snap.jpg", null),
            result[0],
        )
        assertEquals(
            GateTitle(1L, 3L, MediaType.MOVIE, "Details Title", listOf("Action"), 6, "/details.jpg", "/logo.png"),
            result[1],
        )
    }

    @Test
    fun `duplicates of same tmdbId and mediaType appear once keeping best trendingRank`() {
        val mWorse = movie(1, sourceId = 1, categoryId = 10L)
        val mBetter = movie(2, sourceId = 2, categoryId = 20L)
        val sSameTmdb = series(3, sourceId = 1, categoryId = 30L)
        val result = selectGateTitles(
            input(
                activeMovieSources = setOf(1L, 2L),
                activeSeriesSources = setOf(1L),
                sourceOrder = listOf(1L, 2L),
                snapshots = listOf(
                    snapshot(1, MediaType.MOVIE, sourceId = 1, tmdbId = 500, rank = 5, position = 0),
                    snapshot(2, MediaType.MOVIE, sourceId = 2, tmdbId = 500, rank = 1, position = 1),
                    snapshot(3, MediaType.SERIES, sourceId = 1, tmdbId = 500, rank = 2, position = 2),
                ),
                movies = listOf(mWorse, mBetter),
                series = listOf(sSameTmdb),
                movieCategories = listOf(
                    category(10L, MediaType.MOVIE, "Action", sourceId = 1),
                    category(20L, MediaType.MOVIE, "Action", sourceId = 2),
                ),
                seriesCategories = listOf(category(30L, MediaType.SERIES, "Drama", sourceId = 1)),
                metadata = listOf(
                    cache(MediaType.MOVIE, tmdbId = 500, certification = "PG-13"),
                    cache(MediaType.SERIES, tmdbId = 500, certification = "PG-13"),
                ),
            ),
            defaultAgeTier,
        )
        assertEquals(listOf(2L, 3L), result.map { it.itemId })
        assertEquals(listOf(MediaType.MOVIE, MediaType.SERIES), result.map { it.mediaType })
    }

    @Test
    fun `movies and series are mixed like mixTrending and capped at 8`() {
        val movies = (1..6).map { movie(it.toLong()) }
        val shows = (101..106).map { series(it.toLong()) }
        val snapshots = (1..6).map { snapshot(it.toLong(), MediaType.MOVIE, tmdbId = it, rank = it, position = it) } +
            (1..6).map { snapshot((100 + it).toLong(), MediaType.SERIES, tmdbId = 100 + it, rank = it, position = 10 + it) }
        val metadata = (1..6).map { cache(MediaType.MOVIE, tmdbId = it, certification = "PG-13") } +
            (1..6).map { cache(MediaType.SERIES, tmdbId = 100 + it, certification = "PG-13") }

        val balanced = selectGateTitles(
            input(snapshots = snapshots, movies = movies, series = shows, metadata = metadata),
            defaultAgeTier,
        )
        assertEquals(8, balanced.size)
        assertEquals(listOf(1L, 101L, 2L, 102L, 3L, 103L, 4L, 104L), balanced.map { it.itemId })

        val oneShow = selectGateTitles(
            input(
                snapshots = (1..10).map { snapshot(it.toLong(), MediaType.MOVIE, tmdbId = it, rank = it, position = it) } +
                    listOf(snapshot(101L, MediaType.SERIES, tmdbId = 101, rank = 1, position = 20)),
                movies = (1..10).map { movie(it.toLong()) },
                series = listOf(series(101L)),
                metadata = (1..10).map { cache(MediaType.MOVIE, tmdbId = it, certification = "PG-13") } +
                    listOf(cache(MediaType.SERIES, tmdbId = 101, certification = "PG-13")),
            ),
            defaultAgeTier,
        )
        assertEquals(8, oneShow.size)
        assertEquals(listOf(1L, 101L, 2L, 3L, 4L, 5L, 6L, 7L), oneShow.map { it.itemId })
    }

    @Test
    fun `opensFor returns target when profile may see title`() {
        val cat = category(10L, MediaType.MOVIE, "Action")
        val m = movie(1L, categoryId = cat.id)
        val target = resolveGateOpenTarget(
            gateTitle(1L, MediaType.MOVIE), m, null, cat, false, setOf(1L), SectionCustomizations(),
        )
        assertEquals(GateOpenTarget.Movie(m), target)
    }

    @Test
    fun `opensFor returns null for locked category`() {
        val cat = category(10L, MediaType.MOVIE, "Thrillers")
        val m = movie(1L, categoryId = cat.id)
        val target = resolveGateOpenTarget(
            gateTitle(1L, MediaType.MOVIE), m, null, cat, false, setOf(1L),
            SectionCustomizations(lockedCategories = setOf(CustomizeKeys.category(cat))),
        )
        assertNull(target)
    }

    @Test
    fun `opensFor returns null for hidden category and hidden title`() {
        val cat = category(10L, MediaType.SERIES, "Sci-Fi")
        val s = series(2L, categoryId = cat.id)
        val title = gateTitle(2L, MediaType.SERIES)

        assertNull(
            resolveGateOpenTarget(
                title, null, s, cat, false, setOf(1L),
                SectionCustomizations(hiddenCategories = setOf(CustomizeKeys.category(cat))),
            ),
        )
        assertNull(
            resolveGateOpenTarget(
                title, null, s, cat, false, setOf(1L),
                SectionCustomizations(hiddenItems = mapOf(CustomizeKeys.series(s) to s.name)),
            ),
        )
    }

    @Test
    fun `opensFor checks active playlist, missing category, and kids adult rule`() {
        val adultCat = category(10L, MediaType.MOVIE, "Adult")
        val m = movie(1L, categoryId = adultCat.id)
        val title = gateTitle(1L, MediaType.MOVIE)

        // Inactive playlist -> null
        assertNull(resolveGateOpenTarget(title, m, null, adultCat, false, setOf(2L), SectionCustomizations()))
        // Missing category -> null
        assertNull(resolveGateOpenTarget(title, m, null, null, false, setOf(1L), SectionCustomizations()))
        // Kids profile + adult category -> null
        assertNull(resolveGateOpenTarget(title, m, null, adultCat, true, setOf(1L), SectionCustomizations()))
        // Adult profile + adult category (not hidden or locked) -> allowed
        assertEquals(
            GateOpenTarget.Movie(m),
            resolveGateOpenTarget(title, m, null, adultCat, false, setOf(1L), SectionCustomizations()),
        )
    }

    private fun input(
        metadataEnabled: Boolean = true,
        metadataLanguage: String = "",
        preferredLanguage: String = "EN",
        hasKidsProfile: Boolean = false,
        activeMovieSources: Set<Long> = setOf(1L),
        activeSeriesSources: Set<Long> = setOf(1L),
        sourceOrder: List<Long> = (activeMovieSources + activeSeriesSources).toList(),
        snapshots: List<TrendingItemEntity> = emptyList(),
        movies: List<MovieEntity> = emptyList(),
        series: List<SeriesEntity> = emptyList(),
        movieCategories: List<CategoryEntity> = listOf(category(10L, MediaType.MOVIE, "Action")),
        seriesCategories: List<CategoryEntity> = listOf(category(20L, MediaType.SERIES, "Drama")),
        movieCustomizations: List<SectionCustomizations> = listOf(SectionCustomizations()),
        seriesCustomizations: List<SectionCustomizations> = listOf(SectionCustomizations()),
        metadata: List<MetadataCacheEntity> = emptyList(),
    ) = GateTitlesInput(
        metadataEnabled = metadataEnabled,
        metadataLanguage = metadataLanguage,
        preferredLanguage = preferredLanguage,
        hasKidsProfile = hasKidsProfile,
        sourceOrder = sourceOrder,
        snapshots = snapshots,
        moviesById = movies.associateBy { it.id },
        seriesById = series.associateBy { it.id },
        movieRules = GateSectionRules(activeMovieSources, movieCategories.associateBy { it.id }, movieCustomizations),
        seriesRules = GateSectionRules(activeSeriesSources, seriesCategories.associateBy { it.id }, seriesCustomizations),
        metadataByKey = metadata.associateBy { it.key },
    )

    private fun category(id: Long, type: MediaType, name: String, sourceId: Long = 1L) =
        CategoryEntity(id = id, sourceId = sourceId, mediaType = type, name = name, remoteId = "c$id")

    private fun movie(id: Long, sourceId: Long = 1L, categoryId: Long? = 10L) = MovieEntity(
        id = id, sourceId = sourceId, categoryId = categoryId,
        name = "Movie $id", streamUrl = "http://example.invalid/m$id.mp4", remoteId = "m$id",
    )

    private fun series(id: Long, sourceId: Long = 1L, categoryId: Long? = 20L) =
        SeriesEntity(id = id, sourceId = sourceId, categoryId = categoryId, name = "Series $id", remoteId = "s$id")

    private fun snapshot(
        itemId: Long,
        mediaType: MediaType,
        tmdbId: Int,
        rank: Int,
        sourceId: Long = 1L,
        position: Int = rank,
        localizedTitle: String = "Trending $tmdbId",
        backdropPath: String? = "/snap_$tmdbId.jpg",
    ) = TrendingItemEntity(
        sourceId = sourceId, position = position, tmdbId = tmdbId, mediaType = mediaType,
        trendingRank = rank, providerItemId = itemId, providerRemoteId = null,
        providerStableKey = "$itemId", providerRawName = "Raw $itemId", canonicalTitle = "Canonical $itemId",
        providerLanguage = null, advertisedQuality = null, advertisedCapabilities = null,
        localizedTitle = localizedTitle, originalTitle = null, year = 2024, overview = null,
        posterPath = null, backdropPath = backdropPath, rating = null, trailerKey = null,
        generationId = "gen1", refreshedAt = 0L,
    )

    private fun cache(
        mediaType: MediaType,
        tmdbId: Int,
        lang: String = "",
        title: String = "Cached $tmdbId",
        backdropPath: String? = "/cached_$tmdbId.jpg",
        genresJson: String? = "[\"Action\"]",
        logoPath: String? = null,
        certification: String? = "PG-13",
    ) = MetadataCacheEntity(
        key = if (mediaType == MediaType.MOVIE) MetadataRepository.cacheKey(tmdbId, lang)
        else MetadataRepository.tvCacheKey(tmdbId, lang),
        tmdbId = tmdbId, imdbId = null, type = if (mediaType == MediaType.MOVIE) "movie" else "tv",
        title = title, year = 2024, overview = null, posterPath = null, backdropPath = backdropPath,
        rating = null, genresJson = genresJson, castJson = null, trailerKey = null,
        logoPath = logoPath, updatedAt = 0L, certification = certification,
    )

    private fun gateTitle(itemId: Long, mediaType: MediaType, sourceId: Long = 1L) =
        GateTitle(sourceId, itemId, mediaType, "Title $itemId", listOf("Action"), 12, "/bg.jpg", null)
}
