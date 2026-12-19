package tv.own.owntv.features.search

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.shared.components.RatingSource

class SearchRatingTest {
    @Test
    fun localImdbRatingWinsEveryMetadataModeAndFallbackSourcesStayHonest() {
        assertEquals(9.2 to RatingSource.IMDB, resolveVodRating(9.2, 7.1, 8.0, tmdbWins = true))
        assertEquals(9.2 to RatingSource.IMDB, resolveVodRating(9.2, 7.1, 8.0, tmdbWins = false))
        assertEquals(7.1 to RatingSource.TMDB, resolveVodRating(null, 7.1, 8.0, tmdbWins = true))
        assertEquals(8.0 to RatingSource.PROVIDER, resolveVodRating(null, 7.1, 8.0, tmdbWins = false))
        assertEquals(null to RatingSource.PROVIDER, resolveVodRating(null, 0.0, Double.NaN, tmdbWins = false))
    }
}
