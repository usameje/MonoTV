package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.RatingFilterOption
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
    fun `the picker drops Favorites and History but keeps custom categories`() {
        val rail = rail(LiveKey.All, LiveKey.Favorites, LiveKey.History, LiveKey.Custom("c"), LiveKey.Folder(1))
        assertEquals(listOf(LiveKey.All, LiveKey.Custom("c"), LiveKey.Folder(1)), monoPickerItems(rail).map { it.key })
    }

    @Test
    fun `My List sits right after Continue watching and only when it has titles`() {
        fun ui(cont: List<Int>, fav: List<Int>) = MonoHubUi<Int>(
            allLabelRes = 0, allCount = 0, heroSlides = emptyList(), heroTrailerKeys = emptyList(), trailerAllowed = false,
            continueItems = cont, favoriteItems = fav, topRatedItems = listOf(1), recentItems = listOf(1),
            railItems = emptyList(), categoryCounts = emptyMap(), categoryPreviews = emptyMap(),
            continueProgress = emptyMap(), restoreRowKey = null, restoreCardKey = null,
        )
        assertEquals(
            listOf(HUB_ROW_CONTINUE, HUB_ROW_MY_LIST, HUB_ROW_CATEGORIES, HUB_ROW_TOP_RATED, HUB_ROW_RECENT),
            hubRowKeys(ui(listOf(1), listOf(1)), emptyList()),
        )
        assertEquals(
            listOf(HUB_ROW_CATEGORIES, HUB_ROW_TOP_RATED, HUB_ROW_RECENT),
            hubRowKeys(ui(emptyList(), emptyList()), emptyList()),
        )
        assertEquals(HUB_ROW_MY_LIST, hubRowKeys(ui(emptyList(), listOf(1)), emptyList()).first())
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
    fun `details return focus to where the title was opened`() {
        assertEquals(MonoVodRestore.Hero, detailsRestore("hero", inGrid = false, id = 1, cardKey = 1L))
        assertEquals(MonoVodRestore.Grid(2), detailsRestore("__grid__", inGrid = true, id = 2, cardKey = 2L))
        assertEquals(MonoVodRestore.Hub("row", 3L), detailsRestore("row", inGrid = false, id = 3, cardKey = 3L))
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
    fun `a stored rating filter maps back to its option`() {
        RatingFilterOption.entries.forEach {
            assertEquals(it, RatingFilterOption.fromMinimum(it.minimumRatingX10))
        }
        assertEquals(RatingFilterOption.ALL, RatingFilterOption.fromMinimum(null))
        assertEquals(RatingFilterOption.ALL, RatingFilterOption.fromMinimum(42))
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
    fun `every sort row has its own icon and a hint line`() {
        assertEquals(setOf(SortMode.DATE_ADDED, SortMode.RATING, SortMode.ALPHA, SortMode.PLAYLIST), SortChoices.map { it.mode }.toSet())
        assertEquals(SortChoices.size, SortChoices.map { it.icon }.toSet().size)
        assertEquals(SortChoices.size, SortChoices.map { it.hint }.toSet().size)
        // Not the category picker's list mark, nor the entry point's funnel.
        assertTrue(SortChoices.none { it.icon == OwnTVIcon.LIST || it.icon == OwnTVIcon.FILTER })
    }

    @Test
    fun `the focus info header holds every overview line in full, plus a margin`() {
        // title 36, meta 20, body 24, gaps 12 + 8 + 12
        assertEquals(36f + 20f + 4f + 20f + 2 * 24f + 32f + 6f, focusInfoHeightDp(36f, 20f, 24f, 2, 32f))
        assertEquals(36f + 20f + 4f + 20f + 24f + 32f + 6f, focusInfoHeightDp(36f, 20f, 24f, 1, 32f))
        // No overview: the gap before it goes too.
        assertEquals(36f + 20f + 4f + 20f + 20f + 6f, focusInfoHeightDp(36f, 20f, 24f, 0, 32f))
        // A taller overview line (Arabic) makes the box taller, never the text shorter.
        assertTrue(focusInfoHeightDp(36f, 20f, 30f, 2, 32f) > focusInfoHeightDp(36f, 20f, 24f, 2, 32f))
    }

    @Test
    fun `the focus info overview shrinks and goes away before it can overflow the header`() {
        assertEquals(2, focusInfoOverviewLines(1f))
        assertEquals(2, focusInfoOverviewLines(1.15f))
        assertEquals(1, focusInfoOverviewLines(1.3f))
        assertEquals(1, focusInfoOverviewLines(1.5f))
        assertEquals(0, focusInfoOverviewLines(2f))
    }
}
