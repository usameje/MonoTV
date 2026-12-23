package tv.own.owntv.core.sync.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * Stands in for a worker an older version of the app queued and this one no longer has. WorkManager
 * keeps its queue across an update and starts such a job by its old class name; it ends here at once.
 */
class RetiredWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = Result.success()

    internal companion object {
        /** The class name stored with a queued watched report to a Jellyfin server. */
        const val PROGRESS_REPORT = "tv.own.owntv.core.jellyfin.JellyfinProgressWorker"
    }
}
