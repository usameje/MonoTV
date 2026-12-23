package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** Where the time cursor stands, and where Back leads. */
class LiveStepsTest {
    private val minute = 60_000L
    private val now = 1_000 * minute
    private fun programme(from: Long, to: Long) = EpgProgrammeEntity(sourceId = 1, epgChannelId = "a", startMs = now + from * minute, stopMs = now + to * minute, title = "North $from")

    private val ended = programme(-60, -10)
    private val current = programme(-10, 30)
    private val next = programme(30, 60)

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
    fun `a programme that ended while waiting is earlier`() {
        // The cursor stood in what was on; twenty minutes later that programme is over.
        assertEquals(CursorPlace.EARLIER, LiveSteps.placeOf(now + 20 * minute, current, now + 40 * minute))
    }

    @Test
    fun `Back goes to now, then to the pills, then to the tabs`() {
        assertEquals(LiveExit.NOW, LiveSteps.onBack(inPills = false, CursorPlace.LATER))
        assertEquals(LiveExit.NOW, LiveSteps.onBack(inPills = false, CursorPlace.EARLIER))
        assertEquals(LiveExit.PILLS, LiveSteps.onBack(inPills = false, CursorPlace.NOW))
        CursorPlace.entries.forEach { assertEquals(LiveExit.TABS, LiveSteps.onBack(inPills = true, it)) }
    }

    @Test
    fun `Back in the guide goes to now, then to the chosen category's row, then to the tabs`() {
        fun back(place: CursorPlace, inCategories: Boolean = false) = LiveSteps.onBack(inPills = false, place, inCategories = inCategories, ownRow = true)
        assertEquals(LiveExit.NOW, back(CursorPlace.LATER))
        assertEquals(LiveExit.NOW, back(CursorPlace.EARLIER))
        assertEquals(LiveExit.CATEGORIES, back(CursorPlace.NOW))
        assertEquals(LiveExit.TABS, back(CursorPlace.NOW, inCategories = true))
        assertEquals("from a pill", LiveExit.TABS, LiveSteps.onBack(inPills = true, CursorPlace.NOW, ownRow = true))
        assertEquals("a list without a row there", LiveExit.PILLS, LiveSteps.onBack(inPills = false, CursorPlace.NOW, ownRow = false))
        assertEquals("the list beside it all the same", LiveExit.TABS, LiveSteps.onBack(inPills = false, CursorPlace.NOW, inCategories = true, ownRow = false))
    }

    @Test
    fun `Back from a search goes to its pill, ends it, and only then goes to the tabs`() {
        assertEquals(LiveExit.PILLS, LiveSteps.onBack(inPills = false, CursorPlace.NOW, searching = true))
        assertEquals(LiveExit.END_SEARCH, LiveSteps.onBack(inPills = true, CursorPlace.NOW, searching = true))
        assertEquals(LiveExit.TABS, LiveSteps.onBack(inPills = true, CursorPlace.NOW, searching = false))
    }
}
