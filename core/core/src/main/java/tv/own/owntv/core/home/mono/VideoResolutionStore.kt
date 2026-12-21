package tv.own.owntv.core.home.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject

/**
 * The stored real sizes ([VideoResolutionEntity]) for every screen at once: [all] is read by the Details
 * page, the hub header and the grid header without a request per card, and updates as rows are written.
 * Writes follow [VideoResolutionRules], one at a time, so a measurement and a `get_vod_info` answer
 * arriving together cannot overwrite each other in the wrong order.
 */
class VideoResolutionStore(
    private val dao: VideoResolutionDao,
    scope: CoroutineScope,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val writeLock = Mutex()

    /** Every stored row by [VideoContentKey.text] (the player's content key). */
    val all: StateFlow<Map<String, VideoResolutionEntity>> = dao.observeAll()
        .map { rows -> rows.associateBy { VideoContentKey(it.sourceId, it.contentType, it.streamId).text } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    suspend fun get(key: VideoContentKey): VideoResolutionEntity? = dao.get(key.sourceId, key.contentType, key.streamId)

    /** A size the player decoded for [key]; true when it was written. */
    suspend fun recordPlayback(key: VideoContentKey, width: Int, height: Int, allowLower: Boolean): Boolean = writeLock.withLock {
        val row = VideoResolutionRules.playbackRow(get(key), key, width, height, allowLower, clock()) ?: return@withLock false
        dao.upsert(row)
        true
    }

    /** A `get_vod_info` answer for [key] ([size] null = none in it); true when it was written. */
    suspend fun recordVodInfo(key: VideoContentKey, size: Pair<Int, Int>?): Boolean = writeLock.withLock {
        val row = VideoResolutionRules.vodInfoRow(get(key), key, size, clock()) ?: return@withLock false
        dao.upsert(row)
        true
    }
}

/** Reads the picture size from a `get_vod_info` reply. */
object XtreamVodInfo {
    /**
     * `info.video.width` × `info.video.height` (numbers or numeric text), or null when the reply has none:
     * panels send `[]` instead of an object for a missing `info` or `video`, zeros, or no JSON at all.
     */
    fun videoSize(body: String): Pair<Int, Int>? {
        val root = runCatching { JSONObject(body) }.getOrNull() ?: return null
        val video = root.optJSONObject("info")?.optJSONObject("video") ?: return null
        val width = video.dimension("width") ?: return null
        val height = video.dimension("height") ?: return null
        return width to height
    }

    private fun JSONObject.dimension(name: String): Int? =
        opt(name)?.toString()?.trim()?.toIntOrNull()?.takeIf { it > 0 }
}
