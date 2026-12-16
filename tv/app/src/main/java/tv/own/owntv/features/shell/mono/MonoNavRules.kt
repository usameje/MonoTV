package tv.own.owntv.features.shell.mono

import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.shell.PlayerMode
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

/** Library's two screens, the visible ones only. Pills are shown when there are two. */
internal fun libraryChoices(visible: Set<MainSection>): List<MainSection> =
    listOf(MainSection.DOWNLOADS, MainSection.FILES).filter { it in visible }

/** For you is always there; another tab goes when everything in it is hidden. */
internal fun monoTabs(visible: Set<MainSection>): List<MonoTab> = MonoTab.entries.filter { tab ->
    when (tab) {
        MonoTab.FOR_YOU -> true
        MonoTab.LIVE -> MainSection.LIVE_TV in visible || MainSection.EPG in visible
        MonoTab.MOVIES -> MainSection.MOVIES in visible
        MonoTab.SERIES -> MainSection.SERIES in visible
        MonoTab.SPORTS -> MainSection.SPORTS in visible
        MonoTab.LIBRARY -> libraryChoices(visible).isNotEmpty()
    }
}

/** The section that selecting [tab] opens. */
internal fun sectionForTab(tab: MonoTab, lastLibrary: MainSection, visible: Set<MainSection>): MainSection = when (tab) {
    MonoTab.FOR_YOU -> MainSection.HOME
    MonoTab.LIVE -> if (MainSection.LIVE_TV in visible) MainSection.LIVE_TV else MainSection.EPG
    MonoTab.MOVIES -> MainSection.MOVIES
    MonoTab.SERIES -> MainSection.SERIES
    MonoTab.SPORTS -> MainSection.SPORTS
    MonoTab.LIBRARY -> libraryChoices(visible).let { if (lastLibrary in it) lastLibrary else it.firstOrNull() ?: lastLibrary }
}

/**
 * Whether the bar may take focus now. When the focused item leaves the screen (a page is swapped or still
 * loading), Android gives focus to the topmost item that accepts it, which would be the bar; so the bar
 * accepts only while it has focus, while the user is on it by intent (Back, the chrome hook, app start,
 * a tab chosen there), or while Up is what moves focus.
 */
internal fun barMayTakeFocus(barHasFocus: Boolean, userOnBar: Boolean, movingUp: Boolean): Boolean =
    barHasFocus || userOnBar || movingUp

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
