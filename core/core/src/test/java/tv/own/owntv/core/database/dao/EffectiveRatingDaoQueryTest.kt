package tv.own.owntv.core.database.dao

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING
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

    @Test
    fun `every ranked list carries the vote floor and the unique tie-breaker`() {
        listOf(
            rankedMoviesSql(listOf(1L, 2L)),
            rankedMoviesInCategorySql(7L),
            rankedSeriesSql(listOf(1L)),
            rankedSeriesInCategorySql(7L),
        ).forEach { sql ->
            assertTrue(sql, sql.contains("rating_source = 'IMDB'") && sql.contains("rating_source = 'TMDB'"))
            assertTrue(sql, sql.contains(">= $MIN_IMDB_VOTES_FOR_RANKING) OR") || sql.contains(">= $MIN_IMDB_VOTES_FOR_RANKING)"))
            assertTrue(sql, sql.contains(">= $MIN_TMDB_VOTES_FOR_RANKING"))
            assertFalse("unbound limit left in: $sql", sql.contains(":min"))
            assertTrue(sql, sql.trim().endsWith("id ASC"))
        }
    }

    @Test
    fun `ranked lists are scoped to their sources or category`() {
        assertTrue(rankedMoviesSql(listOf(1L, 2L)).contains("m.sourceId IN (1,2)"))
        assertTrue(rankedMoviesInCategorySql(7L).contains("m.categoryId = 7"))
        assertTrue(rankedSeriesSql(listOf(3L)).contains("s.sourceId IN (3)"))
        assertTrue(rankedSeriesInCategorySql(7L).contains("s.categoryId = 7"))
    }

    @Test
    fun `top rated and the paging lists share one vote floor`() {
        assertEquals(1, MOVIE_RANKED_PREDICATE.split(":minImdbVotes").size - 1)
        assertEquals(1, SERIES_RANKED_PREDICATE.split(":minTmdbVotes").size - 1)
    }
}
