package tv.own.owntv.features.live.mono

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** How often the timetable reads: once for all rows on screen at each stop, and nothing for the rest. */
class TimetableLoaderTest {
    private val now = 1_000_000L * 30 * 60_000L
    private val hour = 3_600_000L
    private val window = TimeWindow.around(now)

    private fun programme(id: Long, start: Long, stop: Long) = EpgProgrammeEntity(sourceId = 1, epgChannelId = "g$id", startMs = start, stopMs = stop, title = "Show")

    private inner class FakeReads(val guideEnds: Long = now + hour) : TimetableReads {
        val channelReads = ArrayList<List<Long>>()
        val guideReads = ArrayList<List<Long>>()
        val shortReads = ArrayList<Long>()

        override suspend fun channels(ids: List<Long>): List<ChannelEntity> {
            channelReads += ids
            return ids.map { ChannelEntity(id = it, sourceId = 1, categoryId = 1, remoteId = "r$it", name = "Channel $it", streamUrl = "") }
        }

        override suspend fun guide(channels: List<ChannelEntity>, window: TimeWindow): Map<Long, List<EpgProgrammeEntity>> {
            guideReads += channels.map { it.id }
            return channels.associate { it.id to listOf(programme(it.id, now - hour, guideEnds)) }
        }

        override suspend fun withShortGuide(channel: ChannelEntity, window: TimeWindow): List<EpgProgrammeEntity> {
            shortReads += channel.id
            return listOf(programme(channel.id, now - hour, now + hour))
        }
    }

    private val ids = LongArray(20_000) { it + 1L }

    /** Runs [block] with the loader following what is on screen. */
    private fun following(reads: FakeReads, block: suspend CoroutineScope.(FakeReads, TimetableLoader, MutableStateFlow<RowsOnScreen>) -> Unit) = runBlocking {
        val loader = TimetableLoader(reads, settleMs = 60)
        val screen = MutableStateFlow(at(0))
        val job = launch { loader.follow(screen) }
        block(reads, loader, screen)
        job.cancelAndJoin()
    }

    private fun at(first: Int, turn: Int = 0, window: TimeWindow = this.window) = RowsOnScreen(ids, first, first + 3, turn, window)
    private suspend fun settle() = delay(300)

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
    fun `the short guide is asked for once, and only when the stored one has ended`() {
        following(FakeReads(guideEnds = now - 60_000L)) { reads, loader, _ ->
            settle()
            repeat(3) { loader.fillFocused(1, window, now) }
            assertEquals(listOf(1L), reads.shortReads)
            assertEquals(now + hour, loader.row(1).cells?.last { it.programme != null }?.to)
        }
        following(FakeReads()) { reads, loader, _ ->
            settle()
            loader.fillFocused(1, window, now)
            assertEquals(emptyList<Long>(), reads.shortReads)
        }
    }

    @Test
    fun `cards read their channels and no guide`() = runBlocking {
        val reads = FakeReads()
        val job = launch { TimetableLoader(reads, settleMs = 1).followCards(MutableStateFlow(at(0))) }
        settle()
        assertEquals(1, reads.channelReads.size)
        assertEquals(0, reads.guideReads.size)
        job.cancelAndJoin()
    }
}
