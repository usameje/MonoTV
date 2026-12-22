package tv.own.owntv.features.live

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.live.mono.monoStepTime

/** START, Back and the way to the category list. */
class LiveStepsTest {
    private val minute = 60_000L
    private val now = 1_000 * minute
    private fun programme(from: Long, to: Long) = EpgProgrammeEntity(sourceId = 1, epgChannelId = "a", startMs = now + from * minute, stopMs = now + to * minute, title = "North $from")

    private val ended = programme(-60, -10)
    private val current = programme(-10, 30)
    private val next = programme(30, 60)
    private val later = programme(60, 120)
    private val all = listOf(ended, current, next, later)

    private fun place(cursor: Long, programme: EpgProgrammeEntity?) = LiveSteps.placeOf(now + cursor * minute, programme, now)

    @Test
    fun `the programme tells where the cursor is`() {
        assertEquals(CursorPlace.NOW, place(0, current))
        assertEquals("the start of a long programme is still now", CursorPlace.NOW, place(-10, current))
        assertEquals(CursorPlace.EARLIER, place(-30, ended))
        assertEquals(CursorPlace.LATER, place(30, next))
        assertEquals(CursorPlace.NOW, place(0, null))
        assertEquals(CursorPlace.LATER, place(30, null))
        assertEquals(CursorPlace.EARLIER, place(-30, null))
    }

    @Test
    fun `START leaves for the list from now and from earlier`() {
        assertEquals(LiveExit.CATEGORY_LIST, LiveSteps.onStart(CursorPlace.NOW))
        assertEquals(LiveExit.CATEGORY_LIST, LiveSteps.onStart(CursorPlace.EARLIER))
        assertEquals(LiveExit.STEP_BACK, LiveSteps.onStart(CursorPlace.LATER))
    }

    @Test
    fun `START leaves also when the programme ended while waiting`() {
        // The cursor stood in what was on; twenty minutes later that programme is over.
        val waited = LiveSteps.placeOf(now + 20 * minute, current, now + 40 * minute)
        assertEquals(CursorPlace.EARLIER, waited)
        assertEquals(LiveExit.CATEGORY_LIST, LiveSteps.onStart(waited))
    }

    @Test
    fun `from later START comes to now in a few steps and then to the list, with and without a guide`() {
        for (guide in listOf(all, emptyList(), listOf(ended), listOf(later))) {
            var cursor = now + 90 * minute
            var steps = 0
            while (LiveSteps.onStart(LiveSteps.placeOf(cursor, guide.firstOrNull { cursor in it.startMs until it.stopMs }, now)) == LiveExit.STEP_BACK) {
                cursor = monoStepTime(guide, cursor, -1, now - 120 * minute, now + 600 * minute, now)
                assertTrue("never before now", cursor >= now)
                assertTrue("gets there", ++steps < 10)
            }
            assertEquals(now, cursor)
        }
    }

    @Test
    fun `END from an earlier time stops at now`() {
        assertEquals(now, monoStepTime(all, now - 30 * minute, 1, now - 120 * minute, now + 600 * minute, now))
        assertEquals(next.startMs, monoStepTime(all, now, 1, now - 120 * minute, now + 600 * minute, now))
    }

    @Test
    fun `Back goes to now, then to the list, then to the tabs`() {
        assertEquals(LiveExit.NOW, LiveSteps.onBack(inGrid = true, CursorPlace.LATER))
        assertEquals(LiveExit.NOW, LiveSteps.onBack(inGrid = true, CursorPlace.EARLIER))
        assertEquals(LiveExit.CATEGORY_LIST, LiveSteps.onBack(inGrid = true, CursorPlace.NOW))
        CursorPlace.entries.forEach { assertEquals(LiveExit.TABS, LiveSteps.onBack(inGrid = false, it)) }
    }

    @Test
    fun `focus waits for rows and never enters an empty or closed list`() {
        assertEquals(GridEntry.ENTER, LiveSteps.enterGrid(target = 3, loading = false))
        assertEquals(GridEntry.WAIT, LiveSteps.enterGrid(target = null, loading = true))
        assertEquals(GridEntry.CATEGORY_LIST, LiveSteps.enterGrid(target = null, loading = false))
    }

    private class FakeList(override val selectedRow: Int?, val shows: Boolean = true, val takes: Boolean = true) : CategoryListPort {
        val log = mutableListOf<String>()
        override suspend fun show(row: Int): Boolean { log += "show $row"; return shows }
        override fun focusRow(row: Int): Boolean { log += "row $row"; return takes }
        override fun focusSearch(): Boolean { log += "search"; return true }
    }

    @Test
    fun `the chosen category is shown before it is focused`() = runBlocking {
        val list = FakeList(70)
        assertTrue(focusCategory(list))
        assertEquals(listOf("show 70", "row 70"), list.log)
    }

    @Test
    fun `the search field takes focus when the category cannot`() = runBlocking {
        for (list in listOf(FakeList(null), FakeList(4, shows = false), FakeList(4, takes = false))) {
            assertTrue(focusCategory(list))
            assertEquals("search", list.log.last())
            assertFalse(list.log.dropLast(1).contains("search"))
        }
    }
}
