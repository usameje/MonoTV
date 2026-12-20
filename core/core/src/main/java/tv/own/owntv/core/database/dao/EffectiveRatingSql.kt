package tv.own.owntv.core.database.dao

import androidx.room.RoomRawQuery
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING

internal const val EFFECTIVE_RATING_ORDER_BY = "effective_rating_x10 DESC, nameKey ASC, id ASC"
internal const val MOVIE_EFFECTIVE_RATING_ORDER_BY = "m.effective_rating_x10 DESC, m.nameKey ASC, m.id ASC"
internal const val SERIES_EFFECTIVE_RATING_ORDER_BY = "s.effective_rating_x10 DESC, s.nameKey ASC, s.id ASC"

internal const val MOVIE_EFFECTIVE_RATING_UPDATE =
    "UPDATE movies SET effective_rating_x10 = :ratingX10, rating_source = :source " +
        "WHERE id = :itemId AND (effective_rating_x10 IS NOT :ratingX10 OR rating_source IS NOT :source)"

internal const val SERIES_EFFECTIVE_RATING_UPDATE =
    "UPDATE series SET effective_rating_x10 = :ratingX10, rating_source = :source " +
        "WHERE id = :itemId AND (effective_rating_x10 IS NOT :ratingX10 OR rating_source IS NOT :source)"

/**
 * The vote floor of every ranked list ("Top rated", and each "Highest rated" sort): a title ranks only
 * with enough IMDb votes (rating from IMDb) or TMDB votes (rating from TMDB). Provider-only ratings
 * never rank. `:minImdbVotes` / `:minTmdbVotes` are bound by `topRanked*`, and replaced by the
 * `RankingVotes` constants in [rankedPagingSql]. Alias `m` / `s`.
 */
internal const val MOVIE_RANKED_PREDICATE =
    "m.effective_rating_x10 IS NOT NULL AND (" +
        "(m.rating_source = 'IMDB' AND (SELECT r.votes FROM imdb_ratings r WHERE r.imdbId = COALESCE(" +
        "(SELECT x.imdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
        "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1), " +
        "(SELECT CAST(SUBSTR(c.imdbId, 3) AS INTEGER) FROM metadata_cache c WHERE c.type = 'movie' AND c.tmdbId = COALESCE(" +
        "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
        "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1), " +
        "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
        "('movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name), " +
        "'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name) || ':kids') " +
        "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), m.providerTmdbId) " +
        "ORDER BY c.updatedAt DESC LIMIT 1))) >= :minImdbVotes) " +
        "OR (m.rating_source = 'TMDB' AND (SELECT c.voteCount FROM metadata_cache c WHERE c.type = 'movie' AND c.tmdbId = COALESCE(" +
        "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
        "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1), " +
        "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
        "('movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name), " +
        "'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name) || ':kids') " +
        "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), m.providerTmdbId) " +
        "AND c.voteCount IS NOT NULL ORDER BY c.updatedAt DESC LIMIT 1) >= :minTmdbVotes))"

internal const val SERIES_RANKED_PREDICATE =
    "s.effective_rating_x10 IS NOT NULL AND (" +
        "(s.rating_source = 'IMDB' AND (SELECT r.votes FROM imdb_ratings r WHERE r.imdbId = COALESCE(" +
        "(SELECT x.imdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
        "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1), " +
        "(SELECT CAST(SUBSTR(c.imdbId, 3) AS INTEGER) FROM metadata_cache c WHERE c.type = 'tv' AND c.tmdbId = COALESCE(" +
        "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
        "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1), " +
        "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
        "('tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name), " +
        "'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name) || ':kids') " +
        "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), s.providerTmdbId) " +
        "ORDER BY c.updatedAt DESC LIMIT 1))) >= :minImdbVotes) " +
        "OR (s.rating_source = 'TMDB' AND (SELECT c.voteCount FROM metadata_cache c WHERE c.type = 'tv' AND c.tmdbId = COALESCE(" +
        "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
        "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1), " +
        "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
        "('tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name), " +
        "'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name) || ':kids') " +
        "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), s.providerTmdbId) " +
        "AND c.voteCount IS NOT NULL ORDER BY c.updatedAt DESC LIMIT 1) >= :minTmdbVotes))"


/**
 * The ranked list behind a "Highest rated" sort: [predicate] (the vote floor) with the `RankingVotes`
 * limits inlined, best first. Inlined ids are `Long`s, so there is nothing to escape.
 *
 * It is a raw query, observed on its own table only. A plain `@Query` would also watch `metadata_cache`
 * and the rating tables the vote floor reads, which the grid writes while you move focus, and every focus
 * move would refresh the list under the cursor. The effective rating (`movies` / `series`) is what the
 * rebuilder writes when a rating or its votes change.
 */
internal fun rankedPagingSql(table: String, alias: String, predicate: String, scope: String, orderBy: String): String {
    val floor = predicate
        .replace(":minImdbVotes", MIN_IMDB_VOTES_FOR_RANKING.toString())
        .replace(":minTmdbVotes", MIN_TMDB_VOTES_FOR_RANKING.toString())
    return "SELECT $alias.* FROM $table $alias WHERE $scope AND $floor ORDER BY $orderBy"
}

internal fun rankedMoviesSql(sourceIds: List<Long>): String =
    rankedPagingSql("movies", "m", MOVIE_RANKED_PREDICATE, "m.sourceId IN (${sourceIds.joinToString(",")})", MOVIE_EFFECTIVE_RATING_ORDER_BY)

internal fun rankedMoviesInCategorySql(categoryId: Long): String =
    rankedPagingSql("movies", "m", MOVIE_RANKED_PREDICATE, "m.categoryId = $categoryId", MOVIE_EFFECTIVE_RATING_ORDER_BY)

internal fun rankedSeriesSql(sourceIds: List<Long>): String =
    rankedPagingSql("series", "s", SERIES_RANKED_PREDICATE, "s.sourceId IN (${sourceIds.joinToString(",")})", SERIES_EFFECTIVE_RATING_ORDER_BY)

internal fun rankedSeriesInCategorySql(categoryId: Long): String =
    rankedPagingSql("series", "s", SERIES_RANKED_PREDICATE, "s.categoryId = $categoryId", SERIES_EFFECTIVE_RATING_ORDER_BY)

internal fun rankedQuery(sql: String) = RoomRawQuery(sql)
