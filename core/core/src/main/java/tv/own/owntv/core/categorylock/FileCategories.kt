package tv.own.owntv.core.categorylock

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
    private val server: ServerPlaces,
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

    /**
     * The categories of those [paths] that are a download or a recording, on this device or on a server;
     * any other file has none. A file that fits several titles of different categories is [ItemCategory.Unresolved].
     */
    suspend fun ofPaths(paths: Collection<String>): Map<String, ItemCategory> {
        val wanted = paths.toHashSet()
        val listed = withContext(Dispatchers.IO) { wanted.mapNotNull { path -> server.listedPlace(path)?.let { path to it } } }
        val found = HashMap<String, ItemCategory>()
        suspend fun note(stored: String, category: suspend () -> ItemCategory) {
            val fits = if (stored in wanted) listOf(stored) else if (listed.isEmpty()) emptyList() else withContext(Dispatchers.IO) {
                server.savedPlace(stored)?.let { saved -> listed.filter { isSavedFile(saved, it.second) }.map { it.first } }.orEmpty()
            }
            if (fits.isEmpty()) return
            val its = category()
            for (path in fits) found[path] = found[path]?.takeIf { it != its }?.let { ItemCategory.Unresolved } ?: its
        }
        for (row in downloadDao.withFile()) row.filePath?.let { note(it) { of(row) } }
        for (row in recordingDao.withFile()) row.filePath?.let { note(it) { of(row) } }
        return found
    }
}

/** Where files are on the saved servers. */
interface ServerPlaces {
    /** The folders and the name [stored] was sent to, under its server's root; null for a file on this device. */
    fun savedPlace(stored: String): List<String>?

    /** The folders, the server's root included, and the name of a file a server listed; null for any other. */
    fun listedPlace(location: String): List<String>?
}

/** The number a server file gets when its name was taken: `Name (2).ext`. */
private val COPY_NUMBER = Regex(""" \(\d{1,2}\)(?=(\.[^.]*)?$)""")

/**
 * Whether the file at [listed] on a server is the one saved to [saved]: the same name and the same folders,
 * as far as both are known, since one server can be entered with another root or address.
 */
internal fun isSavedFile(saved: List<String>, listed: List<String>): Boolean {
    if (saved.isEmpty() || listed.isEmpty()) return false
    val name = listed.last()
    if (!name.equals(saved.last(), ignoreCase = true) && !name.replace(COPY_NUMBER, "").equals(saved.last(), ignoreCase = true)) return false
    return saved.dropLast(1).asReversed().zip(listed.dropLast(1).asReversed()).all { (a, b) -> a.equals(b, ignoreCase = true) }
}
