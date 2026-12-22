package tv.own.owntv.core.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.EpgAutoRefresh
import tv.own.owntv.core.settings.EpgRefresh

/** Opening the guide refreshes a feed that has ended, and never more often than its setting. */
class GuideRefreshRuleTest {
    private val hour = 3_600_000L
    private val now = 1_000 * hour

    private fun due(mode: EpgAutoRefresh, syncedHoursAgo: Long?, goesOn: Boolean = false) = runBlocking {
        shouldRefreshForGuide(EpgRefresh(mode), syncedHoursAgo?.let { now - it * hour }, now) { goesOn }
    }

    @Test
    fun `an ended guide is refreshed when its setting is due`() {
        assertTrue(due(EpgAutoRefresh.HOURS_24, 25))
        assertTrue("never loaded", due(EpgAutoRefresh.HOURS_24, null))
        assertFalse("refreshed less than a day ago", due(EpgAutoRefresh.HOURS_24, 23))
    }

    @Test
    fun `a guide that goes on is left to the usual look`() = assertFalse(due(EpgAutoRefresh.HOURS_24, 25, goesOn = true))

    @Test
    fun `off and only at the start stay what they say`() {
        assertFalse(due(EpgAutoRefresh.OFF, 1_000))
        assertFalse(due(EpgAutoRefresh.STARTUP, 1_000))
    }

    @Test
    fun `the stored guide is looked at only when the setting is due`() = runBlocking {
        var looks = 0
        shouldRefreshForGuide(EpgRefresh(EpgAutoRefresh.HOURS_24), now, now) { looks++; false }
        assertEquals(0, looks)
    }
}
