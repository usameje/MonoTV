package tv.own.owntv.features.shell.mono

import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.shell.LIBRARY_STAND_IN
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.features.shell.host.BackAction
import tv.own.owntv.features.shell.host.resolveBackAction

// The top-tab shell's navigation as plain functions. MainSection stays the only state; a tab is a view of it.

/** The tabs, in bar order. */
internal enum class MonoTab { FOR_YOU, LIVE, MOVIES, SERIES, SPORTS, LIBRARY }

/** The tab [section] belongs to; null for the places behind the bar's icons. */
internal fun monoTabOf(section: MainSection): MonoTab? = when (section) {
    MainSection.HOME -> MonoTab.FOR_YOU
    MainSection.LIVE_TV, MainSection.EPG -> MonoTab.LIVE
    MainSection.MOVIES -> MonoTab.MOVIES
    MainSection.SERIES -> MonoTab.SERIES
    MainSection.SPORTS -> MonoTab.SPORTS
    MainSection.DOWNLOADS, MainSection.FILES -> MonoTab.LIBRARY
    MainSection.SEARCH, MainSection.MORE, MainSection.SETTINGS -> null
}

/** Library's pages, in pill order. Favourites and History have no [MainSection] and are always there. */
internal fun libraryPages(visible: Set<MainSection>): List<LibraryPage> =
    LibraryPage.entries.filter { it.section == null || it.section in visible }

/** The page the Library tab opens: the last one used, or Favourites when that one is hidden now. */
internal fun libraryPageFor(last: LibraryPage, visible: Set<MainSection>): LibraryPage =
    if (last in libraryPages(visible)) last else LibraryPage.FAVOURITES

/** The page Library is showing, if it is showing one. [extra] is Favourites or History, over [section]. */
internal fun currentLibraryPage(section: MainSection, extra: LibraryPage?): LibraryPage? =
    extra ?: LibraryPage.of(section)

/**
 * Whether [MonoShell] hides the top tab bar and removes the top inset so Movie or Series details
 * fills the viewport edge-to-edge regardless of which section opened it.
 */
internal fun isDetailsFullBleed(
    hasOpenedMovie: Boolean,
    hasOpenedSeries: Boolean,
): Boolean = hasOpenedMovie || hasOpenedSeries

/**
 * Prevents full-bleed details from overwriting the previously visited browse tab used by Back navigation.
 */
internal fun shouldUpdateLastSection(
    tab: MonoTab?,
    detailsFullBleed: Boolean,
): Boolean = tab != null && !detailsFullBleed

/** For you and Library are always there; another tab goes when everything in it is hidden. */
internal fun monoTabs(visible: Set<MainSection>): List<MonoTab> = MonoTab.entries.filter { tab ->
    when (tab) {
        MonoTab.FOR_YOU, MonoTab.LIBRARY -> true
        MonoTab.LIVE -> MainSection.LIVE_TV in visible || MainSection.EPG in visible
        MonoTab.MOVIES -> MainSection.MOVIES in visible
        MonoTab.SERIES -> MainSection.SERIES in visible
        MonoTab.SPORTS -> MainSection.SPORTS in visible
    }
}

/** The section that selecting [tab] opens. Library opens a page instead: [libraryPageFor]. */
internal fun sectionForTab(tab: MonoTab, visible: Set<MainSection>): MainSection = when (tab) {
    MonoTab.FOR_YOU -> MainSection.HOME
    MonoTab.LIVE -> if (MainSection.LIVE_TV in visible) MainSection.LIVE_TV else MainSection.EPG
    MonoTab.MOVIES -> MainSection.MOVIES
    MonoTab.SERIES -> MainSection.SERIES
    MonoTab.SPORTS -> MainSection.SPORTS
    MonoTab.LIBRARY -> LIBRARY_STAND_IN
}

/**
 * Whether the bar may take focus now. When the focused item leaves the screen (a page is swapped or still
 * loading), Android gives focus to the topmost item that accepts it, which would be the bar; so the bar
 * accepts only while it has focus, while the user is on it by intent (Back, the chrome hook, app start,
 * a tab chosen there), or while Up is what moves focus.
 */
internal fun barMayTakeFocus(barHasFocus: Boolean, userOnBar: Boolean, movingUp: Boolean): Boolean =
    barHasFocus || userOnBar || movingUp

/** Whether choosing [tab] does anything while [current] is open. OK on Live goes to Live's Home from inside Live too. */
internal fun tabOpens(tab: MonoTab, current: MonoTab?): Boolean = tab != current || tab == MonoTab.LIVE

/** Where a key goes while focus is parked, unseen. */
internal enum class ParkedKey { BAR, PILLS, PAGE, NOTHING }

/** Someone who was on the bar or Library's pills goes back there: the key was meant for those, not for the page. */
internal fun parkedKey(up: Boolean, move: Boolean, userOnBar: Boolean, onPills: Boolean): ParkedKey = when {
    up -> ParkedKey.BAR
    !move -> ParkedKey.NOTHING
    userOnBar -> if (onPills) ParkedKey.PILLS else ParkedKey.BAR
    else -> ParkedKey.PAGE
}

/** What one Back press does in the top-tab shell, when no screen or overlay nearer to focus has claimed it. */
internal sealed interface MonoBack {
    /** The same as under any shell. */
    data class Shared(val action: BackAction) : MonoBack
    /** From a tab on the bar to For you. */
    data object ForYou : MonoBack
    /** From Search or More to the tab they were opened from. */
    data object LastTab : MonoBack
}

/** [barFocused]: focus is on the bar. The order of the shared rules is kept; only the bar's end differs. */
internal fun resolveMonoBack(
    playerMode: PlayerMode,
    audioBackKeepsPlaying: Boolean,
    showAvatarPicker: Boolean,
    showPlaylistPicker: Boolean,
    showExit: Boolean,
    selectedSection: MainSection,
    searchReturn: MainSection?,
    barFocused: Boolean,
): MonoBack {
    val shared = resolveBackAction(
        playerMode, audioBackKeepsPlaying, showAvatarPicker, showPlaylistPicker, showExit,
        selectedSection, searchReturn, chromeFocused = barFocused,
    )
    val tab = monoTabOf(selectedSection)
    return when {
        shared != BackAction.OPEN_EXIT_DIALOG && shared != BackAction.FOCUS_CHROME -> MonoBack.Shared(shared)
        selectedSection == MainSection.SEARCH || selectedSection == MainSection.MORE -> MonoBack.LastTab
        shared == BackAction.OPEN_EXIT_DIALOG && tab != MonoTab.FOR_YOU -> MonoBack.ForYou
        else -> MonoBack.Shared(shared)
    }
}
