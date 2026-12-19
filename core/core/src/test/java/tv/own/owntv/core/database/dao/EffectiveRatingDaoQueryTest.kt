package tv.own.owntv.core.database.dao

import org.junit.Assert.assertTrue
import org.junit.Test

class EffectiveRatingDaoQueryTest {
    @Test
    fun `rating updates only target rows whose values changed`() {
        val updates = mapOf(
            "setMovieRating" to MOVIE_EFFECTIVE_RATING_UPDATE,
            "setSeriesRating" to SERIES_EFFECTIVE_RATING_UPDATE,
        )
        updates.values.forEach { query ->
            assertTrue(query, query.contains("effective_rating_x10 IS NOT :ratingX10"))
            assertTrue(query, query.contains("rating_source IS NOT :source"))
        }
    }

    @Test
    fun `all rating-sorted queries end with the unique id tie-breaker`() {
        listOf(
            EFFECTIVE_RATING_ORDER_BY,
            MOVIE_EFFECTIVE_RATING_ORDER_BY,
            SERIES_EFFECTIVE_RATING_ORDER_BY,
        ).forEach { query -> assertTrue(query, query.trim().endsWith("id ASC")) }
    }
}
