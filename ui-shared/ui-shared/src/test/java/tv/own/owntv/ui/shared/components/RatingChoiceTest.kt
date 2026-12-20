package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RatingChoiceTest {
    @Test
    fun `imdb then tmdb then provider by default`() {
        assertEquals(9.1 to RatingSource.IMDB, chooseRating(9.1, 8.4, 7.8))
        assertEquals(8.4 to RatingSource.TMDB, chooseRating(null, 8.4, 7.8))
        assertEquals(7.8 to RatingSource.PROVIDER, chooseRating(null, null, 7.8))
    }

    @Test
    fun `tmdb wins swaps imdb and tmdb only`() {
        assertEquals(8.4 to RatingSource.TMDB, chooseRating(9.1, 8.4, 7.8, tmdbWins = true))
        assertEquals(9.1 to RatingSource.IMDB, chooseRating(9.1, null, 7.8, tmdbWins = true))
        assertEquals(7.8 to RatingSource.PROVIDER, chooseRating(null, null, 7.8, tmdbWins = true))
    }

    @Test
    fun `invalid scores are skipped`() {
        assertEquals(8.4 to RatingSource.TMDB, chooseRating(0.0, 8.4, 7.8))
        assertEquals(7.8 to RatingSource.PROVIDER, chooseRating(Double.NaN, -1.0, 7.8))
        assertEquals(7.8 to RatingSource.PROVIDER, chooseRating(11.0, Double.POSITIVE_INFINITY, 7.8))
    }

    @Test
    fun `no rating gives null so the badge is hidden`() {
        assertEquals(null to RatingSource.PROVIDER, chooseRating(null, null, null))
        assertEquals(null to RatingSource.PROVIDER, chooseRating(0.0, 0.0, Double.NaN, tmdbWins = true))
    }

    @Test
    fun `score is formatted with one decimal and a western digit`() {
        assertEquals("8.9", formatScore(8.9, java.util.Locale.forLanguageTag("ar")))
        assertEquals("7.0", formatScore(7.0, java.util.Locale.US))
    }
}
