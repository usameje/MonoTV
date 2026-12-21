package tv.own.owntv.core.database.dao

import androidx.paging.PagingSource
import androidx.room.RoomRawQuery
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING

/**
 * The lists behind every "Highest rated" sort (Movies and Series, TV and phone): best effective rating
 * first among the titles with enough votes to rank (the vote floor of `RankingVotes`, the same as the
 * "Top rated" row). Titles that do not qualify (a provider-only rating, too few votes, no vote count)
 * are still listed, after every qualifying title, never hidden. Scopes: all sources, one category, one
 * custom category; each takes an optional name search and an optional minimum rating.
 *
 * They are raw queries observed on their own tables only. A plain `@Query` would also watch
 * `metadata_cache` and the rating tables the vote floor reads, which the grid writes while you move
 * focus, and every focus move would then refresh the list under the cursor. The effective rating is
 * what the rebuilder writes to `movies` / `series` when a rating or its votes change.
 */
internal class RankedSql(val sql: String, val args: List<Any>) {
    fun toRoom() = RoomRawQuery(sql) { statement ->
        args.forEachIndexed { index, arg ->
            when (arg) {
                is Long -> statement.bindLong(index + 1, arg)
                is String -> statement.bindText(index + 1, arg)
                else -> throw IllegalArgumentException(arg.toString())
            }
        }
    }
}

private fun floor(predicate: String): String = predicate
    .replace(":minImdbVotes", MIN_IMDB_VOTES_FOR_RANKING.toString())
    .replace(":minTmdbVotes", MIN_TMDB_VOTES_FOR_RANKING.toString())

/** Ids are `Long`s, so inlining them leaves nothing to escape; the search text is bound. */
private fun ranked(
    select: String,
    alias: String,
    predicate: String,
    orderBy: String,
    scope: String,
    scopeArgs: List<Any>,
    searchKey: String,
    minimumX10: Int?,
): RankedSql {
    val search = if (searchKey.isBlank()) "" else " AND " + alias + ".nameKey LIKE '%' || ? || '%'"
    val minimum = if (minimumX10 == null) "" else " AND " + alias + ".effective_rating_x10 >= " + minimumX10
    // Qualifying titles first (0), everything else after them (1); inside each group best rating first.
    val qualifies = "CASE WHEN (" + floor(predicate) + ") THEN 0 ELSE 1 END"
    return RankedSql(
        select + " WHERE " + scope + minimum + search + " ORDER BY " + qualifies + ", " + orderBy,
        scopeArgs + listOfNotNull(searchKey.takeIf { it.isNotBlank() }),
    )
}

private fun ids(sourceIds: List<Long>) = sourceIds.joinToString(",")

private const val MOVIES = "SELECT m.* FROM movies m"
private const val SERIES = "SELECT s.* FROM series s"
private const val MOVIE_CUSTOM = MOVIES +
    " INNER JOIN custom_category_members c ON c.itemId = m.id AND c.profileId = ? AND c.mediaType = 'MOVIE' AND c.contextKey = ?"
private const val SERIES_CUSTOM = SERIES +
    " INNER JOIN custom_category_members c ON c.itemId = s.id AND c.profileId = ? AND c.mediaType = 'SERIES' AND c.contextKey = ?"

internal fun rankedMoviesSql(sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null) =
    ranked(MOVIES, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.sourceId IN (" + ids(sourceIds) + ")", emptyList(), searchKey, minimumX10)

internal fun rankedMoviesInCategorySql(categoryId: Long, searchKey: String = "", minimumX10: Int? = null) =
    ranked(MOVIES, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.categoryId = " + categoryId, emptyList(), searchKey, minimumX10)

internal fun rankedCustomMoviesSql(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null) =
    ranked(MOVIE_CUSTOM, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.sourceId IN (" + ids(sourceIds) + ")", listOf(profileId, contextKey), searchKey, minimumX10)

internal fun rankedSeriesSql(sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null) =
    ranked(SERIES, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.sourceId IN (" + ids(sourceIds) + ")", emptyList(), searchKey, minimumX10)

internal fun rankedSeriesInCategorySql(categoryId: Long, searchKey: String = "", minimumX10: Int? = null) =
    ranked(SERIES, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.categoryId = " + categoryId, emptyList(), searchKey, minimumX10)

internal fun rankedCustomSeriesSql(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null) =
    ranked(SERIES_CUSTOM, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.sourceId IN (" + ids(sourceIds) + ")", listOf(profileId, contextKey), searchKey, minimumX10)

fun MovieDao.rankedPaging(sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, MovieEntity> =
    pagingRanked(rankedMoviesSql(sourceIds, searchKey, minimumX10).toRoom())

fun MovieDao.rankedPagingInCategory(categoryId: Long, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, MovieEntity> =
    pagingRanked(rankedMoviesInCategorySql(categoryId, searchKey, minimumX10).toRoom())

fun MovieDao.rankedPagingCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, MovieEntity> =
    pagingRankedCustom(rankedCustomMoviesSql(profileId, contextKey, sourceIds, searchKey, minimumX10).toRoom())

fun SeriesDao.rankedPaging(sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, SeriesEntity> =
    pagingRanked(rankedSeriesSql(sourceIds, searchKey, minimumX10).toRoom())

fun SeriesDao.rankedPagingInCategory(categoryId: Long, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, SeriesEntity> =
    pagingRanked(rankedSeriesInCategorySql(categoryId, searchKey, minimumX10).toRoom())

fun SeriesDao.rankedPagingCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "", minimumX10: Int? = null): PagingSource<Int, SeriesEntity> =
    pagingRankedCustom(rankedCustomSeriesSql(profileId, contextKey, sourceIds, searchKey, minimumX10).toRoom())
