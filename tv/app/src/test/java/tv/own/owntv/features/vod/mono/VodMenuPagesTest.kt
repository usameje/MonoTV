package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.features.details.shared.DetailsMenuRow
import tv.own.owntv.features.details.shared.EpisodeMenuRow
import tv.own.owntv.features.details.shared.detailsMenuPages
import tv.own.owntv.features.details.shared.episodeMenuPages
import tv.own.owntv.features.shell.components.CategoryMenuRow
import tv.own.owntv.features.shell.components.categoryMenuRows
import tv.own.owntv.features.vod.mono.VodMenuRow.*
import tv.own.owntv.ui.components.mono.PANEL_PAGE_ROWS
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.components.mono.all

/** The hold-OK panels of films, series, episodes and categories, and the pages' ⋯. */
class VodMenuPagesTest {
    private val film = VodMenuFacts(film = true, trailer = true, canMove = true)
    private val move = PanelRow(MOVE, listOf(CHANGE_PLACE, MOVE_TO_CATEGORY))
    private val fix = PanelRow(FIX_INFO, listOf(REFETCH, SET_NAME))
    private fun rows(vararg rows: VodMenuRow) = rows.map { PanelRow(it) }

    @Test
    fun aFilm() {
        val pages = vodMenuPages(film)
        assertEquals(rows(DETAILS, FAVORITE, WATCHED, TRAILER), pages.first)
        assertEquals(listOf(rows(DOWNLOAD), listOf(move, fix), rows(HIDE)), pages.more)
    }

    @Test
    fun aSeries_isWatchedByItsEpisodes() {
        val pages = vodMenuPages(film.copy(film = false))
        assertEquals(rows(DETAILS, FAVORITE, TRAILER), pages.first)
        assertEquals(listOf(rows(DOWNLOAD), listOf(move, fix), rows(HIDE)), pages.more)
    }

    @Test
    fun onAContinueWatchingCard_removeTakesThePlaceOfTheTrailer() {
        for (isFilm in listOf(true, false)) {
            val pages = vodMenuPages(film.copy(film = isFilm, continueCard = true))
            assertEquals(PanelRow(REMOVE_HISTORY), pages.first.last())
            assertEquals("nothing gets lost", rows(TRAILER, DOWNLOAD), pages.more.first())
        }
        assertFalse("only there", REMOVE_HISTORY in vodMenuPages(film).all())
    }

    @Test
    fun aSecondPageOfOneRow_isNone() {
        val bare = VodMenuFacts(film = true, trailer = true, downloads = false, enrich = false)
        val pages = vodMenuPages(bare)
        assertEquals(rows(DETAILS, FAVORITE, WATCHED, TRAILER, HIDE), pages.first)
        assertFalse(pages.hasMore)
        assertFalse("a profile that may not download", DOWNLOAD in pages.all())
    }

    @Test
    fun noPageHasMoreThanFiveRows_hideIsLast() {
        for (bits in 0 until 64) {
            fun bit(at: Int) = bits shr at and 1 == 1
            val pages = vodMenuPages(VodMenuFacts(bit(0), bit(1), bit(2), bit(3), bit(4), bit(5)))
            assertTrue(pages.first.size + (if (pages.hasMore) 1 else 0) <= PANEL_PAGE_ROWS)
            assertTrue(pages.more.flatten().size <= PANEL_PAGE_ROWS)
            assertEquals(HIDE, pages.all().last())
            assertEquals(pages.all().toSet().size, pages.all().size)
        }
    }

    @Test
    fun theRowsThatChangeAListAskFirst() {
        val keys = VodMenuRow.entries.mapNotNull { it.changeKey }.toSet()
        assertEquals(setOf("hide", "move", "move_to_category", "remove_history"), keys)
        assertTrue(GUARDED_MENU_ACTIONS.containsAll(keys))
    }

    @Test
    fun thePagesOwnOptions() {
        val fixInfo = PanelRow(DetailsMenuRow.FIX_INFO, listOf(DetailsMenuRow.REFETCH, DetailsMenuRow.SET_NAME))
        assertEquals(
            listOf(PanelRow(DetailsMenuRow.START_OVER), PanelRow(DetailsMenuRow.WATCHED), fixInfo),
            detailsMenuPages(film = true, resumable = true, downloadAll = false, enrich = true).first,
        )
        assertEquals(
            listOf(PanelRow(DetailsMenuRow.START_OVER), PanelRow(DetailsMenuRow.DOWNLOAD_ALL), fixInfo),
            detailsMenuPages(film = false, resumable = true, downloadAll = true, enrich = true).first,
        )
        val nothing = detailsMenuPages(film = false, resumable = false, downloadAll = false, enrich = false)
        assertTrue("no \u22ef then", nothing.first.isEmpty() && !nothing.hasMore)
    }

    @Test
    fun anEpisodeHasOnePage() {
        val pages = episodeMenuPages(unwatchedUpTo = 3, downloads = true)
        assertEquals(EpisodeMenuRow.entries.toList(), pages.first)
        assertTrue(pages.first.size <= PANEL_PAGE_ROWS && !pages.hasMore)
        assertFalse(EpisodeMenuRow.WATCHED_UP_TO in episodeMenuPages(unwatchedUpTo = 0, downloads = true).first)
        assertFalse(EpisodeMenuRow.DOWNLOAD in episodeMenuPages(unwatchedUpTo = 1, downloads = false).first)
    }

    @Test
    fun aCategoryHasOnePage() {
        val live = categoryMenuRows(canFavourite = false, sorts = true, canMove = true, canHide = true, canLock = true, restores = true)
        assertEquals(CategoryMenuRow.entries.filter { it != CategoryMenuRow.FAVOURITE }, live.first)
        assertFalse(live.hasMore)
        assertTrue(live.first.size <= PANEL_PAGE_ROWS)
        val builtIn = categoryMenuRows(canFavourite = false, sorts = true, canMove = false, canHide = false, canLock = false, restores = false)
        assertEquals("a built-in list", listOf(CategoryMenuRow.SORT), builtIn.first)
        assertFalse(builtIn.hasMore)
        val noSort = categoryMenuRows(canFavourite = false, sorts = false, canMove = true, canHide = true, canLock = true, restores = true)
        assertFalse(CategoryMenuRow.SORT in noSort.first + noSort.more.flatten())
    }

    @Test
    fun aCategoryWithEveryRowRespectsThePageLimit() {
        val pages = categoryMenuRows(canFavourite = true, sorts = true, canMove = true, canHide = true, canLock = true, restores = true)
        assertTrue(pages.first.size + (if (pages.hasMore) 1 else 0) <= PANEL_PAGE_ROWS)
        assertTrue(pages.more.all { it.size <= PANEL_PAGE_ROWS })
        assertTrue(pages.more.flatten().size <= PANEL_PAGE_ROWS)
        assertEquals("nothing is lost", CategoryMenuRow.entries.toList(), pages.first + pages.more.flatten())
        val before = categoryMenuRows(canFavourite = true, sorts = true, canMove = true, canHide = true, canLock = true, restores = false)
        assertEquals("the same first page before Restore joins", pages.first, before.first)
        assertEquals(listOf(listOf(CategoryMenuRow.HIDE, CategoryMenuRow.LOCK)), before.more)
        val film = categoryMenuRows(canFavourite = true, sorts = false, canMove = true, canHide = true, canLock = true, restores = true)
        assertEquals("films and series keep one page", CategoryMenuRow.entries - CategoryMenuRow.SORT, film.first)
        assertFalse(film.hasMore)
    }
}
