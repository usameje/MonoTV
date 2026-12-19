package tv.own.owntv.core.metadata

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow
import java.util.concurrent.TimeUnit

class ImdbRatingsScheduler(context: Context) {
    private val appContext = context.applicationContext

    fun schedulePeriodic() {
        val request = PeriodicWorkRequestBuilder<ImdbRatingsWorker>(REFRESH_INTERVAL_DAYS, TimeUnit.DAYS)
            .setConstraints(unmeteredConstraints())
            .addTag(ImdbRatingsWorker.WORK_NAME)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            ImdbRatingsWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request,
        )
        val resolver = PeriodicWorkRequestBuilder<ImdbExternalIdResolverWorker>(1, TimeUnit.DAYS)
            .setConstraints(unmeteredConstraints())
            .addTag(ImdbExternalIdResolverWorker.WORK_NAME)
            .build()
        WorkManager.getInstance(appContext).enqueueUniquePeriodicWork(
            ImdbExternalIdResolverWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            resolver,
        )
        EffectiveRatingScheduler(appContext).enqueueBackfill()
    }

    fun enqueueManualRefresh() {
        val request = OneTimeWorkRequestBuilder<ImdbRatingsWorker>()
            .setInputData(workDataOf(ImdbRatingsWorker.KEY_MANUAL_REFRESH to true))
            .setConstraints(connectedConstraints())
            .addTag(ImdbRatingsWorker.WORK_NAME)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(
            MANUAL_WORK_NAME,
            ExistingWorkPolicy.KEEP,
            request,
        )
    }

    fun observeManualRefresh(): Flow<List<androidx.work.WorkInfo>> =
        WorkManager.getInstance(appContext).getWorkInfosForUniqueWorkFlow(MANUAL_WORK_NAME)

    private fun unmeteredConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.UNMETERED)
        .build()

    private fun connectedConstraints() = Constraints.Builder()
        .setRequiredNetworkType(NetworkType.CONNECTED)
        .build()

    companion object {
        const val REFRESH_INTERVAL_DAYS = 14L
        const val MANUAL_WORK_NAME = "${ImdbRatingsWorker.WORK_NAME}-manual"
    }
}
