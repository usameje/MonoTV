package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.LiveListChannels

/** Focus after a channel was taken out of Recently watched: on its neighbour, and never lost. */
class LiveRemoveRecentTest {
    private val ids = listOf(1L, 2L, 3L)

    /** The first, a middle and the last channel, each with the one now in its place. */
    private val neighbours = mapOf(1L to 2L, 2L to 3L, 3L to 2L)

    @Test
    fun `among the cards`() {
        for ((gone, next) in neighbours) {
            val left = ids - gone
            val to = followInGrid(LiveSpot(gone, ids.indexOf(gone)), moved = null, left.size, left::getOrNull) { id -> left.indexOf(id).takeIf { it >= 0 } }!!
            assertEquals("the channel itself is not looked for", null, left.indexOf(to.channelId).takeIf { it >= 0 })
            assertEquals("$gone", next, left[to.index.coerceIn(left.indices)])
        }
    }

    private fun channels(ids: List<Long>) = LiveListChannels(ids.toLongArray(), IntArray(ids.size) { it })

    @Test
    fun `in the guide`() {
        for ((gone, next) in neighbours) {
            val row = channels(ids).rowFor(GridTarget(channelId = gone))!!
            val after = channels(ids - gone)
            val followed = after.followed(TimetableStop(gone, ids.indexOf(gone), 1), row)
            assertEquals("$gone", next, after.ids[followed.row!!])
            assertEquals("its row took the focus with it", true, followed.sent)
        }
    }

    @Test
    fun `the only channel in the guide sends focus on too`() {
        val followed = channels(emptyList()).followed(TimetableStop(1, 0, 1), row = 0)
        assertNull(followed.row)
        assertEquals(true, followed.sent)
    }

    @Test
    fun `a channel that stays keeps the focus`() {
        assertEquals(GuideFollow(1, sent = false), channels(ids).followed(TimetableStop(2, 1, 1), row = 1))
        assertEquals("one above it went", GuideFollow(0, sent = true), channels(ids - 1L).followed(TimetableStop(2, 1, 1), row = 1))
    }

    @Test
    fun `an empty list without a row in the category list leads to its pill in both views`() {
        val rows = listOf(LiveKey.All, LiveKey.Folder(1))
        for ((key, pill) in listOf(LiveKey.History to LivePill.CATEGORY, LiveKey.Favorites to LivePill.FAVORITES)) {
            assertEquals(pill, LivePills.of(key))
            assertEquals("not to the category list beside the timetable", false, LivePills.ownRow(key, rows))
        }
        assertEquals(LivePill.CATEGORY, LivePills.of(LiveKey.Folder(1)))
        assertEquals("the category list beside the timetable has it", true, LivePills.ownRow(LiveKey.Folder(1), rows))
    }

    private fun row(key: LiveKey, ids: List<Long>) = LiveHomeRow(key, ids.map { ChannelEntity(id = it, sourceId = 1, name = "North $it", streamUrl = "") })

    @Test
    fun `in Home's row`() {
        val folder = row(LiveKey.Folder(5), listOf(51, 52))
        for ((gone, next) in neighbours) {
            val memory = LiveHomeMemory()
            memory.note(listOf(row(LiveKey.History, ids), folder), LiveKey.History, ids.indexOf(gone))
            val after = listOf(row(LiveKey.History, ids - gone), folder)
            assertEquals("$gone", next, memory.place(after)!!.let { after[it.row].channels[it.card].id })
        }
        val memory = LiveHomeMemory()
        memory.note(listOf(row(LiveKey.History, listOf(1)), folder), LiveKey.History, 0)
        assertEquals("the only one: the row now in its place", HomePlace(0, 0), memory.place(listOf(folder)))
        assertNull("no row at all: Home's own message", memory.place(emptyList()))
    }
}
