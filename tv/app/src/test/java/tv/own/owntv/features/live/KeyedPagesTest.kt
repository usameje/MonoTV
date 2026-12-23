package tv.own.owntv.features.live

import androidx.paging.PagingData
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/** Each choice of a category has a list of its own, and a closed one has none. */
class KeyedPagesTest {
    private val locked = LiveKey.Folder(7)
    private val other = LiveKey.Folder(8)

    @Test
    fun `the old rows go with the choice and a closed category reads nothing`() {
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val read = mutableListOf<LiveKey>()
        val shown = MutableStateFlow(ShownCategory(other, sealed = false))
        val list = shown.keyedPages(scope) { key -> read += key; flowOf(PagingData.from(listOf("North"))) }
        val first = list.value
        assertEquals(other, first.key)

        shown.value = ShownCategory(locked, sealed = true)
        val closed = list.value
        assertEquals(locked, closed.key)
        assertNotSame(first.pages, closed.pages)
        assertEquals("closed: not even read", listOf<LiveKey>(other), read)

        shown.value = ShownCategory(locked, sealed = false)
        assertEquals(listOf<LiveKey>(other, locked), read)
        val open = list.value
        shown.value = ShownCategory(locked, sealed = false)
        assertSame("the player and back keeps the list", open, list.value)

        shown.value = ShownCategory(locked, sealed = true)
        assertNotSame(open.pages, list.value.pages)
        scope.cancel()
    }

    @Test
    fun `leaving a locked category or meeting a closed one stops what is shown`() {
        val rail = listOf(LiveRailItem(locked, locked = true, sealed = false), LiveRailItem(other), LiveRailItem(LiveKey.Folder(9), locked = true, sealed = true))
        assertTrue(rail.lockBetween(locked, other))
        assertTrue(rail.lockBetween(other, LiveKey.Folder(9)))
        assertFalse(rail.lockBetween(other, locked))
        assertFalse(rail.lockBetween(locked, locked))
    }

    @Test
    fun `a heading elsewhere does not change a list`() {
        val headings = mapOf(1L to ChannelHeading("North", 7), 2L to ChannelHeading("South", 8))
        assertEquals(emptySet<Long>(), headingsLeftOut(headings, locked, "", SortMode.PLAYLIST))
        assertEquals(setOf(1L), headingsLeftOut(headings, locked, "", SortMode.ALPHA))
        assertEquals(setOf(1L, 2L), headingsLeftOut(headings, LiveKey.Favorites, "", SortMode.PLAYLIST))
    }
}
