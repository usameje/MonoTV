package tv.own.owntv.features.shell.mono

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.shell.PlayerMode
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
    fun `all tabs show when nothing is hidden, and For you stays when everything is`() {
        assertEquals(MonoTab.entries.toList(), monoTabs(all))
        assertEquals(listOf(MonoTab.FOR_YOU), monoTabs(emptySet()))
    }

    @Test
    fun `a tab goes only when all of its content is hidden`() {
        assertEquals(true, MonoTab.LIVE in monoTabs(all - MainSection.LIVE_TV))
        assertEquals(false, MonoTab.LIVE in monoTabs(all - MainSection.LIVE_TV - MainSection.EPG))
        assertEquals(true, MonoTab.LIBRARY in monoTabs(all - MainSection.DOWNLOADS))
        assertEquals(false, MonoTab.LIBRARY in monoTabs(all - MainSection.DOWNLOADS - MainSection.FILES))
        assertEquals(true, MonoTab.FOR_YOU in monoTabs(all - MainSection.HOME))
    }

    @Test
    fun `selecting a tab opens its section`() {
        assertEquals(MainSection.LIVE_TV, sectionForTab(MonoTab.LIVE, MainSection.DOWNLOADS, all))
        assertEquals(MainSection.EPG, sectionForTab(MonoTab.LIVE, MainSection.DOWNLOADS, all - MainSection.LIVE_TV))
        assertEquals(MainSection.FILES, sectionForTab(MonoTab.LIBRARY, MainSection.FILES, all))
        assertEquals(MainSection.DOWNLOADS, sectionForTab(MonoTab.LIBRARY, MainSection.FILES, all - MainSection.FILES))
        assertEquals(MainSection.HOME, sectionForTab(MonoTab.FOR_YOU, MainSection.FILES, emptySet()))
    }

    @Test
    fun `Library offers the visible screens`() {
        assertEquals(listOf(MainSection.DOWNLOADS, MainSection.FILES), libraryChoices(all))
        assertEquals(listOf(MainSection.FILES), libraryChoices(all - MainSection.DOWNLOADS))
        assertEquals(emptyList<MainSection>(), libraryChoices(emptySet()))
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
}
