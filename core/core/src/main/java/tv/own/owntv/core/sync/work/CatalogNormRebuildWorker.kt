package tv.own.owntv.core.sync.work

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import tv.own.owntv.core.catalog.CatalogNormRebuilder
import tv.own.owntv.core.catalog.NormRebuildOutcome
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.sync.SyncActivityTracker

/**
 * Brings the derived title fields of stored movies and series up to the current rule version, in the
 * background and without network (see [CatalogNormRebuilder]). Steps aside while any sync runs and comes
 * back later; the work list is "rows below the version", so every pass resumes where the last one ended.
 * When it finishes after changing or stamping rows, Now Trending is re-matched, because that was
 * paused while rows of different versions existed.
 */
class CatalogNormRebuildWorker(
    context: Context,
    params: WorkerParameters,
    private val rebuilder: CatalogNormRebuilder,
    private val epgRebuilder: tv.own.owntv.core.epg.EpgNormRebuilder,
    private val syncActivity: SyncActivityTracker,
    private val scheduler: CatalogSyncScheduler,
    private val sourceDao: SourceDao,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val outcome = runCatching { rebuilder.run { syncActivity.active.value.isNotEmpty() } }
            .getOrElse {
                // The rows keep their old version, so a retry loses nothing.
                Log.w(TAG, "norm rebuild failed — retrying later", it)
                return Result.retry()
            }
        when (outcome) {
            is NormRebuildOutcome.Paused -> {
                Log.i(TAG, "paused for a sync changed=${outcome.rowsChanged} stamped=${outcome.rowsStamped}")
                scheduler.enqueueNormRebuild(RETRY_DELAY_MINUTES, next = true)
            }
            is NormRebuildOutcome.Complete -> {
                Log.i(TAG, "complete changed=${outcome.rowsChanged} stamped=${outcome.rowsStamped}")
                if (outcome.rowsChanged + outcome.rowsStamped > 0) rematchTrending()
            }
        }
        if (outcome is NormRebuildOutcome.Complete) {
            val epg = runCatching { epgRebuilder.run { syncActivity.active.value.isNotEmpty() } }
                .getOrElse {
                    Log.w(TAG, "guide name rebuild failed — retrying later", it)
                    return Result.retry()
                }
            if (epg == null) scheduler.enqueueNormRebuild(RETRY_DELAY_MINUTES, next = true)
        }
        return Result.success()
    }

    private suspend fun rematchTrending() {
        runCatching { sourceDao.allSourceIds().forEach { scheduler.enqueueTrendingRefresh(it) } }
            .onFailure { Log.w(TAG, "trending re-match enqueue failed", it) }
    }

    companion object {
        private const val TAG = "CatalogNormRebuild"
        const val WORK_NAME = "catalog-norm-rebuild"
        private const val RETRY_DELAY_MINUTES = 5L
    }
}
