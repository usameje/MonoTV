package tv.own.owntv.core.home.mono

import android.util.Log
import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.CoreBuildInfo
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import java.util.concurrent.ConcurrentHashMap

/**
 * Background work a Details page starts when it opens, never when a card is only focused, and never
 * more than once per title in a run of the app, whatever the server answers.
 */
class MonoDetailsEnricher(
    /** One title fetched again from TMDB ([tv.own.owntv.core.metadata.MetadataRepository.refreshLegacyTrailers]). */
    private val refreshTrailers: suspend (MetadataCacheEntity) -> MetadataCacheEntity?,
    private val resolutions: VideoResolutionStore,
    /** The playlist row of a source id (the app's own read; it holds the credentials the call needs). */
    private val sources: suspend (Long) -> SourceEntity?,
    /** One `get_vod_info` call: the picture size in the reply, or null when it has none. Throws on failure. */
    private val vodInfoSize: suspend (SourceEntity, String) -> Pair<Int, Int>?,
) {
    private val trailerTried: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val vodInfoTried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * [row] holds trailer keys cached before languages were stored: fetch that one title again. Returns the
     * new row, or null when nothing changed (not old, already tried, or TMDB failed or was unreachable).
     */
    suspend fun refreshLegacyTrailers(row: MetadataCacheEntity?): MetadataCacheEntity? {
        if (row == null || !TrailerLanguages.isLegacy(row.trailerKey)) return null
        if (!trailerTried.add("${row.type}:${row.tmdbId}")) return null
        return try {
            refreshTrailers(row)
        } catch (e: CancellationException) {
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
