package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource

class MonoBrowseLogicTest {
    private fun MonoBrowseNav.grid() = level.value as MonoBrowseLevel.Grid

    @Test
    fun `See all borrows the row's sort and leaves the saved one alone`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.All, HUB_ROW_TOP_RATED, "__see_all__")
        assertEquals(SortMode.RATING, effectiveSort(SortMode.ALPHA, nav.grid().temporarySort))
        nav.close()
        nav.open(LiveKey.All, HUB_ROW_RECENT, "__see_all__")
        assertEquals(SortMode.DATE_ADDED, effectiveSort(SortMode.ALPHA, nav.grid().temporarySort))
        nav.close()
        nav.open(LiveKey.All, HUB_ROW_CATEGORIES, "All")
        assertEquals(SortMode.ALPHA, effectiveSort(SortMode.ALPHA, nav.grid().temporarySort))
    }

    @Test
    fun `picking a sort or another category ends the borrowed sort`() {
        val nav = MonoBrowseNav()
        nav.open(LiveKey.All, HUB_ROW_TOP_RATED, "__see_all__")
        nav.dropTemporarySort()
        assertNull(nav.grid().temporarySort)

        nav.open(LiveKey.All, HUB_ROW_RECENT, "__see_all__")
        nav.moveTo(LiveKey.Folder(7))
        assertEquals(LiveKey.Folder(7), nav.grid().key)
        assertNull(nav.grid().temporarySort)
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
}
