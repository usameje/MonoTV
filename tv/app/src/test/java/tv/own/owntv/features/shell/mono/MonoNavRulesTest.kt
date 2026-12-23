package tv.own.owntv.features.shell.mono

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.NavPlace
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.features.shell.libraryAfterHide
import tv.own.owntv.features.shell.restoreIndex
import tv.own.owntv.features.shell.host.BackAction

class MonoNavRulesTest {

    private val all = MainSection.allBrowse

    private fun back(
        section: MainSection,
        barFocused: Boolean = false,
        searchReturn: MainSection? = null,
        playerMode: PlayerMode = PlayerMode.NONE,
        showExit: Boolean = false,
    ) = resolveMonoBack(playerMode, true, false, false, showExit, section, searchReturn, barFocused)

    @Test
    fun `every section maps to its tab or to an icon`() {
        assertEquals(
            mapOf(
                MainSection.SEARCH to null,
                MainSection.HOME to MonoTab.FOR_YOU,
                MainSection.LIVE_TV to MonoTab.LIVE,
                MainSection.SPORTS to MonoTab.SPORTS,
                MainSection.MOVIES to MonoTab.MOVIES,
                MainSection.SERIES to MonoTab.SERIES,
                MainSection.DOWNLOADS to MonoTab.LIBRARY,
                MainSection.FILES to MonoTab.LIBRARY,
                MainSection.EPG to MonoTab.LIVE,
                MainSection.SETTINGS to null,
                MainSection.MORE to null,
            ),
            MainSection.entries.associateWith(::monoTabOf),
        )
    }

    @Test
    fun `all tabs show when nothing is hidden, For you and Library stay when everything is`() {
        assertEquals(MonoTab.entries.toList(), monoTabs(all))
        assertEquals(listOf(MonoTab.FOR_YOU, MonoTab.LIBRARY), monoTabs(emptySet()))
    }

    @Test
    fun `a tab goes only when all of its content is hidden, and Library never does`() {
        assertEquals(true, MonoTab.LIVE in monoTabs(all - MainSection.LIVE_TV))
        assertEquals(false, MonoTab.LIVE in monoTabs(all - MainSection.LIVE_TV - MainSection.EPG))
        assertEquals(true, MonoTab.LIBRARY in monoTabs(all - MainSection.DOWNLOADS - MainSection.FILES))
        assertEquals(true, MonoTab.FOR_YOU in monoTabs(all - MainSection.HOME))
    }

    @Test
    fun `selecting a tab opens its section`() {
        assertEquals(MainSection.LIVE_TV, sectionForTab(MonoTab.LIVE, all))
        assertEquals(MainSection.EPG, sectionForTab(MonoTab.LIVE, all - MainSection.LIVE_TV))
        assertEquals(MainSection.HOME, sectionForTab(MonoTab.FOR_YOU, emptySet()))
    }

    @Test
    fun `Library's pills are Favourites and History, then what is visible`() {
        assertEquals(
            listOf(LibraryPage.FAVOURITES, LibraryPage.HISTORY, LibraryPage.DOWNLOADS, LibraryPage.FILES),
            libraryPages(all),
        )
        assertEquals(listOf(LibraryPage.FAVOURITES, LibraryPage.HISTORY, LibraryPage.FILES), libraryPages(all - MainSection.DOWNLOADS))
        assertEquals(listOf(LibraryPage.FAVOURITES, LibraryPage.HISTORY), libraryPages(emptySet()))
    }

    @Test
    fun `the Library tab opens the last page, or Favourites when that one is hidden`() {
        assertEquals(LibraryPage.HISTORY, libraryPageFor(LibraryPage.HISTORY, emptySet()))
        assertEquals(LibraryPage.FILES, libraryPageFor(LibraryPage.FILES, all))
        assertEquals(LibraryPage.FAVOURITES, libraryPageFor(LibraryPage.FILES, all - MainSection.FILES))
    }

    @Test
    fun `the open page is Favourites or History over its section, else the section's`() {
        assertEquals(LibraryPage.HISTORY, currentLibraryPage(MainSection.DOWNLOADS, LibraryPage.HISTORY))
        assertEquals(LibraryPage.DOWNLOADS, currentLibraryPage(MainSection.DOWNLOADS, null))
        assertEquals(LibraryPage.FILES, currentLibraryPage(MainSection.FILES, null))
        assertEquals(null, currentLibraryPage(MainSection.MOVIES, null))
    }

    @Test
    fun `hiding the open page moves to Favourites, inside Library`() {
        val favourites = NavPlace(MainSection.DOWNLOADS, LibraryPage.FAVOURITES)
        assertEquals(favourites, libraryAfterHide(NavPlace(MainSection.FILES, null), all - MainSection.FILES))
        assertEquals(favourites, libraryAfterHide(NavPlace(MainSection.DOWNLOADS, null), emptySet()))
        // Favourites stays, though the section behind it is hidden.
        assertEquals(favourites, libraryAfterHide(favourites, emptySet()))
        // Nothing to say: the page is visible, or Library is not open.
        assertEquals(null, libraryAfterHide(NavPlace(MainSection.FILES, null), all))
        assertEquals(null, libraryAfterHide(NavPlace(MainSection.MOVIES, null), emptySet()))
    }

    @Test
    fun `focus goes back to the same item, else the first`() {
        assertEquals(2, restoreIndex(listOf(5L, 6L, 7L), 7L))
        assertEquals(0, restoreIndex(listOf(5L, 6L), 7L))
        assertEquals(null, restoreIndex(emptyList<Long>(), 7L))
    }

    @Test
    fun `Back from a Library page goes to its tab, and from the tab to For you`() {
        // Favourites and History are over DOWNLOADS.
        assertEquals(MonoBack.Shared(BackAction.FOCUS_CHROME), back(MainSection.DOWNLOADS))
        assertEquals(MonoBack.ForYou, back(MainSection.DOWNLOADS, barFocused = true))
    }

    @Test
    fun `Back inside a screen goes to the bar, on the bar to For you, and there it asks to exit`() {
        assertEquals(MonoBack.Shared(BackAction.FOCUS_CHROME), back(MainSection.MOVIES))
        assertEquals(MonoBack.ForYou, back(MainSection.MOVIES, barFocused = true))
        assertEquals(MonoBack.Shared(BackAction.FOCUS_CHROME), back(MainSection.HOME))
        assertEquals(MonoBack.Shared(BackAction.OPEN_EXIT_DIALOG), back(MainSection.HOME, barFocused = true))
    }

    @Test
    fun `Back from Search and More goes to the last tab, from Settings to More`() {
        assertEquals(MonoBack.LastTab, back(MainSection.SEARCH))
        assertEquals(MonoBack.LastTab, back(MainSection.MORE, barFocused = true))
        assertEquals(MonoBack.Shared(BackAction.SETTINGS_TO_MORE), back(MainSection.SETTINGS))
    }

    @Test
    fun `the bar takes focus only when it is meant`() {
        // A page swapping or loading under the user.
        assertEquals(false, barMayTakeFocus(barHasFocus = false, userOnBar = false, movingUp = false))
        // Already on it, sent there, and Up from the page.
        assertEquals(true, barMayTakeFocus(barHasFocus = true, userOnBar = false, movingUp = false))
        assertEquals(true, barMayTakeFocus(barHasFocus = false, userOnBar = true, movingUp = false))
        assertEquals(true, barMayTakeFocus(barHasFocus = false, userOnBar = false, movingUp = true))
    }

    @Test
    fun `the player, the dialogs and the return to search come first`() {
        assertEquals(MonoBack.Shared(BackAction.EXIT_PLAYER), back(MainSection.SEARCH, playerMode = PlayerMode.FULLSCREEN))
        assertEquals(MonoBack.Shared(BackAction.CLOSE_EXIT_DIALOG), back(MainSection.MORE, showExit = true))
        assertEquals(MonoBack.Shared(BackAction.RETURN_TO_SEARCH), back(MainSection.MOVIES, searchReturn = MainSection.MOVIES))
        assertEquals(MonoBack.ForYou, back(MainSection.MOVIES, searchReturn = MainSection.MOVIES, barFocused = true))
    }

    @Test
    fun `details full-bleed hides top bar whenever a movie or series detail is open`() {
        assertEquals(true, isDetailsFullBleed(hasOpenedMovie = true, hasOpenedSeries = false))
        assertEquals(true, isDetailsFullBleed(hasOpenedMovie = false, hasOpenedSeries = true))
        assertEquals(true, isDetailsFullBleed(hasOpenedMovie = true, hasOpenedSeries = true))
        assertEquals(false, isDetailsFullBleed(hasOpenedMovie = false, hasOpenedSeries = false))
    }

    @Test
    fun `last section only updates for browse tabs outside full-bleed details`() {
        assertEquals(true, shouldUpdateLastSection(MonoTab.MOVIES, detailsFullBleed = false))
        assertEquals(false, shouldUpdateLastSection(null, detailsFullBleed = false))
        assertEquals(false, shouldUpdateLastSection(MonoTab.MOVIES, detailsFullBleed = true))
        assertEquals(false, shouldUpdateLastSection(MonoTab.SERIES, detailsFullBleed = true))
    }

    @Test
    fun `a key while focus is parked goes back to where the user was, never past the bar into the page`() {
        assertEquals(ParkedKey.BAR, parkedKey(up = false, move = true, userOnBar = true, onPills = false))
        assertEquals(ParkedKey.PILLS, parkedKey(up = false, move = true, userOnBar = true, onPills = true))
        assertEquals(ParkedKey.PAGE, parkedKey(up = false, move = true, userOnBar = false, onPills = false))
        assertEquals(ParkedKey.BAR, parkedKey(up = true, move = false, userOnBar = false, onPills = false))
        assertEquals("OK", ParkedKey.NOTHING, parkedKey(up = false, move = false, userOnBar = true, onPills = false))
    }

    @Test
    fun `OK on the open tab does nothing, but on Live it goes to Live's Home`() {
        assertEquals(true, tabOpens(MonoTab.LIVE, MonoTab.LIVE))
        assertEquals(false, tabOpens(MonoTab.MOVIES, MonoTab.MOVIES))
        assertEquals(true, tabOpens(MonoTab.MOVIES, MonoTab.LIVE))
    }
}
