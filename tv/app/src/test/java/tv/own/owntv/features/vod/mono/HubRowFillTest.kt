package tv.own.owntv.features.vod.mono

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class HubRowFillTest {
    private val reads = mutableListOf<Int>()
    private fun row(size: Int, leavesOut: Boolean, enough: Int = 20, pick: (Int) -> Boolean) = runBlocking {
        hubRow(20, 40, leavesOut, enough, { count -> reads += count; (1..size).take(count) }) { it.filter(pick) }
    }

    @Test fun `a row fills up behind the titles left out`() {
        assertEquals((101..120).toList(), row(1_000, leavesOut = true) { it > 100 })
        assertEquals(listOf(40, 160), reads)
    }

    @Test fun `one read when nothing is left out or enough is kept`() {
        assertEquals(5, row(1_000, leavesOut = false) { it <= 5 }.size)
        assertEquals(20, row(1_000, leavesOut = true) { true }.size)
        assertEquals(5, row(1_000, leavesOut = true, enough = 5) { it <= 5 }.size)
        assertEquals(listOf(40, 40, 40), reads)
    }

    @Test fun `it stops at the end of the list and at the limit`() {
        assertEquals(0, row(50, leavesOut = true) { false }.size)
        assertEquals(listOf(40, 160), reads)
        reads.clear()
        assertEquals(0, row(10_000, leavesOut = true) { false }.size)
        assertEquals(HUB_READ_LIMIT, reads.last())
    }
}
