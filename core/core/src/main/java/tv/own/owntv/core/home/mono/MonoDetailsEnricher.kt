package tv.own.owntv.core.home.mono

import android.util.Log
import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.model.SourceType
import java.util.concurrent.ConcurrentHashMap

/**
 * Background work a Details page starts when it opens, never when a card is only focused, and never
 * more than once per title in a run of the app, whatever the server answers.
 */
class MonoDetailsEnricher(
    /** One title fetched again from TMDB ([MetadataRepository.completeDetails], trailers included). */
    private val complete: suspend (MetadataCacheEntity) -> MetadataCacheEntity?,
    private val resolutions: VideoResolutionStore,
    /** The playlist row of a source id (the app's own read; it holds the credentials the call needs). */
    private val sources: suspend (Long) -> SourceEntity?,
    /** One `get_vod_info` call: the picture size in the reply, or null when it has none. Throws on failure. */
    private val vodInfoSize: suspend (SourceEntity, String) -> Pair<Int, Int>?,
) {
    private val detailsTried: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val vodInfoTried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * [row] lacks runtime, age rating and vote count, or holds trailer keys cached before languages were
     * stored: fetch that one title again, all of it in one request. Returns the new row, or null when nothing
     * changed (complete, already tried, or TMDB failed or was unreachable). A fetch cut short because the
     * page closed may run again on the next open.
     */
    suspend fun completeDetails(row: MetadataCacheEntity?): MetadataCacheEntity? {
        if (row == null || !MetadataRepository.needsDetailsFetch(row, withTrailers = true)) return null
        val key = "${row.type}:${row.tmdbId}"
        if (!detailsTried.add(key)) return null
        return try {
            complete(row)
        } catch (e: CancellationException) {
            detailsTried.remove(key)
            throw e
        } catch (_: Exception) {
            null
        }
    }

    /**
     * An Xtream film with no stored size: one `get_vod_info` call, its answer stored (an empty one too, so
     * it is never asked again). A failed call is only remembered until the app restarts. Other playlist
     * types, films without a stream id and films with a stored size or answer make no request.
     */
    suspend fun fetchMovieSize(sourceId: Long, streamId: String?) {
        val key = VideoContentKey.movie(sourceId, streamId) ?: return
        if (!VideoResolutionRules.needsVodInfo(resolutions.get(key))) return
        if (!vodInfoTried.add(key.text)) return
        val source = sources(sourceId)?.takeIf { it.type == SourceType.XTREAM } ?: return
        val size = try {
            vodInfoSize(source, key.streamId)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            return
        }
        // Debug builds only, and only the size: no URL, title, playlist name or credentials.
        if (CoreBuildInfo.debug) Log.d(TAG, size?.let { "${it.first} x ${it.second}" } ?: "empty")
        resolutions.recordVodInfo(key, size)
    }

    private companion object {
        const val TAG = "MonoVodInfo"
    }
}

/**
 * Which of two copies of one title's TMDB row to show: the one written last, the stored one on a tie. An
 * in-memory copy never wins over a newer stored row (another screen may have completed it since).
 */
fun newerMetadataRow(memory: MetadataCacheEntity?, stored: MetadataCacheEntity?): MetadataCacheEntity? = when {
    memory == null -> stored
    stored == null -> memory
    stored.updatedAt >= memory.updatedAt -> stored
    else -> memory
}
