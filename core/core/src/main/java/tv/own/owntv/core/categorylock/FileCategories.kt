package tv.own.owntv.core.categorylock

import tv.own.owntv.core.customize.ItemCategory
import tv.own.owntv.core.database.dao.ChannelDao
import tv.own.owntv.core.database.dao.DownloadDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.RecordingDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.MediaType

/**
 * Which category a file on the drive belongs to, for [PlaybackGate]: a downloaded film or episode has its
 * title's, a recording its channel's, wherever it is opened from.
 */
class FileCategories(
    private val downloadDao: DownloadDao,
    private val recordingDao: RecordingDao,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val channelDao: ChannelDao,
) {
    suspend fun of(download: DownloadEntity): ItemCategory = when (download.mediaType) {
        MediaType.MOVIE -> movieDao.getById(download.itemId)?.let { ItemCategory.Found(it.categoryId) }
        MediaType.EPISODE -> seriesDao.getEpisodeById(download.itemId)
            ?.let { seriesDao.getSeriesById(it.seriesId) }
            ?.let { ItemCategory.Found(it.categoryId) }
        // Nothing else has a category to look up.
        else -> ItemCategory.Found(null)
    } ?: ItemCategory.Unresolved

    suspend fun of(recording: RecordingEntity): ItemCategory =
        channelDao.getById(recording.channelId)?.let { ItemCategory.Found(it.categoryId) } ?: ItemCategory.Unresolved

    /** The categories of those [paths] that are a download or a recording; any other file has none. */
    suspend fun ofPaths(paths: Collection<String>): Map<String, ItemCategory> {
        val wanted = paths.toHashSet()
        val found = HashMap<String, ItemCategory>()
        for (row in downloadDao.withFile()) row.filePath?.takeIf { it in wanted }?.let { found[it] = of(row) }
        for (row in recordingDao.withFile()) row.filePath?.takeIf { it in wanted }?.let { found[it] = of(row) }
        return found
    }
}
