package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveGuideGroups
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveKey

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

    private fun groups(ids: List<Long>, withGuide: Set<Long>) =
        LiveGuideGroups(ids.toLongArray(), BooleanArray(ids.size) { ids[it] in withGuide }, IntArray(ids.size) { it })

    private fun LiveGuideGroups.at(place: TimetablePlace?): Long? = when (place) {
        is TimetablePlace.Row -> withGuide[place.index]
        is TimetablePlace.Card -> withoutGuide[place.index]
        else -> null
    }

    @Test
    fun `in the guide, with and without one`() {
        for (withGuide in listOf(ids.toSet(), emptySet(), setOf(1L, 3L))) for ((gone, next) in neighbours) {
            val before = groups(ids, withGuide)
            val place = before.placeFor(GridTarget(channelId = gone))!!
            val after = groups(ids - gone, withGuide)
            val followed = after.followed(TimetableStop(gone, ids.indexOf(gone), 1), place)
            assertEquals("$gone $withGuide", next, after.at(followed.place))
            assertEquals("its row took the focus with it", true, followed.sent)
        }
    }

    @Test
    fun `the only channel in the guide sends focus on too`() {
        val followed = groups(emptyList(), emptySet()).followed(TimetableStop(1, 0, 1), TimetablePlace.Row(0))
        assertNull(followed.place)
        assertEquals(true, followed.sent)
    }

    @Test
    fun `a channel that stays keeps the focus`() {
        val all = groups(ids, ids.toSet())
        assertEquals(GuideFollow(TimetablePlace.Row(1), sent = false), all.followed(TimetableStop(2, 1, 1), TimetablePlace.Row(1)))
        val other = groups(ids - 1L, ids.toSet())
        assertEquals("one above it went", GuideFollow(TimetablePlace.Row(0), sent = true), other.followed(TimetableStop(2, 1, 1), TimetablePlace.Row(1)))
    }

    @Test
    fun `an empty list with a pill of its own leads there in both views`() {
        val rows = listOf(LiveKey.All, LiveKey.Folder(1))
        for ((key, pill) in listOf(LiveKey.History to LivePill.RECENT, LiveKey.Favorites to LivePill.FAVORITES)) {
            assertEquals(pill, LivePills.of(key))
            assertEquals("not to the category list beside the timetable", false, LivePills.ownRow(key, rows))
            assertEquals(pill, LivePills.inGuide(key))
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
