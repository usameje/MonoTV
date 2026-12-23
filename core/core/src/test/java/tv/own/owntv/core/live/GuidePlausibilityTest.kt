package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.parser.XtEpgEntry

/** What a guide may say about "now". All titles are invented. */
class GuidePlausibilityTest {
    private val minute = 60_000L
    private val hour = 60 * minute
    private val now = 1_000 * hour

    private fun row(title: String, fromMin: Long, toMin: Long, id: Long = 0) = EpgProgrammeEntity(
        id = id, sourceId = 1, epgChannelId = "n1", startMs = now + fromMin * minute, stopMs = now + toMin * minute, title = title,
    )

    private fun onNow(vararg rows: EpgProgrammeEntity) = GuidePlausibility.onNow(rows.toList(), now, "North News")?.title

    @Test
    fun anOrdinaryProgrammeIsShown() {
        assertEquals("Evening Report", onNow(row("Evening Report", -20, 25), row("Late Film", 25, 120)))
        assertEquals("Cup day live", onNow(row("Cup day live", -100, 290)))
    }

    @Test
    fun theLengthHasLimits() {
        assertEquals("Long day", onNow(row("Long day", -60, 7 * 60)))
        assertNull(onNow(row("Night loop", -60, 7 * 60 + 1)))
        assertNull(onNow(row("Night loop", -300, 882)))
        assertFalse(GuidePlausibility.believable("Blink", now, now + 30_000))
        assertFalse(GuidePlausibility.believable("Backwards", now, now - hour))
    }

    @Test
    fun fillersAndEmptyTitlesSayNothing() {
        listOf("", "  ", "---", "No information", "NO EPG", "N/A", "To be announced.", "TBA", "[No Data]", "لا توجد معلومات").forEach {
            assertNull(it, onNow(row(it, -10, 50)))
        }
    }

    @Test
    fun theChannelsOwnNameSaysNothing() = assertNull(onNow(row("NORTH NEWS", -10, 50)))

    @Test
    fun twoProgrammesAtOnceContradictEachOther() {
        assertNull(onNow(row("Evening Report", -40, 30), row("Late Film", -20, 60)))
        // A few minutes at the edge is a feed's sloppiness: the later one is on.
        assertEquals("Late Film", onNow(row("Evening Report", -40, 5), row("Late Film", -5, 60)))
        assertEquals("Late Film", onNow(row("Late Film", -10, 40), row("Late film", -5, 60))?.replace("film", "Film"))
    }

    @Test
    fun nothingOnIsNothing() = assertNull(onNow(row("Later", 10, 50)))

    @Test
    fun anUnbelievableNowLeavesTheNext() {
        fun entry(title: String, from: Long, to: Long) = XtEpgEntry(title, null, now + from * minute, now + to * minute)
        val next = entry("Late Film", 60, 120)
        val bad = EpgNowNext(entry("Night loop", -300, 900), next).believable(now, "North News")
        assertNull(bad.now)
        assertEquals(next, bad.next)
        val good = EpgNowNext(entry("Evening Report", -10, 60), next)
        assertEquals(good, good.believable(now, "North News"))
        assertTrue(EpgNowNext(null, next).believable(now, "North News").now == null)
    }
}
