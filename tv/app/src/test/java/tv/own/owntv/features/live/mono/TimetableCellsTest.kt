package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LiveSteps

/** The cells of a row: which there are, where they stand in both writing directions, and the way through them. */
class TimetableCellsTest {
    private val minute = 60_000L

    /** On a half hour, so the ruler's times are round. */
    private val now = 1_000_000L * 30 * minute
    private val window = TimeWindow.around(now)
    private fun programme(from: Long, to: Long, title: String = "Show $from") =
        EpgProgrammeEntity(sourceId = 1, epgChannelId = "a", startMs = now + from * minute, stopMs = now + to * minute, title = title)

    private fun cells(vararg programmes: EpgProgrammeEntity) = timetableCells(programmes.toList(), window)

    @Test
    fun `cells cover the whole window without a hole or an overlap`() {
        val cells = cells(programme(30, 60), programme(-10, 30), programme(50, 90), programme(150, 180), programme(-500, -400))
        assertEquals(window.from, cells.first().from)
        assertEquals(window.to, cells.last().to)
        cells.zipWithNext { a, b -> assertEquals(a.to, b.from) }
        assertEquals(listOf(null, "Show -10", "Show 30", "Show 50", null, "Show 150", null), cells.map { it.programme?.title })
        assertEquals("the later one starts when the earlier one ends", now + 60 * minute, cells[3].from)
    }

    @Test
    fun `a break of a minute is no gap, and no guide is one`() {
        assertEquals(4, cells(programme(0, 30), programme(31, 60)).size)
        assertEquals(listOf(TimetableCell(window.from, window.to, null)), cells())
        assertNull(cells(programme(0, 30)).at(now - minute)?.programme)
        assertNotNull(cells(programme(0, 30)).at(now)?.programme)
    }

    @Test
    fun `a cell stands mirrored in a right-to-left layout`() {
        fun place(from: Long, to: Long, rtl: Boolean) = placeCell(from, to, start = 0, span = 90, width = 900f, rtl = rtl)
        assertEquals(CellPlace(100f, 400f, fromCut = false, toCut = false), place(10, 40, rtl = false))
        assertEquals(CellPlace(500f, 800f, fromCut = false, toCut = false), place(10, 40, rtl = true))
        assertEquals(CellPlace(0f, 200f, fromCut = true, toCut = false), place(-30, 20, rtl = false))
        assertEquals(CellPlace(700f, 900f, fromCut = true, toCut = false), place(-30, 20, rtl = true))
        assertEquals(CellPlace(0f, 100f, fromCut = false, toCut = true), place(80, 200, rtl = true))
        assertNull(place(90, 120, rtl = false))
        assertNull(place(-20, 0, rtl = true))
    }

    @Test
    fun `the pill of now covers no other time, in both directions`() {
        for (rtl in listOf(false, true)) for (passed in 0L..89L) {
            val marks = rulerMarks(now + passed * minute, now, 90 * minute, width = 500f, labelWidth = 34f, pillWidth = 50f, gap = 7f, rtl = rtl)
            val pill = marks.now!!
            assertTrue(pill.x >= 0f && pill.x + 50f <= 500f)
            for (mark in marks.times) {
                assertTrue("$passed $rtl", mark.x + 34f + 7f <= pill.x + 0.01f || mark.x >= pill.x + 50f + 7f - 0.01f)
                assertTrue(mark.x >= 0f && mark.x + 34f <= 500f)
            }
            assertTrue("the others stay", marks.times.isNotEmpty())
        }
    }

    @Test
    fun `the ruler's times run from right to left in Arabic, and now is left out of view`() {
        fun marks(rtl: Boolean) = rulerMarks(now - 600 * minute, now, 90 * minute, 900f, 40f, 50f, 7f, rtl)
        assertNull(marks(false).now)
        assertEquals(listOf(0f, 300f, 600f), marks(false).times.map { it.x })
        assertEquals("each begins where its time is, seen from the right", listOf(860f, 560f, 260f), marks(true).times.map { it.x })
    }

    private fun next(cells: List<TimetableCell>, cursor: Long, forward: Boolean) =
        TimetableTime.nextCursor(cells, now + cursor * minute, forward, viewStart = now - 10 * minute, nowMs = now)?.let { (it - now) / minute }

    @Test
    fun `a step goes to the next cell and never passes now`() {
        val cells = cells(programme(-60, -10), programme(-10, 30), programme(30, 60), programme(60, 120))
        assertEquals(30L, next(cells, 0, forward = true))
        assertEquals(60L, next(cells, 30, forward = true))
        assertEquals("what is on begins at now", 0L, next(cells, 30, forward = false))
        assertEquals("from earlier the end side comes to now", 0L, next(cells, -30, forward = true))
        assertEquals("a gap is a cell like any other", 120L, next(cells, 60, forward = true))
    }

    @Test
    fun `the start side comes from later to now in a few steps, with and without a guide`() {
        for (guide in listOf(cells(programme(-10, 30), programme(30, 60), programme(60, 120)), cells(), cells(programme(-60, -10)), cells(programme(60, 120)))) {
            val time = TimetableTime(now).apply { goTo(now + 90 * minute, now) }
            val steps = TimetableSteps(1, 0, button = false)
            var count = 0
            while (true) {
                val later = LiveSteps.placeOf(time.cursorMs, guide.at(time.cursorMs)?.programme, now) == CursorPlace.LATER
                if (steps.step(TimetablePlace.Row(0), GridMove.START, later, 0) == TimetableStep.Start) break
                time.step(guide, forward = false, now)
                assertTrue("never before now", time.cursorMs >= now)
                assertTrue("gets there", ++count < 10)
            }
            assertEquals(now, time.cursorMs)
            assertEquals("and runs with the clock again", false, time.moved)
        }
    }

    @Test
    fun `the view follows the cell, and the window a day outside of it`() {
        val time = TimetableTime(now)
        val cells = cells(programme(-10, 30), programme(30, 100))
        time.step(cells, forward = true, now)
        assertTrue(now + 30 * minute >= time.startMs && now + 100 * minute <= time.startMs + TimetableTime.SPAN_MS)

        val yesterday = now - 24 * 60 * minute
        time.goTo(yesterday, now)
        assertTrue(yesterday in time.window && now in time.window)
        assertTrue(yesterday in time.startMs until time.startMs + TimetableTime.SPAN_MS)
        time.tick(now + minute)
        assertEquals("the clock does not take the user back", yesterday, time.cursorMs)
        assertTrue(yesterday in time.window)
        time.toNow(now)
        assertEquals(TimeWindow.around(now), time.window)
        time.tick(now + 40 * minute)
        assertEquals("at now it runs with the clock", now + 40 * minute, time.cursorMs)
        assertTrue(time.cursorMs in time.startMs until time.startMs + TimetableTime.SPAN_MS)
    }

    /** A few ms, half a minute and almost a whole one: a key press always comes later than the clock's last tick. */
    private val sinceTick = listOf(3L, 30_000L, 59_000L)

    /** Presses the forward key [times] times and tells the minutes from now each led to. */
    private fun forward(time: TimetableTime, cells: List<TimetableCell>, times: Int, since: Long): List<Long> =
        List(times) { time.step(cells, forward = true, now + since + it); (time.cursorMs - now) / minute }

    @Test
    fun `later steps on although the clock went on since its last tick`() {
        val cells = cells(programme(-10, 30), programme(30, 60), programme(60, 120), programme(120, 150))
        for (since in sinceTick) {
            assertEquals("$since", listOf(30L, 60L, 120L), forward(TimetableTime(now), cells, 3, since))
            assertEquals("a tick between: $since", listOf(30L, 60L, 120L), forward(TimetableTime(now - minute).apply { tick(now) }, cells, 3, since))
        }
    }

    @Test
    fun `later steps on through a gap at now that is longer than the view`() {
        for (since in sinceTick) for (cells in listOf(cells(), cells(programme(-60, -20)), cells(programme(-60, -20), programme(600, 660)))) {
            val time = TimetableTime(now)
            assertEquals("$since", listOf(30L, 60L, 90L, 120L), forward(time, cells, 4, since))
            assertTrue("in view", time.cursorMs in time.startMs until time.startMs + TimetableTime.SPAN_MS)
        }
    }

    @Test
    fun `a programme that ended since the tick is left for the one after what is on now`() {
        // It ended with this very minute; the clock ticked just before.
        val cells = cells(programme(-30, 0), programme(0, 30), programme(30, 60))
        for (since in sinceTick) {
            val time = TimetableTime(now - 1)
            time.step(cells, forward = true, now + since)
            assertEquals("$since", now + 30 * minute, time.cursorMs)
            assertTrue(time.moved)
        }
    }

    @Test
    fun `later leads on from the start of the programme on now`() {
        val cells = cells(programme(-60, -10), programme(-10, 30), programme(30, 60), programme(60, 90))
        for (since in sinceTick) {
            val time = TimetableTime(now).apply { goTo(now - 10 * minute, now) }
            assertEquals("$since", listOf(30L, 60L), forward(time, cells, 2, since))
        }
    }

    @Test
    fun `later from an earlier programme stops at now first`() {
        val cells = cells(programme(-90, -60), programme(-60, -10), programme(-10, 30), programme(30, 60))
        for (since in sinceTick) {
            val time = TimetableTime(now).apply { goTo(now - 90 * minute, now) }
            assertEquals("$since", listOf(-60L, 0L), forward(time, cells, 2, since))
            assertEquals("at now it runs with the clock", false, time.moved)
            assertEquals("and goes on from there", listOf(30L), forward(time, cells, 1, since + 2))
            val gap = cells(programme(-90, -60), programme(-60, -10), programme(600, 660))
            val before = TimetableTime(now).apply { goTo(now - 60 * minute, now) }
            assertEquals("nothing on now", listOf(0L, 30L), forward(before, gap, 2, since))
        }
    }

    @Test
    fun `the way back ends at now and then at the category list`() {
        for (since in sinceTick) for (guide in listOf(cells(programme(-10, 30), programme(30, 60), programme(60, 120)), cells())) {
            val time = TimetableTime(now)
            forward(time, guide, 3, since)
            val pressed = now + since + 10
            val steps = TimetableSteps(1, 0, button = false)
            var count = 0
            while (true) {
                val later = LiveSteps.placeOf(time.cursorMs, guide.at(time.cursorMs)?.programme, pressed) == CursorPlace.LATER
                if (steps.step(TimetablePlace.Row(0), GridMove.START, later, 0) == TimetableStep.Start) break
                time.step(guide, forward = false, pressed)
                assertTrue("never before now", time.cursorMs >= pressed)
                assertTrue("gets there", ++count < 10)
            }
            assertEquals("$since", pressed, time.cursorMs)
            assertEquals(false, time.moved)
        }
    }
}
