package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TmdbList
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.shared.components.RatingSource

class MonoBrowseLogicTest {
    private fun MonoBrowseNav.grid() = level.value as MonoBrowseLevel.Grid

    @Test
    fun `See all borrows the row's sort and leaves the saved one alone`() {
        // The view model holds the one borrowed sort; the grid level only names the row it came from.
        assertEquals(SortMode.RATING, effectiveSort(SortMode.ALPHA, seeAllSort(HUB_ROW_TOP_RATED)))
        assertEquals(SortMode.DATE_ADDED, effectiveSort(SortMode.ALPHA, seeAllSort(HUB_ROW_RECENT)))
        assertEquals(SortMode.ALPHA, effectiveSort(SortMode.ALPHA, seeAllSort(HUB_ROW_CATEGORIES)))
        // My List's See all and a category chip keep the saved sort.
        assertNull(seeAllSort(HUB_ROW_MY_LIST))
        assertNull(seeAllSort(null))
    }

    @Test
    fun `another category in the grid keeps the grid and moves its key`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.All, HUB_ROW_TOP_RATED, "__see_all__")
        nav.moveTo(LiveKey.Folder(7))
        assertEquals(LiveKey.Folder(7), nav.grid().key)
        // Back still lands on the card the grid was opened from.
        nav.close()
        assertEquals(MonoVodRestore.Hub(HUB_ROW_TOP_RATED, "__see_all__"), nav.restore.value)
    }

    @Test
    fun `My List See all opens the Favorites grid and Back returns to that card`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.Favorites, HUB_ROW_MY_LIST, "__see_all__")
        assertEquals(LiveKey.Favorites, nav.grid().key)
        nav.close()
        assertEquals(MonoBrowseLevel.Hub, nav.level.value)
        assertEquals(MonoVodRestore.Hub(HUB_ROW_MY_LIST, "__see_all__"), nav.restore.value)
    }

    private fun rail(vararg keys: LiveKey) = keys.map { LiveRailItem(it) }

    @Test
    fun `the strip lists All and the first folders, never Favorites or History`() {
        val rail = rail(LiveKey.All, LiveKey.Favorites, LiveKey.History, LiveKey.Folder(1), LiveKey.Folder(2))
        assertEquals(listOf(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2)), quickCategories(rail).map { it.key })
        val many = rail(LiveKey.All) + (1L..20L).map { LiveRailItem(LiveKey.Folder(it)) }
        assertEquals(1 + 12, quickCategories(many).size)
        assertTrue(quickCategories(listOf(LiveRailItem(LiveKey.Folder(3), sealed = true))).isEmpty())
    }

    @Test
    fun `the strip starts with the favourite categories, the user's own too, and no closed one`() {
        val rail = rail(LiveKey.Favorites, LiveKey.History, LiveKey.All) +
            LiveRailItem(LiveKey.Custom("a"), favourite = true) + LiveRailItem(LiveKey.Folder(9), favourite = true, sealed = true) +
            LiveRailItem(LiveKey.Folder(7), favourite = true) + rail(LiveKey.Custom("b"), LiveKey.Folder(1))
        assertEquals(listOf(LiveKey.All, LiveKey.Custom("a"), LiveKey.Folder(7), LiveKey.Folder(1)), quickCategories(rail).map { it.key })
    }

    @Test
    fun `the picker drops Favorites and History but keeps custom categories`() {
        val rail = rail(LiveKey.All, LiveKey.Favorites, LiveKey.History, LiveKey.Custom("c"), LiveKey.Folder(1))
        assertEquals(listOf(LiveKey.All, LiveKey.Custom("c"), LiveKey.Folder(1)), monoPickerItems(rail).map { it.key })
    }

    @Test
    fun `the category filter narrows with every letter and an empty one shows everything`() {
        val entries = rail(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2)).zip(listOf("All", "News", "أخبار"))
            .map { (item, name) -> MonoPickerEntry(item, name, detail = "VIP".takeIf { name == "News" }) }
        fun names(query: String) = matching(entries, query).map { it.name }
        assertEquals(listOf("All", "News", "أخبار"), names(" "))
        assertEquals(listOf("News"), names("n"))
        assertEquals(listOf("News"), names("vip"))
        assertEquals(listOf("أخبار"), names("أخ"))
        assertEquals(emptyList<String>(), names("newsx"))
    }

    @Test
    fun `the hub shows its rows in order, whatever categories there are, and none without titles`() {
        fun ui(cont: List<Int>, fav: List<Int>, tmdb: Map<TmdbList, List<Int>> = emptyMap()) = MonoHubUi<Int>(
            allLabelRes = 0, allCount = 0, heroSlides = emptyList(), heroTrailerKeys = emptyList(), trailerAllowed = false,
            continueItems = cont, favoriteItems = fav, topRatedItems = listOf(1), recentItems = listOf(1),
            tmdbRows = tmdbRows(MetadataType.MOVIE, tmdb),
            railItems = rail(LiveKey.All, LiveKey.Folder(1), LiveKey.Folder(2)), categoryCounts = mapOf(1L to 9, 2L to 9),
            continueCards = emptyMap(), hasAnyModal = false, restoreRowKey = null, restoreCardKey = null,
        )
        assertEquals(
            listOf(HUB_ROW_CONTINUE, HUB_ROW_MY_LIST, HUB_ROW_CATEGORIES, HUB_ROW_TOP_RATED, HUB_ROW_RECENT),
            hubRowKeys(ui(listOf(1), listOf(1))),
        )
        assertEquals(
            listOf(HUB_ROW_CATEGORIES, HUB_ROW_TOP_RATED, HUB_ROW_RECENT),
            hubRowKeys(ui(emptyList(), emptyList())),
        )
        assertEquals(HUB_ROW_MY_LIST, hubRowKeys(ui(emptyList(), listOf(1))).first())
        assertEquals(
            listOf(HUB_ROW_CATEGORIES, "hub_tmdb_MOVIE_POPULAR", "hub_tmdb_MOVIE_NEW_NETFLIX", HUB_ROW_TOP_RATED, HUB_ROW_RECENT),
            hubRowKeys(ui(emptyList(), emptyList(), mapOf(TmdbList.MOVIE_NEW_NETFLIX to listOf(2), TmdbList.MOVIE_POPULAR to listOf(1)))),
        )
    }

    @Test
    fun `back from the grid returns to the row it was opened from`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.All, HUB_ROW_RECENT, "__see_all__")
        nav.close()
        assertEquals(MonoBrowseLevel.Hub, nav.level.value)
        assertEquals(MonoVodRestore.Hub(HUB_ROW_RECENT, "__see_all__"), nav.restore.value)
    }

    @Test
    fun `back from a category returns to its chip`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.Folder(2), HUB_ROW_CATEGORIES, LiveKey.Folder(2).toString())
        nav.close()
        assertEquals(MonoVodRestore.Hub(HUB_ROW_CATEGORIES, LiveKey.Folder(2).toString()), nav.restore.value)
    }

    @Test
    fun `details return focus to where the title was opened`() {
        assertEquals(MonoVodRestore.Hero, detailsRestore("hero", inGrid = false, id = 1, cardKey = 1L, gridIndex = 0))
        assertEquals(MonoVodRestore.Grid(2, 403), detailsRestore("__grid__", inGrid = true, id = 2, cardKey = 2L, gridIndex = 403))
        assertEquals(MonoVodRestore.Hub("row", 3L), detailsRestore("row", inGrid = false, id = 3, cardKey = 3L, gridIndex = 0))
    }

    @Test
    fun `every choice of a category is a new visit, Details and Back are not`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.All, HUB_ROW_CATEGORIES, "all")
        val all = nav.grid().visit
        // Details far down the list and back: the same visit, so the grid keeps its place.
        nav.setRestore(MonoVodRestore.Grid(5403, 403))
        nav.setRestore(null)
        assertEquals(all, nav.grid().visit)
        // Another category from the picker, then the same one again from the hub: each starts at its top.
        nav.moveTo(LiveKey.Folder(7))
        val folder = nav.grid().visit
        assertTrue(folder != all)
        assertNull(nav.restore.value)
        nav.close()
        nav.open(LiveKey.Folder(7), HUB_ROW_CATEGORIES, "folder")
        assertTrue(nav.grid().visit !in listOf(all, folder))
    }

    @Test
    fun `back far down the grid finds the title by its place in the whole list`() {
        // 69,000 titles, 300 of them in memory from number 200 on: id 5403 sits at 403.
        val loaded = (5200L..5499L).toList()
        assertEquals(GridPlace(403, loaded = true), gridPlace(MonoVodRestore.Grid(5403, 403), loaded, before = 200, total = 69_000))
        // Another one was taken out before it: the title counts, not its old number.
        assertEquals(GridPlace(402, loaded = true), gridPlace(MonoVodRestore.Grid(5403, 403), loaded, before = 199, total = 68_999))
    }

    @Test
    fun `back to a title that is gone lands on the nearest one, not on the first`() {
        val loaded = (5200L..5499L).toList() - 5403L
        assertEquals(GridPlace(403, loaded = true), gridPlace(MonoVodRestore.Grid(5403, 403), loaded, before = 200, total = 68_999))
        // The last title of a list: the new last one.
        assertEquals(GridPlace(1, loaded = true), gridPlace(MonoVodRestore.Grid(9, 2), listOf(7L, 8L), before = 0, total = 2))
    }

    @Test
    fun `back to a place that is not in memory waits for it, an empty list for its titles`() {
        assertEquals(GridPlace(403, loaded = false), gridPlace(MonoVodRestore.Grid(5403, 403), (1L..90L).toList(), before = 0, total = 69_000))
        assertNull(gridPlace(MonoVodRestore.Grid(5403, 403), emptyList(), before = 0, total = 0))
    }

    @Test
    fun `a card is labelled with the stored source of its score`() {
        assertEquals(8.1 to RatingSource.IMDB, monoCardRating(81, "IMDB", 6.0))
        assertEquals(7.0 to RatingSource.TMDB, monoCardRating(70, "TMDB", 6.0))
        assertEquals(6.0 to RatingSource.PROVIDER, monoCardRating(60, "PROVIDER", 6.0))
        assertEquals(6.0 to RatingSource.PROVIDER, monoCardRating(null, "NONE", 6.0))
        assertEquals(null to RatingSource.PROVIDER, monoCardRating(null, "IMDB", 0.0))
    }

    @Test
    fun `visible indices past a shrunken list are skipped instead of peeked`() {
        // Favorites/History: the grid still reports the old layout (indices 0..6) but only 2 items are loaded.
        val items = listOf("a", "b")
        val peeked = mutableListOf<Int>()
        val result = visibleLoadedItems((0..6).toList(), items.size) { peeked += it; items[it] }
        assertEquals(listOf("a", "b"), result)
        assertEquals(listOf(0, 1), peeked)
    }

    @Test
    fun `visible items skip placeholders and an empty list`() {
        assertEquals(listOf("a", "c"), visibleLoadedItems(listOf(0, 1, 2), 3) { listOf("a", null, "c")[it] })
        assertEquals(emptyList<String>(), visibleLoadedItems(listOf(0, 1), 0) { error("must not peek") })
        assertEquals(emptyList<String>(), visibleLoadedItems(listOf(-1), 3) { error("must not peek") })
    }

    @Test
    fun `two rows after the visible ones are read too, and never past what is loaded`() {
        assertEquals(listOf(0, 1, 2, 3, 4, 5, 6, 7), indicesWithRowsAfter(listOf(0, 1), columns = 2, rows = 3).take(8))
        assertEquals((0..5).toList() + (6..15).toList(), indicesWithRowsAfter((0..5).toList(), columns = 5))
        assertEquals(emptyList<Int>(), indicesWithRowsAfter(emptyList(), columns = 5))
        // Only loaded titles are peeked: the extra indices past the list are dropped, placeholders skipped.
        val peeked = mutableListOf<Int>()
        val items = listOf("a", "b", null, "d")
        val loaded = visibleLoadedItems(indicesWithRowsAfter(listOf(0, 1), columns = 2), items.size) { peeked += it; items[it] }
        assertEquals(listOf("a", "b", "d"), loaded)
        assertEquals(listOf(0, 1, 2, 3), peeked)
    }

    @Test
    fun `a full poster cache keeps the titles being read and drops the rest`() {
        val cache = (1L..501L).associateWith { "p$it" }
        assertEquals(mapOf(7L to "p7", 9L to "p9"), trimmedPosters(cache, setOf(7L, 9L, 900L)))
        // Not full yet: nothing is dropped.
        assertEquals(cache, trimmedPosters(cache, setOf(7L), max = 501))
    }

    @Test
    fun `details posters are TMDB first in both TMDB modes and provider first only in provider mode`() {
        for (mode in MetadataMode.values().filter { it.enrich }) {
            assertEquals("tmdb", detailsPoster(mode, "own", "tmdb"))
            assertEquals("own", detailsPoster(mode, "own", null))
            assertEquals("own", detailsPoster(mode, "own", " "))
        }
        assertEquals("own", detailsPoster(MetadataMode.PROVIDER, "own", "tmdb"))
        assertEquals("tmdb", detailsPoster(MetadataMode.PROVIDER, " ", "tmdb"))
        assertNull(detailsPoster(MetadataMode.TMDB_ONLY, null, null))
    }

    @Test
    fun `every sort row has its own icon`() {
        assertEquals(setOf(SortMode.DATE_ADDED, SortMode.RATING, SortMode.ALPHA, SortMode.PLAYLIST), SortChoices.map { it.mode }.toSet())
        assertEquals(SortChoices.size, SortChoices.map { it.icon }.toSet().size)
        // Not the category picker's list mark, nor the entry point's funnel.
        assertTrue(SortChoices.none { it.icon == OwnTVIcon.LIST || it.icon == OwnTVIcon.FILTER })
    }

    @Test
    fun `the grid fills the width with the column count closest to its own card`() {
        // 1185dp TV minus 48dp either side: 1089dp; its cards are 112dp, 16dp apart.
        val tv = gridFit(1089f, 112f, 16f)
        assertEquals(9, tv.columns)
        // Edge to edge: no strip left on the end side.
        assertEquals(1089f, tv.columns * tv.cardWidth + (tv.columns - 1) * 16f, 0.01f)
        assertTrue(kotlin.math.abs(tv.cardWidth - 112f) < 112f * 0.05f)
        assertEquals(tv.cardWidth * 1.5f, tv.cardHeight, 0.01f)
        // The home posters are smaller; the grid keeps its own size.
        assertEquals(112f, CardSizes.gridPosterWidth.value, 0f)
        assertEquals(168f, CardSizes.gridPosterHeight.value, 0f)
        assertEquals(1, gridFit(50f, 112f, 16f).columns)
        assertEquals(2, gridFit(240f, 112f, 16f).columns)
    }

    @Test
    fun `Down from a pill picks the column under its centre`() {
        // 5 columns of 100px cards, 20px apart, 50px from the grid's start edge: centres 100, 220, 340, 460, 580.
        fun col(x: Float, rtl: Boolean = false) = gridColumnUnder(x, 0f, 680f, 50f, 100f, 20f, 5, rtl)
        assertEquals(0, col(10f))
        assertEquals(0, col(150f))
        assertEquals(1, col(170f))
        assertEquals(3, col(470f))
        assertEquals(4, col(2000f))
        // RTL: the first column is on the right (centre 580 from the right edge is x = 100).
        assertEquals(4, col(100f, rtl = true))
        assertEquals(0, col(580f, rtl = true))
        // A grid offset in the window.
        assertEquals(1, gridColumnUnder(320f, 100f, 680f, 50f, 100f, 20f, 5, false))
        assertEquals(0, gridColumnUnder(320f, 100f, 680f, 50f, 100f, 20f, 1, false))
    }

    @Test
    fun `Down from a pill lands in the first row on screen`() {
        assertEquals(3, cardBelowIndex(firstVisibleIndex = 0, column = 3, columns = 5, itemCount = 100))
        // Scrolled: the first visible index can sit mid-row; the row starts at its column 0.
        assertEquals(23, cardBelowIndex(firstVisibleIndex = 22, column = 3, columns = 5, itemCount = 100))
        // A short last row: the last card.
        assertEquals(2, cardBelowIndex(firstVisibleIndex = 0, column = 4, columns = 5, itemCount = 3))
        assertNull(cardBelowIndex(firstVisibleIndex = 0, column = 1, columns = 5, itemCount = 0))
    }
}
