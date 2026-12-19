package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.TrendingItemEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.model.HomeConfig
import tv.own.owntv.core.model.HomeRow
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.home.foryou.ForYouRowCardType
import tv.own.owntv.features.home.foryou.ForYouRowId
import tv.own.owntv.features.home.foryou.HeroSlide
import tv.own.owntv.features.home.foryou.buildHeroSlides
import tv.own.owntv.features.home.foryou.cardType
import tv.own.owntv.features.home.foryou.choosePortraitPosterUrl
import tv.own.owntv.features.home.foryou.forYouDisplayTitle
import tv.own.owntv.features.home.foryou.heroTrendingEnabled
import tv.own.owntv.features.home.foryou.mergeContinueEntries
import tv.own.owntv.features.home.foryou.movieMetaKey
import tv.own.owntv.features.home.foryou.resolveForYouRating
import tv.own.owntv.features.home.foryou.visibleForYouRows
import tv.own.owntv.ui.shared.components.RatingSource

class ForYouRowsTest {

    @Test
    fun visibleRowsFollowFixedGuideOrderRegardlessOfSavedConfigOrder() {
        val reversedConfig = HomeConfig(
            order = listOf(
                HomeRow.FAVORITE_CHANNELS,
                HomeRow.CONTINUE_SERIES,
                HomeRow.FAVORITE_MOVIES,
                HomeRow.CONTINUE_MOVIES,
            ),
            hidden = emptySet(),
        )
        val rows = visibleForYouRows(
            config = reversedConfig,
            hasContinue = true,
            hasNewMovies = true,
            hasNewSeries = true,
            hasTrending = true,
            hasFavoriteChannels = true,
        )
        assertEquals(
            listOf(
                ForYouRowId.CONTINUE,
                ForYouRowId.TRENDING,
                ForYouRowId.NEW_MOVIES,
                ForYouRowId.NEW_SERIES,
                ForYouRowId.FAVORITE_CHANNELS,
            ),
            rows,
        )
    }

    @Test
    fun emptyRowsAreOmittedAndTrendingAndFavoriteChannelsHonourConfig() {
        val rowsWithHiddenChannels = visibleForYouRows(
            config = HomeConfig(hidden = setOf(HomeRow.FAVORITE_CHANNELS, HomeRow.RECENT_CHANNELS)),
            hasContinue = false,
            hasNewMovies = true,
            hasNewSeries = false,
            hasTrending = true,
            hasFavoriteChannels = true,
        )
        assertEquals(listOf(ForYouRowId.TRENDING, ForYouRowId.NEW_MOVIES), rowsWithHiddenChannels)

        val rowsWithHiddenTrending = visibleForYouRows(
            config = HomeConfig(hidden = setOf(HomeRow.TRENDING)),
            hasContinue = false,
            hasNewMovies = true,
            hasNewSeries = false,
            hasTrending = true,
            hasFavoriteChannels = false,
        )
        assertEquals(listOf(ForYouRowId.NEW_MOVIES), rowsWithHiddenTrending)
    }

    @Test
    fun mergeContinueHonoursMovieAndSeriesVisibilityAndOrdersByEngagement() {
        val movies = listOf("m1" to 100L, "m2" to 500L)
        val series = listOf("s1" to 300L)

        val both = mergeContinueEntries(HomeConfig(hidden = emptySet()), movies, series) { it.second }
        assertEquals(listOf("m2", "s1", "m1"), both.map { it.first })

        val noMovies = mergeContinueEntries(
            HomeConfig(hidden = setOf(HomeRow.CONTINUE_MOVIES)),
            movies,
            series,
        ) { it.second }
        assertEquals(listOf("s1"), noMovies.map { it.first })

        val noSeries = mergeContinueEntries(
            HomeConfig(hidden = setOf(HomeRow.CONTINUE_SERIES)),
            movies,
            series,
        ) { it.second }
        assertEquals(listOf("m2", "m1"), noSeries.map { it.first })

        val neither = mergeContinueEntries(
            HomeConfig(hidden = setOf(HomeRow.CONTINUE_MOVIES, HomeRow.CONTINUE_SERIES)),
            movies,
            series,
        ) { it.second }
        assertTrue(neither.isEmpty())
    }

    @Test
    fun heroSlidesUseTrendingWhenEnabledElseNewestMoviesWithBackdrop() {
        val trendingMovie = movie(1, backdrop = "https://prov/m1.jpg")
        val trending = listOf(TrendingHomeItem.Movie(trendingSnapshot(100, trendingMovie.id), trendingMovie))
        val mWithProvBackdrop = movie(10, backdrop = "https://prov/10.jpg")
        val mNoBackdrop = movie(11, backdrop = null)
        val mWithTmdbBackdrop = movie(12, backdrop = null)
        val newMovies = listOf(mWithProvBackdrop, mNoBackdrop, mWithTmdbBackdrop)
        val cache = mapOf(movieMetaKey(12) to CachedArtwork(backdropUrl = "https://tmdb/12.jpg", heroBackdropUrl = "https://tmdb/w1280/12.jpg"))

        assertTrue(heroTrendingEnabled(HomeConfig(hidden = emptySet())))
        val trendingSlides = buildHeroSlides(trending, trendingEnabled = true, newMovies, cache)
        assertEquals(1, trendingSlides.size)
        assertTrue(trendingSlides.first() is HeroSlide.Trending)

        assertFalse(heroTrendingEnabled(HomeConfig(hidden = setOf(HomeRow.TRENDING))))
        val fallbackOnDisabled = buildHeroSlides(trending, trendingEnabled = false, newMovies, cache)
        assertEquals(listOf("movie:10", "movie:12"), fallbackOnDisabled.map { it.stableKey })

        val fallbackOnEmpty = buildHeroSlides(emptyList(), trendingEnabled = true, newMovies, cache)
        assertEquals(listOf("movie:10", "movie:12"), fallbackOnEmpty.map { it.stableKey })
    }

    @Test
    fun portraitPosterPriorityPrefersTmdbThenProviderElseNull() {
        assertEquals(
            "https://tmdb/p.jpg",
            choosePortraitPosterUrl("https://tmdb/p.jpg", "https://prov/p.jpg"),
        )
        assertEquals(
            "https://tmdb/p.jpg",
            choosePortraitPosterUrl("  https://tmdb/p.jpg  ", "https://prov/p.jpg"),
        )
        assertEquals(
            "https://prov/p.jpg",
            choosePortraitPosterUrl("   ", "  https://prov/p.jpg  "),
        )
        assertEquals(
            "https://prov/p.jpg",
            choosePortraitPosterUrl(null, "https://prov/p.jpg"),
        )
        assertEquals(null, choosePortraitPosterUrl(null, null))
        assertEquals(null, choosePortraitPosterUrl("", "   "))
    }

    @Test
    fun forYouRowsUseExpectedCardTypes() {
        assertEquals(ForYouRowCardType.LANDSCAPE, ForYouRowId.CONTINUE.cardType())
        assertEquals(ForYouRowCardType.PORTRAIT_POSTER, ForYouRowId.NEW_MOVIES.cardType())
        assertEquals(ForYouRowCardType.PORTRAIT_POSTER, ForYouRowId.NEW_SERIES.cardType())
        assertEquals(ForYouRowCardType.PORTRAIT_POSTER, ForYouRowId.TRENDING.cardType())
        assertEquals(ForYouRowCardType.CHANNEL, ForYouRowId.FAVORITE_CHANNELS.cardType())
    }

    @Test
    fun forYouDisplayTitleStripsProviderPrefixesAndPrefersTmdbTitle() {
        assertEquals("Casablanca", forYouDisplayTitle(null, null, "AR-MA: Casablanca"))
        assertEquals("Al Hayba", forYouDisplayTitle(null, "", "AR-SHAM: Al Hayba"))
        assertEquals("Turkish Drama", forYouDisplayTitle(null, null, "AR-TR-S: Turkish Drama"))
        assertEquals("Top Pick", forYouDisplayTitle(null, "TOP: Top Pick", "TOP: Top Pick"))
        assertEquals("Layered", forYouDisplayTitle(null, null, "TOP: AR-MA: Layered"))
        assertEquals("Dune: Part Two", forYouDisplayTitle("Dune: Part Two", "TOP: Dune 2", "AR-MA: Dune 2"))
        assertEquals("NCIS: Los Angeles", forYouDisplayTitle(null, "NCIS: Los Angeles", "EN| NCIS: Los Angeles"))
        assertEquals("CSI: Miami", forYouDisplayTitle(null, null, "CSI: Miami"))
    }

    @Test
    fun resolveForYouRatingPrefersLocalImdbAndDoesNotMislabelProviderRatings() {
        assertEquals(null to RatingSource.PROVIDER, resolveForYouRating(null, null, 0.0, true))
        assertEquals(null to RatingSource.PROVIDER, resolveForYouRating(0.0, 0.0, 0.0, false))
        assertEquals(null to RatingSource.PROVIDER, resolveForYouRating(-1.0, Double.NaN, Double.NaN, true))
        assertEquals(7.8 to RatingSource.PROVIDER, resolveForYouRating(null, null, 7.8, true))
        assertEquals(8.4 to RatingSource.TMDB, resolveForYouRating(null, 8.4, 7.8, true))
        assertEquals(7.8 to RatingSource.PROVIDER, resolveForYouRating(null, 8.4, 7.8, false))
        assertEquals(9.1 to RatingSource.IMDB, resolveForYouRating(9.1, 8.4, 7.8, false))
    }

    private fun movie(id: Long, backdrop: String?) = MovieEntity(
        id = id,
        sourceId = 1L,
        name = "Movie $id",
        backdropUrl = backdrop,
        streamUrl = "http://example.com/$id",
    )

    private fun trendingSnapshot(tmdbId: Int, providerId: Long) = TrendingItemEntity(
        sourceId = 1L,
        position = 0,
        tmdbId = tmdbId,
        mediaType = MediaType.MOVIE,
        trendingRank = 1,
        providerItemId = providerId,
        providerRemoteId = null,
        providerStableKey = "k:$providerId",
        providerRawName = "Movie $providerId",
        canonicalTitle = "Movie $providerId",
        providerLanguage = null,
        advertisedQuality = null,
        advertisedCapabilities = null,
        localizedTitle = "Movie $providerId",
        originalTitle = null,
        year = 2026,
        overview = null,
        posterPath = null,
        backdropPath = "/b.jpg",
        rating = 7.5,
        trailerKey = null,
        generationId = "g",
        refreshedAt = 0L,
    )
}
