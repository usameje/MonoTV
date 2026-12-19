package tv.own.owntv.core.metadata

import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import kotlin.math.roundToInt
import java.io.BufferedReader
import java.io.BufferedInputStream
import java.io.InputStream
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream

/** Streams IMDb's official ratings TSV into bounded batches; never buffers the compressed or plain file. */
internal object ImdbRatingsParser {
    const val BATCH_SIZE = 1_000
    private const val CHECK_CANCEL_EVERY_LINES = 128
    private const val EXPECTED_HEADER = "tconst\taverageRating\tnumVotes"

    suspend fun parse(
        input: InputStream,
        onBatch: suspend (List<ImdbRatingStagingEntity>) -> Unit,
    ): Long {
        val batch = ArrayList<ImdbRatingStagingEntity>(BATCH_SIZE)
        var accepted = 0L
        val reader = BufferedReader(
            InputStreamReader(
                GZIPInputStream(BufferedInputStream(input, 32 * 1024), 32 * 1024),
                Charsets.UTF_8,
            ),
            32 * 1024,
        )
        reader.use {
            require(it.readLine() == EXPECTED_HEADER) { "Unexpected IMDb ratings TSV header" }
            var lineNumber = 0
            while (true) {
                if (lineNumber++ % CHECK_CANCEL_EVERY_LINES == 0) currentCoroutineContext().ensureActive()
                val line = it.readLine() ?: break
                val fields = line.split('\t', limit = 3)
                if (fields.size != 3) continue
                val imdbId = parseImdbId(fields[0]) ?: continue
                val rating = fields[1].toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.0..10.0 } ?: continue
                val votes = fields[2].toLongOrNull()?.takeIf { it >= 100 } ?: continue
                batch += ImdbRatingStagingEntity(imdbId, (rating * 10.0).roundToInt(), votes)
                accepted++
                if (batch.size == BATCH_SIZE) {
                    onBatch(batch.toList())
                    batch.clear()
                }
            }
            if (batch.isNotEmpty()) onBatch(batch.toList())
        }
        return accepted
    }

    internal fun parseImdbId(value: String): Long? {
        if (!value.startsWith("tt") || value.length <= 2) return null
        val suffix = value.substring(2)
        if (!suffix.all(Char::isDigit)) return null
        return suffix.toLongOrNull()?.takeIf { it > 0 }
    }
}
