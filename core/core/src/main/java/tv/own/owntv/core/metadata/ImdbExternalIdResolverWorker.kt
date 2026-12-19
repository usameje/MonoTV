package tv.own.owntv.core.metadata

import android.content.Context
import android.util.Log
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ProcessLifecycleOwner
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import tv.own.owntv.core.database.dao.MetadataDao

class ImdbExternalIdResolverWorker(
    context: Context,
    params: WorkerParameters,
    private val dao: MetadataDao,
    private val settings: tv.own.owntv.core.settings.SettingsRepository,
    private val tmdb: TmdbProvider,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        return try {
        if (ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            return Result.retry()
        }
        if (settings.metadataConfig().tmdbApiKey.isBlank()) return Result.success()
        val now = System.currentTimeMillis()
        val preferences = applicationContext.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
        val day = now / DAY_MS
        val count = if (preferences.getLong(DAY_KEY, -1) == day) preferences.getInt(COUNT_KEY, 0) else 0
        val remaining = MAX_REQUESTS_PER_DAY - count
        if (remaining <= 0) return Result.success()
        val rows = dao.unresolvedExternalIds(now - RETRY_AFTER_MS, minOf(MAX_REQUESTS_PER_RUN, remaining))
        var requests = count
        for (row in rows) {
            if (isStopped || ProcessLifecycleOwner.get().lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
                return Result.retry()
            }
            if (row.contentType !in CONTENT_TYPES) {
                dao.markExternalIdAttempted(row.sourceId, row.contentType, row.streamId, System.currentTimeMillis())
                continue
            }
            val tmdbId = row.tmdbId ?: continue
            requests++
            check(preferences.edit().putLong(DAY_KEY, day).putInt(COUNT_KEY, requests).commit()) {
                "Could not persist IMDb resolver request limit"
            }
            val type = if (row.contentType == "MOVIE") MetadataType.MOVIE else MetadataType.TV
            val imdbId = tmdb.externalImdbId(tmdbId, type)
            val numericId = ImdbRatingsParser.parseImdbId(imdbId.orEmpty())
            if (numericId != null) {
                dao.saveResolvedImdbId(row.sourceId, row.contentType, row.streamId, numericId, System.currentTimeMillis())
            } else {
                dao.markExternalIdAttempted(row.sourceId, row.contentType, row.streamId, System.currentTimeMillis())
            }
            delay(REQUEST_INTERVAL_MS)
        }
        Log.i(TAG, "IMDb external IDs resolved requests=${requests - count} remaining=${rows.size}")
        Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: Exception) {
            Log.w(TAG, "IMDb external ID resolution failed; retrying", failure)
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "imdb-external-id-resolution"
        private const val TAG = "ImdbIdResolver"
        private const val PREFERENCES = "imdb_external_id_resolver"
        private const val DAY_KEY = "request_day"
        private const val COUNT_KEY = "request_count"
        private const val DAY_MS = 24 * 60 * 60 * 1000L
        private const val RETRY_AFTER_MS = DAY_MS
        private const val REQUEST_INTERVAL_MS = 1_000L
        private const val MAX_REQUESTS_PER_DAY = 2_000
        private const val MAX_REQUESTS_PER_RUN = 1_000
        private val CONTENT_TYPES = setOf("MOVIE", "SERIES")
    }
}
