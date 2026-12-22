package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class StoredSeasonCountsTest {
    private val scope = CoroutineScope(Job() + Dispatchers.Unconfined)
    private val stored = mutableMapOf(1L to 2, 2L to 5)
    private val queries = mutableListOf<List<Long>>()
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1)

    @After fun stop() = scope.cancel()

    private fun counts(gate: CompletableDeferred<Unit>? = null) = StoredSeasonCounts(
        scope,
        read = { ids -> queries += ids; gate?.await(); ids.mapNotNull { id -> stored[id]?.let { id to it } }.toMap() },
        episodesChanged = changes,
    )

    @Test fun storedShowsHaveTheirCount_othersHaveNone_inOneQuery() {
        val counts = counts()
        counts.request(listOf(1L, 2L, 3L))
        assertEquals(mapOf(1L to 2, 2L to 5, 3L to 0), counts.counts.value)
        assertEquals(listOf(listOf(1L, 2L, 3L)), queries)
        // Known shows are not read again.
        counts.request(listOf(1L, 3L))
        assertEquals(1, queries.size)
    }

    @Test fun showsAskedForWhileAQueryRuns_shareTheNextOne() {
        val gate = CompletableDeferred<Unit>()
        val counts = counts(gate)
        counts.request(listOf(1L))
        (2L..30L).forEach { counts.request(listOf(it)) }
        gate.complete(Unit)
        assertEquals(30, counts.counts.value.size)
        assertEquals(listOf(1, 29), queries.map { it.size })
    }

    @Test fun theCountArrives_onceTheEpisodesAreStored() = runBlocking {
        val counts = counts()
        counts.request(listOf(3L))
        assertEquals(0, counts.counts.value[3L])
        stored[3L] = 2
        changes.emit(Unit)
        withTimeout(5_000) { counts.counts.first { it[3L] == 2 } }
        Unit
    }
}
