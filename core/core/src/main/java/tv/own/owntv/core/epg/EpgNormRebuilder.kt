package tv.own.owntv.core.epg

import kotlinx.coroutines.delay
import tv.own.owntv.core.database.entity.EpgNormRow

/**
 * Brings the stored `epg_channels.normName/normId` up to [EpgMatcher.NORM_VERSION] after a rule change
 * (no schema change: the version it last finished is one number in the settings). Same shape as the
 * title rebuild: batches of [batchSize] rows, a rest of [pauseMs] between them, [shouldPause] asked before
 * every batch (a running sync), only rows whose names change are written, and it resumes by itself because
 * the version is stored only when the last row is done.
 */
class EpgNormRebuilder(
    private val readVersion: suspend () -> Int,
    private val writeVersion: suspend (Int) -> Unit,
    private val nextBatch: suspend (afterId: Long, limit: Int) -> List<EpgNormRow>,
    private val update: suspend (id: Long, normName: String?, normId: String?) -> Unit,
    private val version: Int = EpgMatcher.NORM_VERSION,
    private val batchSize: Int = BATCH_SIZE,
    private val pauseMs: Long = PAUSE_MS,
) {
    /** The number of rows changed, or null when paused before the end (the caller comes back later). */
    suspend fun run(shouldPause: () -> Boolean): Int? {
        if (readVersion() >= version) return 0
        var changed = 0
        var afterId = 0L
        while (true) {
            if (shouldPause()) return null
            val rows = nextBatch(afterId, batchSize)
            if (rows.isEmpty()) break
            for (row in rows) {
                val name = row.displayName?.let(EpgMatcher::normalizeForEpg)
                val id = EpgMatcher.normalizeForEpg(row.epgChannelId)
                if (name != row.normName || id != row.normId) {
                    update(row.id, name, id)
                    changed++
                }
            }
            afterId = rows.last().id
            delay(pauseMs)
        }
        writeVersion(version)
        return changed
    }

    companion object {
        const val BATCH_SIZE = 500
        const val PAUSE_MS = 1_000L
    }
}
