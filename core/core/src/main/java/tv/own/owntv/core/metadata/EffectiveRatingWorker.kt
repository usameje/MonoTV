package tv.own.owntv.core.metadata

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.CancellationException
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository

class EffectiveRatingWorker(
    context: Context,
    params: WorkerParameters,
    private val rebuilder: EffectiveRatingRebuilder,
    private val settings: SettingsRepository,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val backfill = inputData.getBoolean(KEY_BACKFILL, false)
        if (backfill && settings.effectiveRatingIndexVersion() >= EFFECTIVE_RATING_INDEX_VERSION) {
            return Result.success()
        }

        val itemId = inputData.getLong(KEY_ITEM_ID, -1L)
        val sourceId = inputData.getLong(KEY_SOURCE_ID, -1L)
        val tmdbId = inputData.getInt(KEY_TMDB_ID, -1)
        val mediaType = inputData.getString(KEY_MEDIA_TYPE)?.let { MediaType.valueOf(it) }
        when {
            itemId >= 0 && mediaType != null -> rebuilder.rebuildItem(mediaType, itemId)
            tmdbId > 0 && mediaType != null -> rebuilder.rebuildTmdbId(tmdbId, mediaType)
            sourceId >= 0 -> rebuilder.rebuildSource(sourceId)
            else -> rebuilder.rebuildAll()
        }
        if (backfill) settings.markEffectiveRatingIndexBuilt(EFFECTIVE_RATING_INDEX_VERSION)
        Result.success()
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (failure: Exception) {
        Log.w(TAG, "Effective rating refresh failed", failure)
        Result.retry()
    }

    companion object {
        const val KEY_BACKFILL = "effectiveRatingBackfill"
        const val KEY_SOURCE_ID = "sourceId"
        const val KEY_ITEM_ID = "itemId"
        const val KEY_MEDIA_TYPE = "mediaType"
        const val KEY_TMDB_ID = "tmdbId"
        const val EFFECTIVE_RATING_INDEX_VERSION = 2
        private const val TAG = "EffectiveRatingWorker"
    }
}
