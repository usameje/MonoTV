package tv.own.owntv.core.database.dao

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.paging.PagingSource
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING

data class EffectiveRatingCandidate(
    @ColumnInfo(name = "itemId") val itemId: Long,
    @ColumnInfo(name = "providerRating") val providerRating: Double?,
    @ColumnInfo(name = "tmdbRating") val tmdbRating: Double?,
    @ColumnInfo(name = "imdbRatingX10") val imdbRatingX10: Int?,
)

data class EffectiveRatingUpdate(
    val itemId: Long,
    val ratingX10: Int?,
    val source: String,
)

@Dao
interface EffectiveRatingDao {
    @Query(
        "WITH mapped AS (" +
            "SELECT m.id, m.rating AS providerRating, " +
            "COALESCE(" +
            "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
            "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1), " +
            "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
            "('movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name), " +
            "'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name) || ':kids') " +
            "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), " +
            "m.providerTmdbId) AS tmdbId, " +
            "(SELECT x.imdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
            "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1) AS externalImdbId " +
            "FROM movies m WHERE m.id > :afterId AND (:sourceId IS NULL OR m.sourceId = :sourceId) " +
            "AND (:itemId IS NULL OR m.id = :itemId) " +
            "AND (:tmdbId IS NULL OR COALESCE(" +
            "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = m.sourceId AND x.contentType = 'MOVIE' " +
            "AND x.streamId = COALESCE(NULLIF(m.remoteId, ''), 'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name)) LIMIT 1), " +
            "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
            "('movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name), " +
            "'movie:' || m.sourceId || ':' || COALESCE(m.remoteId, m.name) || ':kids') " +
            "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), m.providerTmdbId) = :tmdbId) " +
            "ORDER BY m.id LIMIT :limit" +
            ") " +
            "SELECT mapped.id AS itemId, mapped.providerRating AS providerRating, " +
            "(SELECT c.rating FROM metadata_cache c WHERE c.tmdbId = mapped.tmdbId AND c.type = 'movie' " +
            "ORDER BY c.updatedAt DESC LIMIT 1) AS tmdbRating, " +
            "(SELECT r.ratingX10 FROM imdb_ratings r WHERE r.imdbId = COALESCE(mapped.externalImdbId, " +
            "(SELECT CAST(SUBSTR(c.imdbId, 3) AS INTEGER) FROM metadata_cache c " +
            "WHERE c.tmdbId = mapped.tmdbId AND c.type = 'movie' ORDER BY c.updatedAt DESC LIMIT 1)) LIMIT 1) AS imdbRatingX10 " +
            "FROM mapped ORDER BY mapped.id",
    )
    suspend fun movieRatingBatch(
        afterId: Long,
        sourceId: Long?,
        itemId: Long?,
        tmdbId: Int?,
        limit: Int,
    ): List<EffectiveRatingCandidate>

    @Query(
        "WITH mapped AS (" +
            "SELECT s.id, s.rating AS providerRating, " +
            "COALESCE(" +
            "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
            "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1), " +
            "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
            "('tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name), " +
            "'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name) || ':kids') " +
            "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), " +
            "s.providerTmdbId) AS tmdbId, " +
            "(SELECT x.imdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
            "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1) AS externalImdbId " +
            "FROM series s WHERE s.id > :afterId AND (:sourceId IS NULL OR s.sourceId = :sourceId) " +
            "AND (:itemId IS NULL OR s.id = :itemId) " +
            "AND (:tmdbId IS NULL OR COALESCE(" +
            "(SELECT x.tmdbId FROM media_external_ids x WHERE x.sourceId = s.sourceId AND x.contentType = 'SERIES' " +
            "AND x.streamId = COALESCE(NULLIF(s.remoteId, ''), 'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name)) LIMIT 1), " +
            "(SELECT mm.tmdbId FROM metadata_match mm WHERE mm.localKey IN " +
            "('tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name), " +
            "'tv:' || s.sourceId || ':' || COALESCE(s.remoteId, s.name) || ':kids') " +
            "AND mm.tmdbId IS NOT NULL ORDER BY mm.updatedAt DESC LIMIT 1), s.providerTmdbId) = :tmdbId) " +
            "ORDER BY s.id LIMIT :limit" +
            ") " +
            "SELECT mapped.id AS itemId, mapped.providerRating AS providerRating, " +
            "(SELECT c.rating FROM metadata_cache c WHERE c.tmdbId = mapped.tmdbId AND c.type = 'tv' " +
            "ORDER BY c.updatedAt DESC LIMIT 1) AS tmdbRating, " +
            "(SELECT r.ratingX10 FROM imdb_ratings r WHERE r.imdbId = COALESCE(mapped.externalImdbId, " +
            "(SELECT CAST(SUBSTR(c.imdbId, 3) AS INTEGER) FROM metadata_cache c " +
            "WHERE c.tmdbId = mapped.tmdbId AND c.type = 'tv' ORDER BY c.updatedAt DESC LIMIT 1)) LIMIT 1) AS imdbRatingX10 " +
            "FROM mapped ORDER BY mapped.id",
    )
    suspend fun seriesRatingBatch(
        afterId: Long,
        sourceId: Long?,
        itemId: Long?,
        tmdbId: Int?,
        limit: Int,
    ): List<EffectiveRatingCandidate>

    /** Highest rated among the titles with enough votes to be ranked (see `RankingVotes`). */
    @Query(
        "SELECT * FROM movies m WHERE m.sourceId IN (:sourceIds) AND m.effective_rating_x10 IS NOT NULL AND (" +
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
            "AND c.voteCount IS NOT NULL ORDER BY c.updatedAt DESC LIMIT 1) >= :minTmdbVotes)) " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY + " LIMIT :limit",
    )
    suspend fun topRankedMovies(
        sourceIds: List<Long>,
        limit: Int,
        minImdbVotes: Int = MIN_IMDB_VOTES_FOR_RANKING,
        minTmdbVotes: Int = MIN_TMDB_VOTES_FOR_RANKING,
    ): List<MovieEntity>

    /** Highest rated among the titles with enough votes to be ranked (see `RankingVotes`). */
    @Query(
        "SELECT * FROM series s WHERE s.sourceId IN (:sourceIds) AND s.effective_rating_x10 IS NOT NULL AND (" +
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
            "AND c.voteCount IS NOT NULL ORDER BY c.updatedAt DESC LIMIT 1) >= :minTmdbVotes)) " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY + " LIMIT :limit",
    )
    suspend fun topRankedSeries(
        sourceIds: List<Long>,
        limit: Int,
        minImdbVotes: Int = MIN_IMDB_VOTES_FOR_RANKING,
        minTmdbVotes: Int = MIN_TMDB_VOTES_FOR_RANKING,
    ): List<SeriesEntity>

    @Query(MOVIE_EFFECTIVE_RATING_UPDATE)
    suspend fun setMovieRating(itemId: Long, ratingX10: Int?, source: String)

    @Query(SERIES_EFFECTIVE_RATING_UPDATE)
    suspend fun setSeriesRating(itemId: Long, ratingX10: Int?, source: String)

    @Transaction
    suspend fun setMovieRatings(updates: List<EffectiveRatingUpdate>) {
        updates.forEach { setMovieRating(it.itemId, it.ratingX10, it.source) }
    }

    @Transaction
    suspend fun setSeriesRatings(updates: List<EffectiveRatingUpdate>) {
        updates.forEach { setSeriesRating(it.itemId, it.ratingX10, it.source) }
    }

    @Query("SELECT COUNT(*) FROM movies WHERE sourceId = :sourceId AND effective_rating_x10 >= :minimum")
    suspend fun countMoviesAtOrAbove(sourceId: Long, minimum: Int): Int

    @Query("SELECT COUNT(*) FROM series WHERE sourceId = :sourceId AND effective_rating_x10 >= :minimum")
    suspend fun countSeriesAtOrAbove(sourceId: Long, minimum: Int): Int

    @Query(
        "SELECT * FROM movies WHERE sourceId IN (:sourceIds) AND effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingMoviesAtOrAbove(sourceIds: List<Long>, minimum: Int, searchKey: String): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM movies WHERE categoryId = :categoryId AND effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingMoviesInCategoryAtOrAbove(categoryId: Long, minimum: Int, searchKey: String): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM movies m INNER JOIN custom_category_members c ON c.itemId = m.id " +
            "AND c.profileId = :profileId AND c.mediaType = 'MOVIE' AND c.contextKey = :contextKey " +
            "WHERE m.sourceId IN (:sourceIds) AND m.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR m.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + MOVIE_EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingCustomMoviesAtOrAbove(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM series WHERE sourceId IN (:sourceIds) AND effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingSeriesAtOrAbove(sourceIds: List<Long>, minimum: Int, searchKey: String): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT * FROM series WHERE categoryId = :categoryId AND effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingSeriesInCategoryAtOrAbove(categoryId: Long, minimum: Int, searchKey: String): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT * FROM series s INNER JOIN custom_category_members c ON c.itemId = s.id " +
            "AND c.profileId = :profileId AND c.mediaType = 'SERIES' AND c.contextKey = :contextKey " +
            "WHERE s.sourceId IN (:sourceIds) AND s.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR s.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + SERIES_EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingCustomSeriesAtOrAbove(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT m.* FROM movies m INNER JOIN favorites f ON f.itemId = m.id AND f.mediaType = 'MOVIE' " +
            "LEFT JOIN content_order o ON o.itemId = m.id AND o.profileId = :profileId " +
            "AND o.mediaType = 'MOVIE' AND o.contextKey = :contextKey " +
            "WHERE f.profileId = :profileId AND m.sourceId IN (:sourceIds) AND m.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR m.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY CASE WHEN o.position IS NULL THEN 1 ELSE 0 END, o.position, f.addedAt DESC",
    )
    fun pagingFavoriteMoviesAtOrAbove(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT m.* FROM movies m INNER JOIN watch_history h ON h.itemId = m.id AND h.mediaType = 'MOVIE' " +
            "WHERE h.profileId = :profileId AND m.sourceId IN (:sourceIds) AND m.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR m.nameKey LIKE '%' || :searchKey || '%') ORDER BY h.watchedAt DESC",
    )
    fun pagingMovieHistoryAtOrAbove(
        profileId: Long,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN favorites f ON f.itemId = s.id AND f.mediaType = 'SERIES' " +
            "LEFT JOIN content_order o ON o.itemId = s.id AND o.profileId = :profileId " +
            "AND o.mediaType = 'SERIES' AND o.contextKey = :contextKey " +
            "WHERE f.profileId = :profileId AND s.sourceId IN (:sourceIds) AND s.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR s.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY CASE WHEN o.position IS NULL THEN 1 ELSE 0 END, o.position, f.addedAt DESC",
    )
    fun pagingFavoriteSeriesAtOrAbove(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN watch_history h ON h.itemId = s.id AND h.mediaType = 'SERIES' " +
            "WHERE h.profileId = :profileId AND s.sourceId IN (:sourceIds) AND s.effective_rating_x10 >= :minimum " +
            "AND (:searchKey = '' OR s.nameKey LIKE '%' || :searchKey || '%') ORDER BY h.watchedAt DESC",
    )
    fun pagingSeriesHistoryAtOrAbove(
        profileId: Long,
        sourceIds: List<Long>,
        minimum: Int,
        searchKey: String,
    ): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT * FROM movies WHERE sourceId IN (:sourceIds) " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingMoviesByRating(sourceIds: List<Long>, searchKey: String): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM movies WHERE categoryId = :categoryId " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingMoviesInCategoryByRating(categoryId: Long, searchKey: String): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT m.* FROM movies m INNER JOIN custom_category_members c ON c.itemId = m.id " +
            "AND c.profileId = :profileId AND c.mediaType = 'MOVIE' AND c.contextKey = :contextKey " +
            "WHERE m.sourceId IN (:sourceIds) AND (:searchKey = '' OR m.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + MOVIE_EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingCustomMoviesByRating(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        searchKey: String,
    ): PagingSource<Int, MovieEntity>

    @Query(
        "SELECT * FROM series WHERE sourceId IN (:sourceIds) " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingSeriesByRating(sourceIds: List<Long>, searchKey: String): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT * FROM series WHERE categoryId = :categoryId " +
            "AND (:searchKey = '' OR nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingSeriesInCategoryByRating(categoryId: Long, searchKey: String): PagingSource<Int, SeriesEntity>

    @Query(
        "SELECT s.* FROM series s INNER JOIN custom_category_members c ON c.itemId = s.id " +
            "AND c.profileId = :profileId AND c.mediaType = 'SERIES' AND c.contextKey = :contextKey " +
            "WHERE s.sourceId IN (:sourceIds) AND (:searchKey = '' OR s.nameKey LIKE '%' || :searchKey || '%') " +
            "ORDER BY " + SERIES_EFFECTIVE_RATING_ORDER_BY,
    )
    fun pagingCustomSeriesByRating(
        profileId: Long,
        contextKey: String,
        sourceIds: List<Long>,
        searchKey: String,
    ): PagingSource<Int, SeriesEntity>
}
