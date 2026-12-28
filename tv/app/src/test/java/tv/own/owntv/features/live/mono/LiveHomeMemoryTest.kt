package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem

/** Focus on Home: along a row, between the rows, and back to the same card. */
class LiveHomeMemoryTest {
    private val memory = LiveHomeMemory()
    private val folder = LiveKey.Folder(5)

    private fun row(key: LiveKey, vararg ids: Long, more: Boolean = true) =
        LiveHomeRow(key, ids.map { ChannelEntity(id = it, sourceId = 1, name = "North $it", streamUrl = "", categoryId = it / 10) }, more = more)

    private val rows = listOf(row(LiveKey.Favorites, 1, 2, 3), row(LiveKey.History, 11, 12), row(folder, 51, 52, 53, 54))

    private fun step(row: Int, card: Int, move: GridMove) = memory.step(rows, HomePlace(row, card), move)

    @Test
    fun `it begins on the first card of the first row`() {
        assertEquals(HomePlace(0, 0), memory.place(rows))
        assertNull(memory.place(emptyList()))
    }

    @Test
    fun `along a row to See all, and out at the start`() {
        assertEquals(HomeStep.To(HomePlace(0, 1)), step(0, 0, GridMove.END))
        assertEquals("See all stands after the channels", HomeStep.To(HomePlace(0, 3)), step(0, 2, GridMove.END))
        assertEquals(HomeStep.Stay, step(0, 3, GridMove.END))
        assertEquals(HomeStep.To(HomePlace(0, 2)), step(0, 3, GridMove.START))
        assertEquals(HomeStep.Start, step(1, 0, GridMove.START))
    }

    @Test
    fun `up and down go to the first card of the next row, whatever was used there last`() {
        assertEquals(HomeStep.To(HomePlace(1, 0)), step(0, 2, GridMove.DOWN))
        memory.note(rows, folder, 3)
        assertEquals(HomeStep.To(HomePlace(2, 0)), step(1, 0, GridMove.DOWN))
        assertEquals(HomeStep.Stay, step(2, 3, GridMove.DOWN))
        assertEquals(HomeStep.Above, step(0, 2, GridMove.UP))
        memory.note(rows, LiveKey.History, 2)
        assertEquals("also after See all", HomeStep.To(HomePlace(1, 0)), step(2, 3, GridMove.UP))
    }

    @Test
    fun `down from the pills starts the row that was left at its first card`() {
        memory.note(rows, folder, 3)
        assertEquals("back from the player: the card that was left", HomePlace(2, 3), memory.place(rows))
        memory.restartRow()
        assertEquals(HomePlace(2, 0), memory.place(rows))
    }

    @Test
    fun `back from the player it is on the channel watched last, when the row has it`() {
        memory.note(rows, folder, 0)
        memory.played(rows, 53)
        assertEquals(HomePlace(2, 2), memory.place(rows))
        memory.played(rows, 1)
        assertEquals("another row's channel does not move focus there", HomePlace(2, 2), memory.place(rows))
        memory.played(rows, null)
        assertEquals(HomePlace(2, 2), memory.place(rows))
    }

    @Test
    fun `a row that changed keeps the channel, else its place`() {
        memory.note(rows, LiveKey.History, 1)
        assertEquals("moved to the front", HomePlace(1, 0), memory.place(listOf(rows[0], row(LiveKey.History, 12, 11), rows[2])))
        assertEquals("removed", HomePlace(1, 0), memory.place(listOf(rows[0], row(LiveKey.History, 11), rows[2])))
        assertEquals("the row is gone: the one in its place", HomePlace(1, 0), memory.place(listOf(rows[0], rows[2])))
        assertEquals("a row came before it", HomePlace(2, 1), memory.place(listOf(row(folder, 51), rows[0], rows[1])))
    }

    @Test
    fun `See all stays See all when the row grows`() {
        memory.note(rows, LiveKey.History, 2)
        assertEquals(HomePlace(1, 3), memory.place(listOf(rows[0], row(LiveKey.History, 13, 11, 12))))
    }

    @Test
    fun `a row without more ends on its last channel, also for a See all that is gone`() {
        val short = listOf(rows[0], row(LiveKey.History, 11, 12, more = false), rows[2])
        assertEquals(HomeStep.To(HomePlace(1, 1)), memory.step(short, HomePlace(1, 0), GridMove.END))
        assertEquals(HomeStep.Stay, memory.step(short, HomePlace(1, 1), GridMove.END))
        memory.note(rows, LiveKey.History, 2)
        assertEquals("it stood on See all", HomePlace(1, 1), memory.place(short))
    }

    @Test
    fun `another profile begins at the top`() {
        memory.note(rows, folder, 3)
        memory.clear()
        assertNull(memory.list)
        assertEquals(HomePlace(0, 0), memory.place(rows))
    }

    @Test
    fun `a category locked meanwhile is gone with its channels`() {
        val rail = listOf(LiveRailItem(LiveKey.Favorites), LiveRailItem(LiveKey.History), LiveRailItem(folder, locked = true, sealed = true))
        val left = closedRows(rows, rail, sealed = setOf(1L, 5L))
        assertEquals("its row, and the row it leaves without a channel", listOf(LiveKey.Favorites), left.map { it.key })
        assertEquals(listOf(1L, 2L, 3L), left.single().channels.map { it.id })
        assertTrue("still the way to the rest", left.single().more)
        assertTrue(closedRows(rows, rail.dropLast(1), sealed = emptySet()) == rows)
    }
}
