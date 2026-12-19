package tv.own.owntv.core.database.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.ImdbRatingEntity
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import tv.own.owntv.core.database.entity.MediaImdbRatingProjection

/** DAO for the TMDB enrichment cache. Both tables are pure caches. */
@Dao
interface MetadataDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertExternalIds(rows: List<MediaExternalIdEntity>)

    @Transaction
    suspend fun mergeExternalIds(rows: List<MediaExternalIdEntity>) {
        rows.groupBy { it.sourceId to it.contentType }.forEach { (identity, incomingRows) ->
            val incoming = incomingRows.associateBy { it.streamId }.values.toList()
            val existing = externalIds(identity.first, identity.second, incoming.map { it.streamId })
                .associateBy { it.streamId }
            val merged = incoming.map { row ->
                val old = existing[row.streamId]
                val tmdbChanged = row.tmdbId != null && old?.tmdbId != null && row.tmdbId != old.tmdbId
                row.copy(
                    tmdbId = row.tmdbId ?: old?.tmdbId,
                    imdbId = if (tmdbChanged) row.imdbId else row.imdbId ?: old?.imdbId,
                )
            }
            upsertExternalIds(merged)
        }
    }

    @Query(
        "SELECT * FROM media_external_ids " +
            "WHERE sourceId = :sourceId AND contentType = :contentType AND streamId IN (:streamIds)",
    )
    suspend fun externalIds(sourceId: Long, contentType: String, streamIds: List<String>): List<MediaExternalIdEntity>

    @Query(
        "DELETE FROM media_external_ids WHERE sourceId = :sourceId AND contentType = :contentType " +
            "AND streamId IN (:streamIds)",
    )
    suspend fun deleteExternalIds(sourceId: Long, contentType: String, streamIds: List<String>)

    @Query(
        "SELECT * FROM media_external_ids WHERE tmdbId IS NOT NULL AND imdbId IS NULL " +
            "AND updatedAt < :olderThan ORDER BY updatedAt, sourceId, contentType, streamId LIMIT :limit",
    )
    suspend fun unresolvedExternalIds(olderThan: Long, limit: Int): List<MediaExternalIdEntity>

    @Query(
        "UPDATE media_external_ids SET imdbId = :imdbId, updatedAt = :updatedAt " +
            "WHERE sourceId = :sourceId AND contentType = :contentType AND streamId = :streamId",
    )
    suspend fun saveResolvedImdbId(
        sourceId: Long,
        contentType: String,
        streamId: String,
        imdbId: Long,
        updatedAt: Long,
    )

    @Query(
        "UPDATE media_external_ids SET updatedAt = :updatedAt " +
            "WHERE sourceId = :sourceId AND contentType = :contentType AND streamId = :streamId",
    )
    suspend fun markExternalIdAttempted(sourceId: Long, contentType: String, streamId: String, updatedAt: Long)

    @Query("SELECT * FROM imdb_ratings WHERE imdbId IN (:ids)")
    suspend fun imdbRatings(ids: List<Long>): List<ImdbRatingEntity>

    @Query(
        "SELECT x.streamId AS streamId, r.ratingX10 AS ratingX10 " +
            "FROM media_external_ids x " +
            "LEFT JOIN metadata_cache c ON c.tmdbId = x.tmdbId AND c.type = " +
            "CASE WHEN :contentType = 'MOVIE' THEN 'movie' ELSE 'tv' END " +
            "INNER JOIN imdb_ratings r ON r.imdbId = COALESCE(x.imdbId, CAST(SUBSTR(c.imdbId, 3) AS INTEGER)) " +
            "WHERE x.sourceId = :sourceId AND x.contentType = :contentType AND x.streamId IN (:streamIds) " +
            "UNION " +
            "SELECT m.localKey AS streamId, r.ratingX10 AS ratingX10 " +
            "FROM metadata_match m " +
            "INNER JOIN metadata_cache c ON c.tmdbId = m.tmdbId AND c.type = " +
            "CASE WHEN :contentType = 'MOVIE' THEN 'movie' ELSE 'tv' END " +
            "INNER JOIN imdb_ratings r ON r.imdbId = CAST(SUBSTR(c.imdbId, 3) AS INTEGER) " +
            "WHERE m.localKey IN (:streamIds) AND m.tmdbId IS NOT NULL",
    )
    suspend fun imdbRatingsForStreams(
        sourceId: Long,
        contentType: String,
        streamIds: List<String>,
    ): List<MediaImdbRatingProjection>

    @Query(
        "SELECT x.streamId AS streamId, r.ratingX10 AS ratingX10 " +
            "FROM media_external_ids x " +
            "LEFT JOIN metadata_cache c ON c.tmdbId = x.tmdbId AND c.type = " +
            "CASE WHEN :contentType = 'MOVIE' THEN 'movie' ELSE 'tv' END " +
            "INNER JOIN imdb_ratings r ON r.imdbId = COALESCE(x.imdbId, CAST(SUBSTR(c.imdbId, 3) AS INTEGER)) " +
            "WHERE x.sourceId = :sourceId AND x.contentType = :contentType AND x.streamId IN (:streamIds) " +
            "UNION " +
            "SELECT m.localKey AS streamId, r.ratingX10 AS ratingX10 " +
            "FROM metadata_match m " +
            "INNER JOIN metadata_cache c ON c.tmdbId = m.tmdbId AND c.type = " +
            "CASE WHEN :contentType = 'MOVIE' THEN 'movie' ELSE 'tv' END " +
            "INNER JOIN imdb_ratings r ON r.imdbId = CAST(SUBSTR(c.imdbId, 3) AS INTEGER) " +
            "WHERE m.localKey IN (:streamIds) AND m.tmdbId IS NOT NULL",
    )
    fun observeImdbRatingsForStreams(
        sourceId: Long,
        contentType: String,
        streamIds: List<String>,
    ): Flow<List<MediaImdbRatingProjection>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertImdbRatingBatch(rows: List<ImdbRatingStagingEntity>)

    @Query("DELETE FROM imdb_ratings_staging")
    suspend fun clearImdbRatingStaging()

    @Query("DELETE FROM imdb_ratings")
    suspend fun clearImdbRatings()

    @Query(
        "INSERT INTO imdb_ratings (imdbId, ratingX10, votes) " +
            "SELECT imdbId, ratingX10, votes FROM imdb_ratings_staging",
    )
    suspend fun copyStagingRatingsToActive()

    @Transaction
    suspend fun activateStagingRatings() {
        clearImdbRatings()
        copyStagingRatingsToActive()
        clearImdbRatingStaging()
    }

    // --- local item → tmdb resolution (incl. negative cache) ---

    @Query("SELECT * FROM metadata_match WHERE localKey = :localKey LIMIT 1")
    suspend fun getMatch(localKey: String): MetadataMatchEntity?

    /**
     * Batch read — one query for a whole page of grid tiles instead of one per tile. Same reason as
     * [getCaches]: the poster fallback needs every visible item at once, not N suspend round trips.
     */
    @Query("SELECT * FROM metadata_match WHERE localKey IN (:keys)")
    suspend fun getMatches(keys: List<String>): List<MetadataMatchEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatch(match: MetadataMatchEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertMatches(matches: List<MetadataMatchEntity>)

    @Query("DELETE FROM metadata_match WHERE localKey = :localKey")
    suspend fun deleteMatch(localKey: String)

    // --- resolved TMDB metadata ---

    @Query("SELECT * FROM metadata_cache WHERE key = :key LIMIT 1")
    suspend fun getCache(key: String): MetadataCacheEntity?

    /**
     * Batch read — one query for a whole season instead of one per episode. The episode grid needs
     * every tile at once, and doing that as N suspend round trips was visible as the pictures taking a
     * moment to appear on a switch back to a season already held.
     */
    @Query("SELECT * FROM metadata_cache WHERE key IN (:keys)")
    suspend fun getCaches(keys: List<String>): List<MetadataCacheEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCache(entity: MetadataCacheEntity)

    /** Batch write — a season bundle lands ~60 rows; one transaction beats 60. */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertCaches(entities: List<MetadataCacheEntity>)

    @Query("DELETE FROM metadata_cache WHERE key = :key")
    suspend fun deleteCache(key: String)

    // --- maintenance (manual "clear metadata" / refresh) ---

    @Query("DELETE FROM metadata_cache")
    suspend fun clearCache()

    /**
     * Drop only the "searched, found nothing" rows, keeping the expensive title→tmdbId results. Used
     * whenever the conditions that produced a miss may have changed (metadata language switch, a fix to
     * the matcher) — otherwise a miss sticks around for its 7-day negative TTL.
     */
    @Query("DELETE FROM metadata_match WHERE tmdbId IS NULL")
    suspend fun clearNegativeMatches()

    /**
     * Drop cached movie/show rows that currently lack a logo and are not known to be English, so
     * non-English titles resolved before `original_language` logo fallback re-fetch once lazily.
     */
    @Query(
        "DELETE FROM metadata_cache " +
            "WHERE type IN ('movie', 'tv') " +
            "AND logoPath IS NULL " +
            "AND (originalLanguage IS NULL OR LOWER(originalLanguage) != 'en')"
    )
    suspend fun clearNonEnglishMissingLogoCache()

    // --- bounded eviction: both tables grow unbounded as the user browses a ~220k-item
    //     catalog. TTL delete rides the existing Index("updatedAt"); rows re-fetch on next focus.
    //     Run off the cold-start path (after a sync completes — ImportFinalizer.finalize). ---

    @Query("DELETE FROM metadata_cache WHERE updatedAt < :cutoff")
    suspend fun evictCacheOlderThan(cutoff: Long): Int

    @Query("DELETE FROM metadata_match WHERE updatedAt < :cutoff")
    suspend fun evictMatchesOlderThan(cutoff: Long): Int
}
