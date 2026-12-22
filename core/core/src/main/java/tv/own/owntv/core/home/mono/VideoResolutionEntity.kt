package tv.own.owntv.core.home.mono

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

/**
 * v63 — a film's or episode's real picture size, beside the catalogue rather than in it: movie rows are
 * rewritten (REPLACE) on every sync, which would wipe a column. Keyed like the player's content key
 * (`sourceId:MOVIE:streamId`, `sourceId:EPISODE:streamId`), so the series page can use it later. A live channel
 * (`sourceId:LIVE:remoteId`) keeps the best size this device can play of it.
 * [origin] is one of [VideoResolutionOrigin]; an `EMPTY` row (0 × 0) only remembers that the panel had
 * no size, so it is not asked again. Removed with its playlist (foreign key, and explicitly).
 */
@Entity(
    tableName = "video_resolution",
    primaryKeys = ["sourceId", "contentType", "streamId"],
    foreignKeys = [
        ForeignKey(
            entity = tv.own.owntv.core.database.entity.SourceEntity::class,
            parentColumns = ["id"],
            childColumns = ["sourceId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("sourceId")],
)
data class VideoResolutionEntity(
    val sourceId: Long,
    /** `MOVIE`, `EPISODE` or `LIVE`. */
    val contentType: String,
    val streamId: String,
    val width: Int,
    val height: Int,
    val origin: String,
    val measuredAt: Long,
)

/** Where a stored size came from, best first. */
object VideoResolutionOrigin {
    /** What the player really decoded; for a live channel with several qualities the best one it can play. */
    const val PLAYBACK = "PLAYBACK"

    /** The Xtream panel's own scan (`get_vod_info` → `info.video`). */
    const val VOD_INFO = "VOD_INFO"

    /** The panel answered `get_vod_info` without a size: remembered so it is not asked on every open. */
    const val VOD_INFO_EMPTY = "VOD_INFO_EMPTY"
}

@Dao
interface VideoResolutionDao {
    @Query("SELECT * FROM video_resolution WHERE sourceId = :sourceId AND contentType = :contentType AND streamId = :streamId")
    suspend fun get(sourceId: Long, contentType: String, streamId: String): VideoResolutionEntity?

    /** Every row: one per film, episode or channel opened or played, so a small table. */
    @Query("SELECT * FROM video_resolution")
    fun observeAll(): Flow<List<VideoResolutionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(row: VideoResolutionEntity)

    @Query("DELETE FROM video_resolution WHERE sourceId = :sourceId")
    suspend fun deleteBySource(sourceId: Long)
}
