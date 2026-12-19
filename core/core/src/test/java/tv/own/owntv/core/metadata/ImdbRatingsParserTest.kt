package tv.own.owntv.core.metadata

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ImdbRatingsParserTest {
    @Test
    fun `streams only valid titles with at least one hundred votes in bounded batches`() = runBlocking {
        val input = gzip(
            "tconst\taverageRating\tnumVotes\n" +
                "tt0111161\t9.3\t2500000\n" +
                "tt0000002\t8.1\t99\n" +
                "tt0000003\tbad\t1000\n" +
                "bad\t8.0\t300\n" +
                "tt0000004\t7.7\t100\n" +
                "tt0000005\t8.19\t100\n",
        )
        val rows = mutableListOf<tv.own.owntv.core.database.entity.ImdbRatingStagingEntity>()
        var maximumBatch = 0

        val count = ImdbRatingsParser.parse(input) { batch ->
            maximumBatch = maxOf(maximumBatch, batch.size)
            rows += batch
        }

        assertEquals(3L, count)
        assertEquals(listOf(111161L, 4L, 5L), rows.map { it.imdbId })
        assertEquals(listOf(93, 77, 82), rows.map { it.ratingX10 })
        assertEquals(listOf(2_500_000L, 100L, 100L), rows.map { it.votes })
        assertTrue(maximumBatch <= ImdbRatingsParser.BATCH_SIZE)
    }

    @Test
    fun `rejects invalid IMDb id suffixes`() {
        assertEquals(null, ImdbRatingsParser.parseImdbId("tt"))
        assertEquals(null, ImdbRatingsParser.parseImdbId("tt1x"))
        assertEquals(null, ImdbRatingsParser.parseImdbId("tt999999999999999999999"))
        assertEquals(111161L, ImdbRatingsParser.parseImdbId("tt0111161"))
    }

    private fun gzip(text: String): ByteArrayInputStream {
        val bytes = ByteArrayOutputStream()
        GZIPOutputStream(bytes).bufferedWriter(Charsets.UTF_8).use { it.write(text) }
        return ByteArrayInputStream(bytes.toByteArray())
    }
}
