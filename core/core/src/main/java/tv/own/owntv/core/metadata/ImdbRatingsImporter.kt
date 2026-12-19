package tv.own.owntv.core.metadata

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import tv.own.owntv.core.database.dao.MetadataDao
import java.io.IOException

/** Downloads into the staging table and atomically switches table names after a complete import. */
class ImdbRatingsImporter(
    private val client: OkHttpClient,
    private val metadataDao: MetadataDao,
    private val effectiveRatingScheduler: EffectiveRatingScheduler,
) {
    suspend fun refresh(onProgress: suspend (Long) -> Unit = {}): Long {
        metadataDao.clearImdbRatingStaging()
        var swapped = false
        var imported = 0L
        try {
            val call = client.newCall(Request.Builder().url(DATASET_URL).get().build())
            val cancellation = currentCoroutineContext().job.invokeOnCompletion { cause ->
                if (cause is kotlinx.coroutines.CancellationException) call.cancel()
            }
            val count = try {
                withContext(kotlinx.coroutines.Dispatchers.IO) {
                    call.execute().use { response ->
                        if (!response.isSuccessful) throw IOException("IMDb dataset request failed: HTTP ${response.code}")
                        val body = response.body ?: throw IOException("IMDb dataset response was empty")
                        ImdbRatingsParser.parse(body.byteStream()) { rows ->
                            metadataDao.insertImdbRatingBatch(rows)
                            imported += rows.size
                            onProgress(imported)
                        }
                    }
                }
            } finally {
                cancellation.dispose()
            }
            if (count == 0L) throw IOException("IMDb dataset contained no ratings with at least 100 votes")
            currentCoroutineContext().ensureActive()
            metadataDao.activateStagingRatings()
            effectiveRatingScheduler.enqueueAll()
            swapped = true
            return count
        } finally {
            if (!swapped) withContext(NonCancellable) { metadataDao.clearImdbRatingStaging() }
        }
    }

    companion object {
        const val DATASET_URL = "https://datasets.imdbws.com/title.ratings.tsv.gz"
    }
}
