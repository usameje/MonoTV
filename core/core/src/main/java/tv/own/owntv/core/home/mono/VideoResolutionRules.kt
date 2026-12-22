package tv.own.owntv.core.home.mono

/**
 * How a real picture size becomes the quality ladder the badges use (5 = 8K, 4 = 4K, 3 = 1080p, 2 = 720p,
 * 1 = SD, the same ladder core reads from a title), and which stored size wins.
 *
 * A size is classified by the higher of its width tier and its height tier, so a scope film (1920 × 800)
 * is still 1080p and a 4:3 one (1440 × 1080) too. Each threshold sits about 2 % under the standard size, so
 * a slightly cropped encode (3832 wide) keeps its tier. There is no QHD badge: 2560 × 1440 counts as 1080p.
 */
object VideoResolutionRules {
    const val RANK_8K = 5
    const val RANK_4K = 4
    const val RANK_FHD = 3
    const val RANK_HD = 2
    const val RANK_SD = 1

    private const val WIDTH_8K = 7600
    private const val WIDTH_4K = 3800
    private const val WIDTH_FHD = 1900
    private const val WIDTH_HD = 1260
    private const val HEIGHT_8K = 4230
    private const val HEIGHT_4K = 2100
    private const val HEIGHT_FHD = 1060
    private const val HEIGHT_HD = 700

    /** The ladder rank of a [width] × [height] picture; SD for anything under 720p. */
    fun rank(width: Int, height: Int): Int = maxOf(widthRank(width), heightRank(height))

    private fun widthRank(width: Int): Int = when {
        width >= WIDTH_8K -> RANK_8K
        width >= WIDTH_4K -> RANK_4K
        width >= WIDTH_FHD -> RANK_FHD
        width >= WIDTH_HD -> RANK_HD
        else -> RANK_SD
    }

    private fun heightRank(height: Int): Int = when {
        height >= HEIGHT_8K -> RANK_8K
        height >= HEIGHT_4K -> RANK_4K
        height >= HEIGHT_FHD -> RANK_FHD
        height >= HEIGHT_HD -> RANK_HD
        else -> RANK_SD
    }

    /**
     * The rank a badge shows: a stored real size (measured, else the panel's `get_vod_info`) over the rank
     * read from the title. A real SD size gives SD, so no badge even when the title says 4K. The CAM/TS rule
     * (no quality badge on a cinema recording) stays in the badge resolver.
     */
    fun qualityRank(titleRank: Int, stored: VideoResolutionEntity?): Int =
        storedRank(stored) ?: titleRank

    /**
     * The row to write for a size the player decoded, or null to write nothing: zero sizes and the same
     * value are ignored. Over an earlier measurement, a smaller size is written only when [allowLower]
     * (it held long enough to be the stream's real size, not an adaptive stream's first rung).
     */
    fun playbackRow(
        existing: VideoResolutionEntity?,
        key: VideoContentKey,
        width: Int,
        height: Int,
        allowLower: Boolean,
        now: Long,
    ): VideoResolutionEntity? {
        if (width <= 0 || height <= 0) return null
        if (existing != null && existing.origin == VideoResolutionOrigin.PLAYBACK) {
            if (existing.width == width && existing.height == height) return null
            val smaller = width.toLong() * height <= existing.width.toLong() * existing.height
            if (smaller && !allowLower) return null
        }
        return VideoResolutionEntity(key.sourceId, key.contentType, key.streamId, width, height, VideoResolutionOrigin.PLAYBACK, now)
    }

    /** Whether `get_vod_info` may still be asked: only while nothing at all is stored (an empty answer is remembered). */
    fun needsVodInfo(existing: VideoResolutionEntity?): Boolean = existing == null

    /**
     * The row for a `get_vod_info` answer ([size] null = it had none), or null when something is stored
     * already: a measured size always wins, and an answer is never replaced by another.
     */
    fun vodInfoRow(existing: VideoResolutionEntity?, key: VideoContentKey, size: Pair<Int, Int>?, now: Long): VideoResolutionEntity? {
        if (!needsVodInfo(existing)) return null
        val (w, h) = size?.takeIf { it.first > 0 && it.second > 0 } ?: (0 to 0)
        val origin = if (w > 0) VideoResolutionOrigin.VOD_INFO else VideoResolutionOrigin.VOD_INFO_EMPTY
        return VideoResolutionEntity(key.sourceId, key.contentType, key.streamId, w, h, origin, now)
    }

    /** The rank of a stored real size, or null when the row has none. */
    fun storedRank(stored: VideoResolutionEntity?): Int? = stored?.takeIf { it.hasSize() }?.let { rank(it.width, it.height) }

    private fun VideoResolutionEntity.hasSize(): Boolean =
        width > 0 && height > 0 && (origin == VideoResolutionOrigin.PLAYBACK || origin == VideoResolutionOrigin.VOD_INFO)
}

/**
 * The player's content key split into the table's key (`sourceId:MOVIE:streamId`, see
 * [tv.own.owntv.core.player.enginePinKey]). Films, episodes and live channels have one.
 */
data class VideoContentKey(val sourceId: Long, val contentType: String, val streamId: String) {
    /** The same text as the player's content key, used as the map key of [VideoResolutionStore.all]. */
    val text: String get() = "$sourceId:$contentType:$streamId"

    companion object {
        const val MOVIE = "MOVIE"
        const val EPISODE = "EPISODE"

        /** A live channel by its provider's own id; measured by [LiveQualityRecorder], never by [VideoResolutionRecorder]. */
        const val LIVE = "LIVE"

        /** A film's, episode's or live channel's key; null for catch-up, audio, a URL key or a row without a stream id. */
        fun parse(contentKey: String?): VideoContentKey? {
            val parts = contentKey?.split(':', limit = 3) ?: return null
            if (parts.size != 3) return null
            val sourceId = parts[0].toLongOrNull()?.takeIf { it >= 0 } ?: return null
            val type = parts[1].takeIf { it == MOVIE || it == EPISODE || it == LIVE } ?: return null
            val streamId = parts[2].takeIf { it.isNotBlank() } ?: return null
            return VideoContentKey(sourceId, type, streamId)
        }

        fun movie(sourceId: Long, streamId: String?): VideoContentKey? =
            streamId?.takeIf { it.isNotBlank() }?.let { VideoContentKey(sourceId, MOVIE, it) }
    }
}
