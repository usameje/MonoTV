package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Test

class MinuteStepsTest {
    @Test
    fun `one press is five minutes and a held arrow goes faster`() {
        assertEquals(605, steppedMinute(600, 1, repeats = 0))
        assertEquals(595, steppedMinute(600, -1, repeats = 0))
        assertEquals(615, steppedMinute(600, 1, repeats = 8))
        assertEquals(660, steppedMinute(600, 1, repeats = 24))
    }

    @Test
    fun `the time goes around midnight`() {
        assertEquals(0, steppedMinute(23 * 60 + 55, 1, repeats = 0))
        assertEquals(23 * 60 + 55, steppedMinute(0, -1, repeats = 0))
    }

    @Test
    fun `an end before the start is on the next day`() {
        assertEquals(90, lengthMinutes(startMin = 20 * 60, endMin = 21 * 60 + 30))
        assertEquals(90, lengthMinutes(startMin = 23 * 60, endMin = 30))
        assertEquals(24 * 60, lengthMinutes(startMin = 600, endMin = 600))
    }
}
