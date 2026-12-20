package tv.own.owntv.core.database.dao

import androidx.paging.PagingSource
import androidx.room.RoomRawQuery
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING

/**
 * The lists behind every "Highest rated" sort (Movies and Series, TV and phone): best effective rating
 * first, and only titles with enough votes to rank (the vote floor of `RankingVotes`, the same as the
 * "Top rated" row). Scopes: all sources, one category, one custom category; each takes an optional
 * name search.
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
): RankedSql {
    val search = if (searchKey.isBlank()) "" else " AND " + alias + ".nameKey LIKE '%' || ? || '%'"
    return RankedSql(
        select + " WHERE " + scope + " AND " + floor(predicate) + search + " ORDER BY " + orderBy,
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

internal fun rankedMoviesSql(sourceIds: List<Long>, searchKey: String = "") =
    ranked(MOVIES, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.sourceId IN (" + ids(sourceIds) + ")", emptyList(), searchKey)

internal fun rankedMoviesInCategorySql(categoryId: Long, searchKey: String = "") =
    ranked(MOVIES, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.categoryId = " + categoryId, emptyList(), searchKey)

internal fun rankedCustomMoviesSql(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "") =
    ranked(MOVIE_CUSTOM, "m", MOVIE_RANKED_PREDICATE, MOVIE_EFFECTIVE_RATING_ORDER_BY, "m.sourceId IN (" + ids(sourceIds) + ")", listOf(profileId, contextKey), searchKey)

internal fun rankedSeriesSql(sourceIds: List<Long>, searchKey: String = "") =
    ranked(SERIES, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.sourceId IN (" + ids(sourceIds) + ")", emptyList(), searchKey)

internal fun rankedSeriesInCategorySql(categoryId: Long, searchKey: String = "") =
    ranked(SERIES, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.categoryId = " + categoryId, emptyList(), searchKey)

internal fun rankedCustomSeriesSql(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = "") =
    ranked(SERIES_CUSTOM, "s", SERIES_RANKED_PREDICATE, SERIES_EFFECTIVE_RATING_ORDER_BY, "s.sourceId IN (" + ids(sourceIds) + ")", listOf(profileId, contextKey), searchKey)

fun MovieDao.rankedPaging(sourceIds: List<Long>, searchKey: String = ""): PagingSource<Int, MovieEntity> =
    pagingRanked(rankedMoviesSql(sourceIds, searchKey).toRoom())

fun MovieDao.rankedPagingInCategory(categoryId: Long, searchKey: String = ""): PagingSource<Int, MovieEntity> =
    pagingRanked(rankedMoviesInCategorySql(categoryId, searchKey).toRoom())

fun MovieDao.rankedPagingCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = ""): PagingSource<Int, MovieEntity> =
    pagingRankedCustom(rankedCustomMoviesSql(profileId, contextKey, sourceIds, searchKey).toRoom())

fun SeriesDao.rankedPaging(sourceIds: List<Long>, searchKey: String = ""): PagingSource<Int, SeriesEntity> =
    pagingRanked(rankedSeriesSql(sourceIds, searchKey).toRoom())

fun SeriesDao.rankedPagingInCategory(categoryId: Long, searchKey: String = ""): PagingSource<Int, SeriesEntity> =
    pagingRanked(rankedSeriesInCategorySql(categoryId, searchKey).toRoom())

fun SeriesDao.rankedPagingCustom(profileId: Long, contextKey: String, sourceIds: List<Long>, searchKey: String = ""): PagingSource<Int, SeriesEntity> =
    pagingRankedCustom(rankedCustomSeriesSql(profileId, contextKey, sourceIds, searchKey).toRoom())
