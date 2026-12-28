package tv.own.owntv.features.live.mono

import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveFound
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveNowPlaying
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.ListStart
import tv.own.owntv.features.live.ShownCategory
import tv.own.owntv.features.live.listStart
import tv.own.owntv.ui.components.OwnTVIcon

/** The page's small rules: what stands in the cards' place, the list's order, and how often the guide is read. */
class LivePageRulesTest {
    private fun content(noPlaylist: Boolean = false, sealed: Boolean = false, cards: Int = 0, loading: Boolean = false) =
        LiveContent.of(noPlaylist, sealed, cards, loading)

    @Test
    fun `a closed category shows its lock and nothing about its channels`() {
        assertEquals(LiveContent.LOCKED, content(sealed = true, cards = 40))
        assertEquals(LiveContent.LOCKED, content(sealed = true, loading = true))
        assertTrue(LiveContent.LOCKED.hasButton)
    }

    @Test
    fun `every other state`() {
        assertEquals(LiveContent.NO_PLAYLIST, content(noPlaylist = true, sealed = true))
        assertEquals(LiveContent.CARDS, content(cards = 1, loading = true))
        assertEquals(LiveContent.LOADING, content(loading = true))
        assertEquals(LiveContent.EMPTY, content())
        assertFalse(LiveContent.EMPTY.hasButton)
    }

    @Test
    fun `a list without channels stops the preview and names itself, and only then`() {
        val none = LiveContent.entries.filter { it.hasNoChannel }
        assertEquals(listOf(LiveContent.NOTHING_FOUND, LiveContent.ONLY_CATEGORIES, LiveContent.EMPTY, LiveContent.HOME_EMPTY), none)
        assertFalse("a list still being read keeps the preview", content(loading = true).hasNoChannel)
    }

    @Test
    fun `Home shows its rows, or a way to the categories`() {
        assertEquals(LiveContent.NO_PLAYLIST, LiveContent.ofHome(noPlaylist = true, rows = 2))
        assertEquals(LiveContent.LOADING, LiveContent.ofHome(noPlaylist = false, rows = null))
        assertEquals(LiveContent.CARDS, LiveContent.ofHome(noPlaylist = false, rows = 1))
        assertEquals(LiveContent.HOME_EMPTY, LiveContent.ofHome(noPlaylist = false, rows = 0))
        assertTrue(LiveContent.HOME_EMPTY.hasButton)
    }

    @Test
    fun `a search shows its channels, says that only categories were found, or offers another search`() {
        fun answer(categories: Int, vararg ids: Long) =
            LiveAnswer(List(categories) { LiveRailItem(LiveKey.Folder(it.toLong())) }, LiveFound(ids.toList()))
        assertEquals(LiveContent.NO_PLAYLIST, LiveContent.ofSearch(noPlaylist = true, answer(1, 1L), cards = 1))
        assertEquals(LiveContent.LOADING, LiveContent.ofSearch(noPlaylist = false, answer = null, cards = 0))
        assertEquals("found, not drawn yet", LiveContent.LOADING, LiveContent.ofSearch(noPlaylist = false, answer(0, 1L), cards = 0))
        assertEquals(LiveContent.CARDS, LiveContent.ofSearch(noPlaylist = false, answer(2, 1L), cards = 1))
        assertEquals(LiveContent.ONLY_CATEGORIES, LiveContent.ofSearch(noPlaylist = false, answer(1), cards = 0))
        assertEquals(LiveContent.NOTHING_FOUND, LiveContent.ofSearch(noPlaylist = false, answer(0), cards = 0))
        assertTrue(LiveContent.NOTHING_FOUND.hasButton)
        assertFalse("the categories above it take the focus", LiveContent.ONLY_CATEGORIES.hasButton)
    }

    @Test
    fun `an empty list has its pill's icon`() {
        assertEquals(OwnTVIcon.FAVORITE, emptyListIcon(LiveKey.Favorites))
        assertEquals(OwnTVIcon.HISTORY, emptyListIcon(LiveKey.History))
        assertEquals(OwnTVIcon.LIVE_TV, emptyListIcon(LiveKey.Folder(1)))
    }

    @Test
    fun `catch-up stands after all channels, or first of the rest without it`() {
        fun items(vararg keys: LiveKey) = keys.map { LiveRailItem(it) }
        val folder = LiveKey.Folder(1)
        assertEquals(
            listOf(LiveKey.Favorites, LiveKey.History, LiveKey.All, LiveKey.Catchup, folder),
            liveListOrder(items(LiveKey.Favorites, LiveKey.History, LiveKey.Catchup, LiveKey.All, folder)).map { it.key },
        )
        assertEquals(listOf(LiveKey.Favorites, LiveKey.Catchup, folder), liveListOrder(items(LiveKey.Favorites, LiveKey.Catchup, folder)).map { it.key })
        assertEquals(listOf(LiveKey.All, folder), liveListOrder(items(LiveKey.All, folder)).map { it.key })
    }

    @Test
    fun `a list entered further down is read with all that is above it, unless that is too much`() {
        assertEquals(ListStart(null, 120), listStart(0))
        assertEquals(ListStart(null, 420), listStart(300))
        assertEquals(ListStart(14_940, 120), listStart(15_000))
        assertTrue("another visit reads the same list afresh", ShownCategory(LiveKey.All, false) != ShownCategory(LiveKey.All, false, visit = 1))
    }

    @Test
    fun `the bar shows only while the programme is on`() {
        val programme = XtEpgEntry("Evening Report", null, startMs = 1_000, stopMs = 3_000)
        assertEquals(0.5f, nowProgress(programme, 2_000)!!, 0.001f)
        assertNull(nowProgress(programme, 3_000))
        assertNull(nowProgress(programme, 999))
    }

    @Test
    fun `scrolling reads the guide once, when it stops, and again each minute`() = runBlocking {
        val reads = AtomicInteger()
        val asked = mutableListOf<List<Long>>()
        val scope = CoroutineScope(Dispatchers.Unconfined + Job())
        val board = LiveNowPlaying(scope) { channels -> reads.incrementAndGet(); asked += channels.map { it.id }; emptyMap() }
        fun screen(from: Long) = List(12) { ChannelEntity(id = from + it, sourceId = 1, name = "North", streamUrl = "") }
        val visible = MutableStateFlow(screen(0))
        val minute = MutableStateFlow(1L)
        val job = launch(Dispatchers.Default) { readNowInfo(visible, minute, settleMs = 100, ensure = board::ensure, refresh = board::refresh) }
        repeat(10) { visible.value = screen(it * 4L); delay(10) }
        delay(400)
        assertEquals("ten rows passed, one read", 1, reads.get())
        assertEquals(screen(36).map { it.id }, asked.single())

        visible.value = screen(32)
        delay(300)
        assertEquals("only what is new", listOf<Long>(32, 33, 34, 35), asked.last())
        visible.value = screen(36)
        delay(300)
        assertEquals("all known: no read", 2, reads.get())
        minute.value = 2L
        delay(200)
        assertEquals("one for the whole screen", 3, reads.get())
        assertEquals(12, asked.last().size)
        job.cancel()
        scope.cancel()
    }

    @Test
    fun `Favourites lists the favourite channels and the favourite categories alone`() {
        val news = LiveRailItem(LiveKey.Folder(1), "News", favourite = true)
        val sports = LiveRailItem(LiveKey.Folder(2), "Sports")
        val own = LiveRailItem(LiveKey.Custom("a"), "Mine", favourite = true)
        val rail = listOf(LiveRailItem(LiveKey.Favorites), LiveRailItem(LiveKey.History), LiveRailItem(LiveKey.All), news, own, sports)
        assertEquals(listOf(LiveKey.Favorites, news.key, own.key), liveListItems(rail, favourites = true).map { it.key })
        assertEquals(listOf(LiveKey.All, news.key, own.key, sports.key), liveListItems(rail, favourites = false).map { it.key })
        assertEquals("no favourite category yet", listOf(LiveKey.Favorites), liveListItems(rail - news - own, favourites = true).map { it.key })
    }

    @Test
    fun `the list stays on the favourites until something else is opened`() {
        val scope = LiveListScope()
        assertTrue("started on Favourites", scope.favourites(LiveKey.Favorites))
        assertFalse(scope.favourites(LiveKey.Folder(1)))
        scope.set(favourites = true)
        assertTrue("a favourite category chosen in it", scope.favourites(LiveKey.Folder(1)))
        scope.set(favourites = false)
        assertFalse("every category again, though its channels still show", scope.favourites(LiveKey.Favorites))
        scope.forget()
        assertTrue(scope.favourites(LiveKey.Favorites))
    }
}
