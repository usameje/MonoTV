package tv.own.owntv.features.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/** Headings in a list: where they show and what they do to the counts. */
class LiveHeadingsTest {

    @Test
    fun `headings show only in the provider's order of a category or All`() {
        assertTrue(showsHeadings(LiveKey.Folder(1), "", SortMode.PLAYLIST))
        assertTrue(showsHeadings(LiveKey.All, " ", SortMode.PLAYLIST))
        assertFalse(showsHeadings(LiveKey.Folder(1), "", SortMode.ALPHA))
        assertFalse(showsHeadings(LiveKey.Folder(1), "north", SortMode.PLAYLIST))
        listOf(LiveKey.Favorites, LiveKey.History, LiveKey.Catchup, LiveKey.Custom("custom:a")).forEach {
            assertFalse(showsHeadings(it, "", SortMode.PLAYLIST))
        }
    }

    @Test
    fun `a heading that only repeats the category's name is left out of that category`() {
        val headings = mapOf(10L to ChannelHeading("NORTH SPORTS", 1), 11L to ChannelHeading("Tennis", 1), 12L to ChannelHeading("", 1), 13L to ChannelHeading("North Sports", 2))
        fun out(key: LiveKey, name: String?, sort: SortMode = SortMode.PLAYLIST) = headingsLeftOut(headings, key, "", sort, name)
        assertEquals(setOf(10L), out(LiveKey.Folder(1), "North-Sports"))
        val whole = mapOf(10L to ChannelHeading("AR| North Sports HD", 1))
        assertEquals("the heading keeps what the category's name lost", setOf(10L), headingsLeftOut(whole, LiveKey.Folder(1), "", SortMode.PLAYLIST, "North Sports"))
        assertEquals(emptySet<Long>(), out(LiveKey.Folder(1), "North"))
        assertEquals("a plain line stays", emptySet<Long>(), out(LiveKey.Folder(1), "★"))
        assertEquals(emptySet<Long>(), out(LiveKey.Folder(1), null))
        assertEquals("All tells the categories apart by them", emptySet<Long>(), out(LiveKey.All, "North Sports"))
        assertEquals("another order shows none of them", setOf(10L, 11L, 12L), out(LiveKey.Folder(1), "North", SortMode.ALPHA))
    }

    @Test
    fun `counts leave the headings out`() {
        val headings = mapOf(10L to ChannelHeading("A", 1), 11L to ChannelHeading("B", 1), 12L to ChannelHeading("C", 2))
        val counts = mapOf(LiveKey.Folder(1) to 20, LiveKey.Folder(3) to 5, LiveKey.All to 40, LiveKey.Favorites to 4)
        // Category 2 is hidden: All does not count it, so its heading is not taken off either.
        assertEquals(
            mapOf(LiveKey.Folder(1) to 18, LiveKey.Folder(3) to 5, LiveKey.All to 38, LiveKey.Favorites to 4),
            counts.withoutHeadings(headings, hiddenCategories = setOf(2)),
        )
        assertEquals(37, counts.withoutHeadings(headings, emptySet()).getValue(LiveKey.All))
        assertEquals(counts, counts.withoutHeadings(emptyMap(), emptySet()))
    }
}
