package tv.own.owntv.core.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class SyncCountersTest {
    @Test
    fun `a finished kind stays finished while the others go on`() {
        val seen = mutableListOf<ImportStage>()
        val counters = SyncCounters(SyncContentTypes(live = true, movies = true, series = true)) { seen += it }
        counters.update(SyncPhase.LIVE, 10)
        counters.finish(SyncPhase.LIVE)
        counters.update(SyncPhase.MOVIES, 3)
        assertEquals(listOf(emptySet(), setOf(SyncPhase.LIVE), setOf(SyncPhase.LIVE)), seen.map { it.finished })
        assertEquals(10, seen.last().liveProcessed)
    }
}
