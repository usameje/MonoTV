package tv.own.owntv.core.jellyfin

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/** Only its name matters: the one an older version stored with a queued report. The app must not run it. */
class JellyfinProgressWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        ran = true
        return Result.failure()
    }

    companion object {
        @Volatile var ran = false
    }
}
