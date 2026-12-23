package tv.own.owntv.features.live.mono

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey

/** Where focus comes back to, and how it gets into a list whose rows are not there. */
class LiveFocusMemoryTest {
    private val sports = LiveKey.Folder(1)
    private val news = LiveKey.Folder(2)

    @Test
    fun `each list has a place of its own`() {
        val memory = LiveFocusMemory()
        memory.note(sports, 10, 4)
        memory.note(news, 20, 7)
        assertEquals(LiveSpot(10, 4), memory.at(sports))
        memory.restart(sports)
        assertNull(memory.at(sports))
        assertEquals(LiveSpot(20, 7), memory.at(news))
        memory.clear()
        assertNull("another profile starts with nothing", memory.at(news))
    }

    @Test
    fun `after the player the channel watched last wins when it is in the list`() {
        val memory = LiveFocusMemory()
        memory.note(sports, 10, 4)
        assertEquals(LiveSpot(12, 6), memory.afterPlayer(sports, 12) { id -> 6.takeIf { id == 12L } })
        assertEquals("zapped into another list", LiveSpot(10, 4), memory.afterPlayer(sports, 99) { null })
        assertEquals(LiveSpot(10, 4), memory.afterPlayer(sports, null) { 1 })
        assertNull(memory.afterPlayer(news, 99) { null })
    }

    /** A list of [ids]; the rows in [loaded] are in memory. Reading it again brings the ones around the place asked for. */
    private class Grid(var ids: List<Long>, var loaded: IntRange, val headings: Set<Int> = emptySet()) : GridPort {
        var reads = 0
        var reading = false
        var focused: Int? = null
        val shown = mutableListOf<Int>()

        override fun state(index: Int) = when {
            reading -> RowState.LOADING
            ids.isEmpty() -> RowState.EMPTY
            index.coerceIn(ids.indices) in loaded -> RowState.READY
            else -> RowState.MISSING
        }
        override fun reload(index: Int) { reads++; reading = true; loaded = index..index + 120 }
        override suspend fun awaitChange(index: Int, old: RowState) { reading = !reading && old == RowState.MISSING }
        override fun indexOf(channelId: Long) = ids.indexOf(channelId).takeIf { it in loaded }
        override fun nearest(index: Int) = (index.coerceIn(ids.indices)..ids.lastIndex).firstOrNull { it !in headings }
        override suspend fun show(index: Int): Boolean { shown += index; return index in loaded }
        override fun focus(index: Int): Boolean { if (index !in loaded) return false; focused = index; return true }
    }

    @Test
    fun `the same list chosen again far down puts focus on its first channel`() = runBlocking {
        val grid = Grid(List(5_000) { it.toLong() }, loaded = 3_000..4_000, headings = setOf(0))
        assertTrue(enterGrid(grid, GridTarget()))
        assertEquals("the first rows were read again, once", 1, grid.reads)
        assertEquals("past the heading", 1, grid.focused)
        assertEquals("never asked for a card that was not there", listOf(1), grid.shown)
    }

    @Test
    fun `rows in memory are not read again`() = runBlocking {
        val grid = Grid(List(50) { it.toLong() }, loaded = 0..49)
        assertTrue(enterGrid(grid, GridTarget()))
        assertEquals(0, grid.reads)
        assertEquals(0, grid.focused)
    }

    @Test
    fun `the channel counts, not its old place, and a gone one gives way to its neighbour`() = runBlocking {
        val grid = Grid(listOf(5, 6, 7, 8), loaded = 0..3)
        assertTrue(enterGrid(grid, GridTarget(1, channelId = 8)))
        assertEquals(3, grid.focused)
        assertTrue(enterGrid(grid, GridTarget(2, channelId = 99)))
        assertEquals(2, grid.focused)
        assertTrue(enterGrid(grid, GridTarget(40, channelId = 99)))
        assertEquals(3, grid.focused)
    }

    @Test
    fun `the page opens with the card focus will enter, never with a channel of another list`() = runBlocking {
        val memory = LiveFocusMemory()
        val grid = Grid(listOf(5, 6, 7, 8), loaded = 0..3, headings = setOf(0))
        val playedElsewhere = 99L
        fun shown(afterPlayer: Boolean = false, played: Long? = playedElsewhere) =
            grid.cardFor(GridTarget.of(memory.next(sports, afterPlayer, played, grid::indexOf)))
        memory.note(news, 7, 2)
        assertEquals("nothing used here yet: the first card, past the heading", 1, shown())
        memory.note(sports, 8, 3)
        assertEquals("the card used last", 3, shown())
        assertEquals("a channel played before does not count on a plain visit", 3, shown(played = 6))
        assertEquals("back from the player it does", 1, shown(afterPlayer = true, played = 6))
        assertEquals(3, shown(afterPlayer = true))
        for (target in listOf(GridTarget(), GridTarget(3, 8), GridTarget(1, 99))) {
            assertTrue(enterGrid(grid, target))
            assertEquals("the same card as focus", grid.focused, grid.cardFor(target))
        }
    }

    @Test
    fun `an empty or closed list takes no focus`() = runBlocking {
        assertFalse(enterGrid(Grid(emptyList(), IntRange.EMPTY), GridTarget()))
    }

    /** Focus on [spot] in a list that now holds [ids], with only [loaded] in memory. */
    private fun follow(spot: LiveSpot, ids: List<Long>, loaded: IntRange = ids.indices, moved: LiveSpot? = null) =
        followInGrid(spot, moved, ids.size, { ids[it].takeIf { _ -> it in loaded } }) { id -> ids.indexOf(id).takeIf { it in loaded } }

    @Test
    fun `focus follows its channel in a list that changed`() {
        assertNull("it still stands there", follow(LiveSpot(2, 1), listOf(1, 2, 3)))
        assertEquals("moved", GridTarget(2, 2), follow(LiveSpot(2, 1), listOf(1, 3, 2)))
        assertEquals("gone: the card now in its place", GridTarget(1, 2), follow(LiveSpot(2, 1), listOf(1, 3)))
        assertEquals("the last one gone", GridTarget(2, 3), follow(LiveSpot(3, 2), listOf(1, 2)))
        assertNull(follow(LiveSpot(3, 2), emptyList()))
    }

    @Test
    fun `a channel moved far away is followed to where it was put`() {
        val ids = (1L..500L).toList() + 1000L
        assertEquals(GridTarget(500, 1000), follow(LiveSpot(1000, 3), ids, 0..100, moved = LiveSpot(1000, 500)))
        assertEquals("another channel's move", GridTarget(3, 1000), follow(LiveSpot(1000, 3), ids, 0..100, moved = LiveSpot(7, 500)))
        assertNull("its row is only not in memory", follow(LiveSpot(1000, 300), ids, 0..100))
    }
}
