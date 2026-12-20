package tv.own.owntv.core.database.dao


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
 * `RankingVotes` constants in `RankedPaging.kt`. Alias `m` / `s`.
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
