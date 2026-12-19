package tv.own.owntv.core.metadata

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import kotlinx.coroutines.CancellationException

class ImdbRatingsWorker(
    context: Context,
    params: WorkerParameters,
    private val importer: ImdbRatingsImporter,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        setProgress(workDataOf(KEY_STAGE to STAGE_DOWNLOADING))
        val count = importer.refresh { imported ->
            setProgress(workDataOf(KEY_STAGE to STAGE_IMPORTING, KEY_IMPORTED_COUNT to imported))
        }
        Log.i(TAG, "IMDb ratings refreshed rows=$count")
        Result.success(
            workDataOf(
                KEY_RATING_COUNT to count,
                KEY_COMPLETED_AT to System.currentTimeMillis(),
            ),
        )
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Log.w(TAG, "IMDb ratings refresh failed", failure)
        if (inputData.getBoolean(KEY_MANUAL_REFRESH, false)) {
            Result.failure(workDataOf(KEY_COMPLETED_AT to System.currentTimeMillis()))
        } else {
            Result.retry()
        }
    }

    companion object {
        const val WORK_NAME = "imdb-ratings-refresh"
        const val KEY_MANUAL_REFRESH = "manualRefresh"
        const val KEY_STAGE = "stage"
        const val KEY_IMPORTED_COUNT = "importedCount"
        const val KEY_RATING_COUNT = "ratingCount"
        const val KEY_COMPLETED_AT = "completedAt"
        const val STAGE_DOWNLOADING = "downloading"
        const val STAGE_IMPORTING = "importing"
        private const val TAG = "ImdbRatingsWorker"
    }
}
