package tv.own.owntv.core.live

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.model.SourceType
import java.io.IOException

class ShortGuidesTest {
    private val hour = 3_600_000L
    private val now = 100 * hour
    private val guides = ShortGuides()

    private fun programme(start: Long, stop: Long, title: String = "Film") =
        EpgProgrammeEntity(sourceId = 1, epgChannelId = "g", startMs = start, stopMs = stop, title = title)

    @Test
    fun `only playlists with a short guide are asked, and only for a channel with an id`() {
        assertTrue(hasShortGuide(SourceType.XTREAM, "7"))
        assertTrue(hasShortGuide(SourceType.STALKER, "7"))
        assertFalse(hasShortGuide(SourceType.XTREAM, null))
        assertFalse(hasShortGuide(SourceType.M3U, "7"))
        assertFalse("its playlist is gone", hasShortGuide(null, "7"))
    }

    @Test
    fun `nothing is what a provider answered, not what was never asked or failed`() {
        assertFalse(guides.saidNothing(1, now))
        guides.keep(1, null, now)
        assertFalse(guides.saidNothing(1, now))
        assertEquals("a failure is not asked again at once", emptyList<EpgProgrammeEntity>(), guides.fresh(1, now))
        guides.keep(1, emptyList(), now)
        assertTrue(guides.saidNothing(1, now))
        guides.keep(1, listOf(programme(now - hour, now + hour)), now)
        assertFalse(guides.saidNothing(1, now))
    }

    @Test
    fun `an answer that is over or says nothing counts as nothing`() {
        guides.keep(1, listOf(programme(now - 2 * hour, now - hour), programme(now, now + hour, "No information")), now)
        assertTrue(guides.saidNothing(1, now))
    }

    @Test
    fun `an answer is kept for its time and no longer`() {
        guides.keep(1, emptyList(), now)
        assertTrue(guides.saidNothing(1, now + SHORT_GUIDE_KEPT_MS - 1))
        assertFalse(guides.saidNothing(1, now + SHORT_GUIDE_KEPT_MS))
        assertNull(guides.fresh(1, now + SHORT_GUIDE_KEPT_MS))
    }

    @Test
    fun `an old answer still names what is on`() {
        val next = programme(now + hour, now + 2 * hour, "Next")
        guides.keep(1, listOf(programme(now, now + hour), next), now)
        assertEquals(next, guides.airing(1, now + hour))
        assertNull(guides.airing(1, now + 2 * hour))
    }

    @Test
    fun `a request given up is no answer`() {
        assertThrows(CancellationException::class.java) { runBlocking { askedOrNull<Int> { throw CancellationException() } } }
        assertNull(runBlocking { askedOrNull<Int> { throw IOException() } })
        assertEquals(listOf(1), runBlocking { askedOrNull { listOf(1) } })
    }
}
