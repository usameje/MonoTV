package tv.own.owntv.core.metadata

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException

class ImdbRatingsWorker(
    context: Context,
    params: WorkerParameters,
    private val importer: ImdbRatingsImporter,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val count = importer.refresh()
        Log.i(TAG, "IMDb ratings refreshed rows=$count")
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Log.w(TAG, "IMDb ratings refresh failed; retrying", failure)
        Result.retry()
    }

    companion object {
        const val WORK_NAME = "imdb-ratings-refresh"
        private const val TAG = "ImdbRatingsWorker"
    }
}
