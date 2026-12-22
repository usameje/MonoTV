package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Test

/** OK on a programme of the day sheet does one thing, never two. */
class DayOkActionTest {
    private val now = 1_000L

    private fun ok(start: Long, stop: Long, canReplay: Boolean = false, canRecord: Boolean = false) =
        dayOkAction(start, stop, now, canReplay, canRecord)

    @Test
    fun `a programme still to come asks when it can be recorded`() {
        assertEquals(DayOkAction.ASK, ok(start = 1_500, stop = 2_000, canRecord = true))
    }

    @Test
    fun `a programme still to come that cannot be recorded only toggles its reminder`() {
        assertEquals(DayOkAction.TOGGLE_REMINDER, ok(start = 1_500, stop = 2_000, canRecord = false))
    }

    @Test
    fun `what is on now is watched, recordable or not`() {
        assertEquals(DayOkAction.WATCH, ok(start = 500, stop = 1_500, canRecord = true))
        assertEquals(DayOkAction.WATCH, ok(start = 1_000, stop = 1_500))
    }

    @Test
    fun `a past programme replays from the archive, else the channel opens`() {
        assertEquals(DayOkAction.REPLAY, ok(start = 100, stop = 900, canReplay = true, canRecord = true))
        assertEquals(DayOkAction.WATCH, ok(start = 100, stop = 900))
    }
}
