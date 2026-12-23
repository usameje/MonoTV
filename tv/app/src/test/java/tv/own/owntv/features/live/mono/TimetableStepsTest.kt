package tv.own.owntv.features.live.mono

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveGuideGroups
import tv.own.owntv.features.live.mono.TimetablePlace.Card
import tv.own.owntv.features.live.mono.TimetablePlace.Row

/** The keys of the guide page. Decisions only; where Back leads is in LiveStepsTest. */
class TimetableStepsTest {
    private val steps = TimetableSteps(rows = 5, cards = 3, button = false)
    private fun to(place: TimetablePlace) = TimetableStep.To(place)
    private fun TimetableSteps.go(from: TimetablePlace, move: GridMove, later: Boolean = false, card: Int = 0) = step(from, move, later, card)

    @Test
    fun `up and down go row by row, from the first to the pills and from the last to the cards`() {
        assertEquals(TimetableStep.Above, steps.go(Row(0), GridMove.UP))
        assertEquals(to(Row(2)), steps.go(Row(3), GridMove.UP))
        assertEquals(to(Row(4)), steps.go(Row(3), GridMove.DOWN))
        assertEquals("the card used last", to(Card(2)), steps.go(Row(4), GridMove.DOWN, card = 2))
        assertEquals(to(Row(4)), steps.go(Card(2), GridMove.UP))
        assertEquals(TimetableStep.Stay, TimetableSteps(5, 0, button = false).go(Row(4), GridMove.DOWN))
    }

    @Test
    fun `the start side leads back in time only from later than now`() {
        assertEquals(TimetableStep.Start, steps.go(Row(1), GridMove.START))
        assertEquals(TimetableStep.Time(forward = false), steps.go(Row(1), GridMove.START, later = true))
        assertEquals(TimetableStep.Time(forward = true), steps.go(Row(1), GridMove.END))
    }

    @Test
    fun `cards go sideways, and the first leads to the category list`() {
        assertEquals(TimetableStep.Start, steps.go(Card(0), GridMove.START))
        assertEquals(to(Card(1)), steps.go(Card(2), GridMove.START))
        assertEquals(TimetableStep.Stay, steps.go(Card(2), GridMove.END))
        assertEquals(TimetableStep.Stay, steps.go(Card(1), GridMove.DOWN))
    }

    @Test
    fun `without any guide the button stands over the cards`() {
        val none = TimetableSteps(rows = 0, cards = 3, button = true)
        assertEquals(to(TimetablePlace.Button), none.go(Card(1), GridMove.UP))
        assertEquals(to(Card(1)), none.go(TimetablePlace.Button, GridMove.DOWN, card = 1))
        assertEquals(TimetableStep.Above, none.go(TimetablePlace.Button, GridMove.UP))
        assertEquals(TimetableStep.Start, none.go(TimetablePlace.Button, GridMove.START))
    }

    @Test
    fun `CH plus and minus page the rows and count the cards as the last`() {
        assertEquals(to(Row(0)), steps.jump(-4, card = 0))
        assertEquals(to(Row(4)), steps.jump(4, card = 0))
        assertEquals(to(Card(1)), steps.jump(5, card = 1))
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
    fun `focus goes to its channel on whichever side it stands`() {
        val groups = LiveGuideGroups(longArrayOf(1, 2, 3, 4), booleanArrayOf(true, false, true, false), intArrayOf(0, 1, 2, 3))
        assertEquals(Row(1), groups.placeFor(GridTarget(0, 3L)))
        assertEquals(Card(1), groups.placeFor(GridTarget(0, 4L)))
        assertEquals("gone: what stands there now", Card(0), groups.placeFor(GridTarget(1, 99L)))
        assertEquals("no wish: the first", Row(0), groups.placeFor(GridTarget()))
        val none = LiveGuideGroups(longArrayOf(1), booleanArrayOf(false), intArrayOf(0))
        assertEquals(Card(0), none.placeFor(GridTarget()))
        assertNull(LiveGuideGroups(LongArray(0), BooleanArray(0), IntArray(0)).placeFor(GridTarget()))
    }

    @Test
    fun `only whole rows show, and the end begins with one too`() {
        val plain = WholeRows(room = 200, row = 44, gap = 4, rows = 100, last = 0)
        assertEquals(4, plain.fit)
        assertEquals(0, plain.firstFor(3, 0))
        assertEquals(1, plain.firstFor(4, 0))
        assertEquals(2, plain.firstFor(2, 5))
        assertEquals(96, plain.firstFor(99, 0))
        assertEquals("the list can be moved that far", 200 - (4 * 48 - 4), plain.foot)

        val cards = WholeRows(room = 200, row = 44, gap = 4, rows = 100, last = 117)
        assertEquals("one row stays over the cards", 99, cards.firstFor(100, 90))
        assertEquals(200, 48 + 117 + cards.foot)
        assertEquals("a short list stays", 0, WholeRows(200, 44, 4, rows = 2, last = 0).firstFor(1, 0))
        assertTrue(WholeRows(20, 44, 4, rows = 2, last = 0).fit == 1)
    }
}
