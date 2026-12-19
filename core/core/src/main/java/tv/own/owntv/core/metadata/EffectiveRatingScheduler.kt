package tv.own.owntv.core.metadata

import android.content.Context
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import tv.own.owntv.core.model.MediaType

open class EffectiveRatingScheduler(context: Context) {
    private val appContext = context.applicationContext

    fun enqueueAll() = enqueue(ALL_WORK_NAME, workDataOf())

    fun enqueueBackfill() = enqueue(BACKFILL_WORK_NAME, workDataOf(EffectiveRatingWorker.KEY_BACKFILL to true))

    fun enqueueSource(sourceId: Long) =
        enqueue("effective-rating-source-$sourceId", workDataOf(EffectiveRatingWorker.KEY_SOURCE_ID to sourceId))

    open fun enqueueItem(mediaType: MediaType, itemId: Long) = enqueue(
        "effective-rating-${mediaType.name.lowercase()}-$itemId",
        workDataOf(
            EffectiveRatingWorker.KEY_MEDIA_TYPE to mediaType.name,
            EffectiveRatingWorker.KEY_ITEM_ID to itemId,
        ),
    )

    open fun enqueueTmdbId(mediaType: MediaType, tmdbId: Int) = enqueue(
        "effective-rating-${mediaType.name.lowercase()}-tmdb-$tmdbId",
        workDataOf(
            EffectiveRatingWorker.KEY_MEDIA_TYPE to mediaType.name,
            EffectiveRatingWorker.KEY_TMDB_ID to tmdbId,
        ),
    )

    private fun enqueue(name: String, data: androidx.work.Data) {
        val request = OneTimeWorkRequestBuilder<EffectiveRatingWorker>()
            .setInputData(data)
            .addTag(WORK_TAG)
            .build()
        WorkManager.getInstance(appContext).enqueueUniqueWork(name, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
    }

    companion object {
        private const val ALL_WORK_NAME = "effective-rating-all"
        private const val BACKFILL_WORK_NAME = "effective-rating-backfill"
        const val WORK_TAG = "effective-rating-materialization"
    }
}
