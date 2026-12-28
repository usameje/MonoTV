package tv.own.owntv.features.live.mono

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveListChannels

/** The keys of the guide page. Decisions only; where Back leads is in LiveStepsTest. */
class TimetableStepsTest {
    private fun go(from: Int, move: GridMove, later: Boolean = false) = timetableStep(rows = 5, from, move, later)

    @Test
    fun `up and down go row by row, from the first to the pills and no further than the last`() {
        assertEquals(TimetableStep.Above, go(0, GridMove.UP))
        assertEquals(TimetableStep.To(2), go(3, GridMove.UP))
        assertEquals(TimetableStep.To(4), go(3, GridMove.DOWN))
        assertEquals(TimetableStep.Stay, go(4, GridMove.DOWN))
    }

    @Test
    fun `the start side leads back in time only from later than now`() {
        assertEquals(TimetableStep.Start, go(1, GridMove.START))
        assertEquals(TimetableStep.Time(forward = false), go(1, GridMove.START, later = true))
        assertEquals(TimetableStep.Time(forward = true), go(1, GridMove.END))
    }

    @Test
    fun `the category list leads to the pills and to the timetable`() {
        assertEquals(CategoryMove.PILLS, categoryMove(row = 0, count = 9, GridMove.UP))
        assertNull(categoryMove(row = 1, count = 9, GridMove.UP))
        assertNull(categoryMove(row = 7, count = 9, GridMove.DOWN))
        assertEquals(CategoryMove.NOTHING, categoryMove(row = 8, count = 9, GridMove.DOWN))
        assertEquals(CategoryMove.TIMETABLE, categoryMove(row = 4, count = 9, GridMove.END))
        assertEquals(CategoryMove.NOTHING, categoryMove(row = 4, count = 9, GridMove.START))
    }

    @Test
    fun `the start side is right in Arabic`() {
        assertEquals(GridMove.START, Key.DirectionLeft.gridMove(LayoutDirection.Ltr))
        assertEquals(GridMove.END, Key.DirectionLeft.gridMove(LayoutDirection.Rtl))
        assertEquals(GridMove.START, Key.DirectionRight.gridMove(LayoutDirection.Rtl))
        for (direction in LayoutDirection.entries) assertEquals(GridMove.UP, Key.DirectionUp.gridMove(direction))
        assertNull(Key.DirectionCenter.gridMove(LayoutDirection.Ltr))
    }

    @Test
    fun `OK plays what runs and a gap, and asks or catches up for the rest`() {
        fun programme(from: Long, to: Long) = EpgProgrammeEntity(sourceId = 1, epgChannelId = "a", startMs = from, stopMs = to, title = "Show")
        assertEquals(CellOk.PLAY, cellOk(null, 1_000, archived = false))
        assertEquals(CellOk.PLAY, cellOk(programme(900, 1_100), 1_000, archived = true))
        assertEquals(CellOk.CATCH_UP, cellOk(programme(800, 1_000), 1_000, archived = true))
        assertEquals(CellOk.PLAY, cellOk(programme(800, 1_000), 1_000, archived = false))
        assertEquals(CellOk.ASK, cellOk(programme(1_100, 1_200), 1_000, archived = false))
    }

    @Test
    fun `focus goes to its channel, whose row counts no headings`() {
        // A heading stands among the cards before the second and the fourth channel.
        val channels = LiveListChannels(longArrayOf(1, 2, 3, 4), intArrayOf(0, 2, 3, 5))
        assertEquals(2, channels.rowFor(GridTarget(0, 3L)))
        assertEquals("gone: what stands there now", 1, channels.rowFor(GridTarget(1, 99L)))
        assertEquals(3, channels.rowFor(GridTarget(5, 99L)))
        assertEquals("no wish: the first", 0, channels.rowFor(GridTarget()))
        assertNull(LiveListChannels(LongArray(0), IntArray(0)).rowFor(GridTarget()))
    }

    @Test
    fun `only whole rows show, and the end begins with one too`() {
        val plain = WholeRows(room = 200, row = 44, gap = 4, rows = 100)
        assertEquals(4, plain.fit)
        assertEquals(0, plain.firstFor(3, 0))
        assertEquals(1, plain.firstFor(4, 0))
        assertEquals(2, plain.firstFor(2, 5))
        assertEquals(96, plain.firstFor(99, 0))
        assertEquals("the list can be moved that far", 200 - (4 * 48 - 4), plain.foot)
        assertEquals("a short list stays", 0, WholeRows(200, 44, 4, rows = 2).firstFor(1, 0))
        assertTrue(WholeRows(20, 44, 4, rows = 2).fit == 1)
    }
}
