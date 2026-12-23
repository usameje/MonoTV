package tv.own.owntv.core.sync

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.epg.EpgSource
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

    private fun feed(id: Long, syncedHoursAgo: Long?) = EpgSource(id, "Guide", "", lastSyncAt = syncedHoursAgo?.let { now - it * hour })

    private fun dueIds(stored: Map<Long, EpgRefresh>, vararg feeds: EpgSource, start: Boolean = true) =
        dueGuides(feeds.toList(), stored, now, start).map { it.id }

    @Test
    fun `a feed nobody chose anything for is refreshed once a day`() {
        assertEquals(EpgAutoRefresh.HOURS_24, EpgRefresh.of(emptyMap(), -1).mode)
        assertEquals(listOf(-1L), dueIds(emptyMap(), feed(-1, 25), feed(-2, 23)))
        assertEquals("on a resume too", listOf(-1L), dueIds(emptyMap(), feed(-1, 25), start = false))
    }

    @Test
    fun `a stored off stays off`() {
        val stored = mapOf(-1L to EpgRefresh.parse("OFF"))
        assertEquals(EpgRefresh.OFF, EpgRefresh.of(stored, -1))
        assertEquals(emptyList<Long>(), dueIds(stored, feed(-1, 1_000)))
    }

    @Test
    fun `a new feed beside a stored one starts with once a day`() {
        val stored = mapOf(-1L to EpgRefresh.OFF)
        assertEquals(EpgRefresh.DEFAULT, EpgRefresh.of(stored, -2))
        assertEquals(listOf(-2L), dueIds(stored, feed(-1, null), feed(-2, null)))
    }
}
