package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

class MonoLiveGridMathTest {

    private fun prog(id: Long, startMin: Int, endMin: Int) = EpgProgrammeEntity(
        id = id,
        sourceId = 1L,
        epgChannelId = "ch1",
        startMs = startMin * 60_000L,
        stopMs = endMin * 60_000L,
        title = "Show $id",
    )

    @Test
    fun `row height switches discretely between compact and expanded`() {
        assertEquals(MonoLiveMetrics.UnfocusedRowHeight, monoRowHeight(focused = false))
        assertEquals(MonoLiveMetrics.FocusedRowHeight, monoRowHeight(focused = true))
        assertTrue(monoRowHeight(true) > monoRowHeight(false))
    }

    @Test
    fun `timeline pixels per minute scales cleanly to a 90-minute visible window`() {
        assertEquals(90, MonoLiveMetrics.VisibleMinutes)
        assertEquals(216f, MonoLiveMetrics.CategoryRailWidth.value)
        assertEquals(220f, MonoLiveMetrics.LogoColumnWidth.value)
        assertEquals(5f, monoPxPerMin(450f, 90), 0.001f)
        assertEquals(4f, monoPxPerMin(0f, 90), 0.001f)
    }

    @Test
    fun `guide window aligns to half hour and spans past and future`() {
        val nowMs = 1_700_000_000_000L
        val (start, end) = monoGuideWindow(nowMs, pastHours = 2, futureDays = 3)
        assertEquals(0L, start % (30L * 60_000L))
        assertTrue(start < nowMs)
        assertTrue(end > nowMs)
        assertEquals((2L * 3_600_000L) + (3L * 86_400_000L), end - start)
    }

    @Test
    fun `programmeAt finds current slot and returns null in gap or empty list`() {
        val list = listOf(prog(1, 0, 60), prog(2, 90, 150))
        assertEquals(1L, monoProgrammeAt(list, 30 * 60_000L)?.id)
        assertNull(monoProgrammeAt(list, 75 * 60_000L))
        assertNull(monoProgrammeAt(emptyList(), 30 * 60_000L))
    }

    @Test
    fun `cursorStep moves across programmes and half-hour gaps cleanly`() {
        val list = listOf(prog(1, 0, 60), prog(2, 60, 120), prog(3, 210, 270))
        val start = 0L
        val end = 300 * 60_000L
        // From prog 1 forward -> prog 2 start
        assertEquals(60 * 60_000L, monoCursorStep(list, 15 * 60_000L, +1, start, end))
        // From prog 2 forward into 90m gap -> prog 2 stop (120m)
        assertEquals(120 * 60_000L, monoCursorStep(list, 70 * 60_000L, +1, start, end))
        // Across empty EPG -> 30-min steps clamped within window
        assertEquals(30 * 60_000L, monoCursorStep(emptyList(), 0L, +1, start, end))
        assertEquals(0L, monoCursorStep(emptyList(), 10 * 60_000L, -1, start, end))
    }
}
