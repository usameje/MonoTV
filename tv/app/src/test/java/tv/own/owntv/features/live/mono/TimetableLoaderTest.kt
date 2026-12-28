package tv.own.owntv.features.live.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.SHORT_GUIDE_KEPT_MS

/** How often the timetable reads: once for all rows on screen at each stop, and nothing for the rest. */
class TimetableLoaderTest {
    private val now = 1_000_000L * 30 * 60_000L
    private var clock = now
    private val hour = 3_600_000L
    private val window = TimeWindow.around(now)

    private fun programme(id: Long, start: Long, stop: Long) = EpgProgrammeEntity(sourceId = 1, epgChannelId = "g$id", startMs = start, stopMs = stop, title = "Show")

    private inner class FakeReads(val guideEnds: Long? = now + hour, val short: Boolean = true, val answerMs: Long = 0, val fillable: Boolean = true) : TimetableReads {
        var mostAtOnce = 0
        private var atOnce = 0
        val channelReads = ArrayList<List<Long>>()
        val guideReads = ArrayList<List<Long>>()
        val shortReads = ArrayList<Long>()

        override suspend fun channels(ids: List<Long>): List<ChannelEntity> {
            channelReads += ids
            return ids.map { ChannelEntity(id = it, sourceId = 1, categoryId = 1, remoteId = "r$it", name = "Channel $it", streamUrl = "") }
        }

        override suspend fun guide(channels: List<ChannelEntity>, window: TimeWindow): Map<Long, List<EpgProgrammeEntity>> {
            guideReads += channels.map { it.id }
            return channels.associate { it.id to listOfNotNull(guideEnds?.let { end -> programme(it.id, now - hour, end) }) }
        }

        override suspend fun withShortGuide(channel: ChannelEntity, window: TimeWindow): List<EpgProgrammeEntity> {
            shortReads += channel.id
            mostAtOnce = maxOf(mostAtOnce, ++atOnce)
            try { delay(answerMs) } finally { atOnce-- }
            return if (!short) emptyList() else listOf(programme(channel.id, now - hour, now + hour))
        }

        override suspend fun mayFill() = { _: ChannelEntity -> fillable }
    }

    private val ids = LongArray(20_000) { it + 1L }

    /** Runs [block] with the loader following what is on screen. */
    private fun following(reads: FakeReads, block: suspend CoroutineScope.(FakeReads, TimetableLoader, MutableStateFlow<RowsOnScreen>) -> Unit) = runBlocking {
        val loader = TimetableLoader(reads, settleMs = 60, restMs = 100)
        val screen = MutableStateFlow(at(0))
        val job = launch {
            launch { loader.follow(screen) }
            launch { loader.followShort { clock } }
        }
        block(reads, loader, screen)
        job.cancelAndJoin()
    }

    private fun at(first: Int, turn: Int = 0, window: TimeWindow = this.window) = RowsOnScreen(ids, first, first + 3, turn, window)
    private suspend fun settle() = delay(110)
    private suspend fun rest(answers: Long = 0) = delay(400 + answers)
    private fun TimetableLoader.end(id: Long) = row(id).cells?.lastOrNull { it.programme != null }?.to

    @Test
    fun `a stop reads the guide once for all rows on screen`() = following(FakeReads()) { reads, loader, _ ->
        settle()
        assertEquals(1, reads.guideReads.size)
        assertEquals("the four rows and four more below", (1L..8L).toList(), reads.guideReads.single())
        assertNotNull(loader.row(4).cells)
        assertNull("nothing for a row far away", loader.peek(200))
    }

    @Test
    fun `scrolling through reads no guide on the way, and one where it stops`() = following(FakeReads()) { reads, loader, screen ->
        settle()
        for (first in 1..40) { screen.value = at(first); delay(5) }
        settle()
        assertEquals(2, reads.guideReads.size)
        assertTrue("only what was not read", reads.guideReads[1].none { it in reads.guideReads[0] })
        assertTrue("names come a few screens at a time", reads.channelReads.size <= 5)
    }

    @Test
    fun `one row on reads only the new row`() = following(FakeReads()) { reads, loader, screen ->
        settle()
        screen.value = at(1)
        settle()
        assertEquals(listOf(9L), reads.guideReads[1])
        screen.value = at(0)
        settle()
        assertEquals("the way back reads nothing", 2, reads.guideReads.size)
    }

    @Test
    fun `in twenty thousand channels every stop is one small read`() = following(FakeReads()) { reads, loader, screen ->
        settle()
        val stops = listOf(5_000, 12_345, 19_996)
        for (first in stops) { screen.value = at(first); settle() }
        assertEquals(1 + stops.size, reads.guideReads.size)
        assertTrue(reads.guideReads.all { it.size <= 12 })
        assertTrue(reads.channelReads.all { it.size <= 44 })
        assertNotNull(loader.row(20_000).cells)
    }

    @Test
    fun `a new guide and another time are read once for the rows on screen`() = following(FakeReads()) { reads, loader, screen ->
        settle()
        loader.again()
        assertNotNull("the row keeps what it shows", loader.row(1).cells)
        screen.value = at(0, loader.turn)
        settle()
        assertEquals(2, reads.guideReads.size)
        screen.value = at(0, loader.turn, window.including(now - 30 * hour))
        settle()
        assertEquals(3, reads.guideReads.size)
    }

    @Test
    fun `a stored guide that goes on asks no provider`() = following(FakeReads()) { reads, _, screen ->
        rest()
        screen.value = at(50)
        rest()
        assertEquals(emptyList<Long>(), reads.shortReads)
    }

    @Test
    fun `an ended guide asks the providers of the rows on screen, one after the other and once`() =
        following(FakeReads(guideEnds = now - 60_000L)) { reads, loader, screen ->
            rest()
            assertEquals("the four rows on screen, not those near it", (1L..4L).toList(), reads.shortReads)
            assertEquals(1, reads.mostAtOnce)
            assertEquals(now + hour, loader.end(1))
            screen.value = at(1)
            rest()
            assertEquals("only the new row", (1L..5L).toList(), reads.shortReads)
            assertEquals(5, reads.guideReads.flatten().filter { it <= 5 }.size)
        }

    @Test
    fun `a row without any stored guide is empty first and fills with the answer`() = following(FakeReads(guideEnds = null)) { reads, loader, _ ->
        settle()
        assertEquals("one quiet gap", listOf(null), loader.row(1).cells?.map { it.programme })
        rest()
        assertEquals(now + hour, loader.end(1))
        assertEquals(4, reads.shortReads.size)
    }

    @Test
    fun `a provider with nothing to say is asked again only after its answer is too old`() =
        following(FakeReads(guideEnds = null, short = false)) { reads, loader, screen ->
            rest()
            for (first in listOf(100, 0)) { screen.value = at(first); rest() }
            assertEquals((1L..4L) + (101L..104L), reads.shortReads)
            assertEquals(listOf(null), loader.row(1).cells?.map { it.programme })
            clock += SHORT_GUIDE_KEPT_MS
            screen.value = at(1)
            rest()
            assertEquals((2L..5L).toList(), reads.shortReads.drop(8))
        }

    @Test
    fun `scrolling fast asks no provider, and gives up what is on its way`() =
        following(FakeReads(guideEnds = null, answerMs = 200)) { reads, loader, screen ->
            for (first in 0..60) { screen.value = at(first); delay(5) }
            assertEquals(emptyList<Long>(), reads.shortReads)
            screen.value = at(100)
            delay(300)
            screen.value = at(200)
            rest(answers = 4 * 200)
            assertEquals("one given up, then the four rows it stopped at", listOf(101L) + (201L..204L), reads.shortReads)
            assertEquals(1, reads.mostAtOnce)
            assertNull(loader.end(101))
            screen.value = at(100)
            rest(answers = 4 * 200)
            assertEquals("back again it is asked again", now + hour, loader.end(101))
        }

    @Test
    fun `a new guide keeps the short one on show and asks for it again`() = following(FakeReads(guideEnds = null)) { reads, loader, screen ->
        rest()
        loader.again()
        screen.value = at(0, loader.turn)
        delay(90)
        assertEquals("not blank in between", now + hour, loader.end(1))
        rest()
        assertEquals(8, reads.shortReads.size)
    }

    @Test
    fun `a row says it has no guide as soon as nobody can have one`() =
        following(FakeReads(guideEnds = null, short = false, fillable = false)) { _, loader, _ ->
            assertFalse("not before its guide was read", loader.row(1).noGuide)
            settle()
            assertTrue(loader.row(1).noGuide)
        }

    @Test
    fun `a row whose provider can be asked says nothing before the answer`() =
        following(FakeReads(guideEnds = null, short = false)) { reads, loader, screen ->
            settle()
            assertFalse(loader.row(1).noGuide)
            rest()
            assertTrue("it answered with nothing", loader.row(1).noGuide)
            loader.again()
            screen.value = at(0, loader.turn)
            delay(90)
            assertTrue("no blink while it is read again", reads.guideReads.size == 2 && loader.row(1).noGuide)
        }

    @Test
    fun `a row with programmes never says it has none`() {
        for (reads in listOf(FakeReads(), FakeReads(guideEnds = null))) following(reads) { _, loader, _ ->
            settle()
            assertFalse(loader.row(1).noGuide)
            rest()
            assertFalse(loader.row(1).noGuide)
        }
    }
}
