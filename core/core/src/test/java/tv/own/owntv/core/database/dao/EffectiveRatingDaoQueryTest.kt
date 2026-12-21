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
            rankedMoviesInCategorySql(7L, "x"),
            rankedCustomMoviesSql(1L, "ctx", listOf(1L), "x"),
            rankedSeriesSql(listOf(1L)),
            rankedSeriesInCategorySql(7L),
            rankedCustomSeriesSql(1L, "ctx", listOf(1L)),
        ).map { it.sql }.forEach { sql ->
            assertTrue(sql, sql.contains("rating_source = 'IMDB'") && sql.contains("rating_source = 'TMDB'"))
            assertTrue(sql, sql.contains(">= $MIN_IMDB_VOTES_FOR_RANKING)"))
            assertTrue(sql, sql.contains(">= $MIN_TMDB_VOTES_FOR_RANKING)"))
            assertFalse("unbound limit left in: $sql", sql.contains(":min"))
            assertTrue(sql, sql.trim().endsWith("id ASC"))
        }
    }

    @Test
    fun `ranked lists order by the floor but never filter by it`() {
        listOf(rankedMoviesSql(listOf(1L)), rankedSeriesInCategorySql(7L), rankedCustomMoviesSql(1L, "c", listOf(1L))).map { it.sql }
            .forEach { sql ->
                val where = sql.substringAfter(" WHERE ").substringBefore(" ORDER BY ")
                val order = sql.substringAfter(" ORDER BY ")
                assertFalse("floor in WHERE: $sql", where.contains("rating_source"))
                assertTrue(order, order.startsWith("CASE WHEN (") && order.contains(") THEN 0 ELSE 1 END, "))
            }
    }

    @Test
    fun `a minimum rating narrows the ranked list and keeps its order`() {
        val sql = rankedMoviesSql(listOf(1L), minimumX10 = 70).sql
        assertTrue(sql, sql.contains("m.effective_rating_x10 >= 70"))
        assertFalse(rankedMoviesSql(listOf(1L)).sql.contains("effective_rating_x10 >="))
    }

    @Test
    fun `ranked lists are scoped to their sources, category or custom category`() {
        assertTrue(rankedMoviesSql(listOf(1L, 2L)).sql.contains("m.sourceId IN (1,2)"))
        assertTrue(rankedMoviesInCategorySql(7L).sql.contains("m.categoryId = 7"))
        assertTrue(rankedSeriesSql(listOf(3L)).sql.contains("s.sourceId IN (3)"))
        assertTrue(rankedSeriesInCategorySql(7L).sql.contains("s.categoryId = 7"))
        val custom = rankedCustomSeriesSql(5L, "ctx", listOf(3L))
        assertTrue(custom.sql.contains("custom_category_members"))
        assertEquals(listOf<Any>(5L, "ctx"), custom.args)
    }

    @Test
    fun `search text is bound, never inlined, and a blank one adds nothing`() {
        val searched = rankedMoviesInCategorySql(7L, "bad'; DROP")
        assertFalse(searched.sql.contains("DROP"))
        assertEquals(listOf<Any>("bad'; DROP"), searched.args)
        assertEquals(1, searched.sql.count { it == '?' })
        val blank = rankedMoviesSql(listOf(1L), "  ")
        assertEquals(emptyList<Any>(), blank.args)
        assertFalse(blank.sql.contains("nameKey LIKE"))
        val custom = rankedCustomMoviesSql(1L, "ctx", listOf(1L), "ab")
        assertEquals(listOf<Any>(1L, "ctx", "ab"), custom.args)
        assertEquals(3, custom.sql.count { it == '?' })
    }

    @Test
    fun `top rated and the paging lists share one vote floor`() {
        assertEquals(1, MOVIE_RANKED_PREDICATE.split(":minImdbVotes").size - 1)
        assertEquals(1, SERIES_RANKED_PREDICATE.split(":minTmdbVotes").size - 1)
    }
}
