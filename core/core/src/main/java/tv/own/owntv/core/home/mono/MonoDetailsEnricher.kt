package tv.own.owntv.core.home.mono

import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.MetadataRepository
import java.util.concurrent.ConcurrentHashMap

/**
 * Background work a Details page starts when it opens, never when a card is only focused, and never
 * more than once per title in a run of the app, whatever TMDB answers.
 */
class MonoDetailsEnricher(private val metadata: MetadataRepository) {
    private val trailerTried: MutableSet<String> = ConcurrentHashMap.newKeySet()

    /**
     * [row] holds trailer keys cached before languages were stored: fetch that one title again. Returns the
     * new row, or null when nothing changed (not old, already tried, or TMDB failed or was unreachable).
     */
    suspend fun refreshLegacyTrailers(row: MetadataCacheEntity?): MetadataCacheEntity? {
        if (row == null || !TrailerLanguages.isLegacy(row.trailerKey)) return null
        if (!trailerTried.add("${row.type}:${row.tmdbId}")) return null
        return try {
            metadata.refreshLegacyTrailers(row)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        }
    }
}
