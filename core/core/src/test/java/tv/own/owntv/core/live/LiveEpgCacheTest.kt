package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.parser.XtEpgEntry

class LiveEpgCacheTest {

    private val minute = 60_000L
    private val show = XtEpgEntry("News", null, startMs = 0, stopMs = 30 * minute)

    @Test
    fun `a fresh entry whose programme is still on air is used`() {
        assertTrue(cachedNowNextUsable(cachedAt = 28 * minute, data = EpgNowNext(show, null), now = 29 * minute))
    }

    @Test
    fun `an ended programme is not returned even while the cache is young`() {
        assertFalse(cachedNowNextUsable(cachedAt = 28 * minute, data = EpgNowNext(show, null), now = 30 * minute))
        assertFalse(cachedNowNextUsable(cachedAt = 28 * minute, data = EpgNowNext(show, null), now = 31 * minute))
    }

    @Test
    fun `an entry with nothing on air stays cached until its next programme starts`() {
        val late = show.copy(startMs = 3 * minute)
        assertTrue(cachedNowNextUsable(cachedAt = 0, data = EpgNowNext(null, null), now = 4 * minute))
        assertTrue(cachedNowNextUsable(cachedAt = 0, data = EpgNowNext(null, late), now = 2 * minute))
        assertFalse(cachedNowNextUsable(cachedAt = 0, data = EpgNowNext(null, late), now = 3 * minute))
    }

    @Test
    fun `an old answer still says what is on when it named it`() {
        val film = XtEpgEntry("Film", null, startMs = 30 * minute, stopMs = 90 * minute)
        val late = XtEpgEntry("Late", null, startMs = 100 * minute, stopMs = 120 * minute)
        val answer = EpgNowNext(show, film, listOf(late))
        assertEquals(film, answer.airingAt(30 * minute))
        assertNull(answer.airingAt(95 * minute))
        assertEquals(late, answer.airingAt(110 * minute))
    }

    @Test
    fun `a hole in the stored guide is filled by the provider only when that knows what is on`() {
        val film = XtEpgEntry("Film", null, startMs = 30 * minute, stopMs = 90 * minute)
        val hole = EpgNowNext(null, film, coverageDays = 3)
        assertEquals(EpgNowNext(show, null, coverageDays = 3), hole.withGapFilledBy(EpgNowNext(show, null)))
        assertEquals(hole, hole.withGapFilledBy(EpgNowNext(null, show)))
        assertEquals(hole, hole.withGapFilledBy(null))
    }

    @Test
    fun `an old entry is not used`() {
        assertFalse(cachedNowNextUsable(cachedAt = 0, data = EpgNowNext(show, null), now = 5 * minute))
    }
}
