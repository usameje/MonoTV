package tv.own.owntv.ui.shared.settings

import tv.own.owntv.ui.shared.format.formatCount
import tv.own.owntv.ui.shared.format.westernDigits

/** Which pane currently owns D-pad focus in the two-pane TV Settings layout. */
enum class MonoSettingsPaneFocus {
    RAIL,
    CONTENT,
}

/** Deterministic Back-button action inside Settings, ordered from innermost to outermost layer. */
enum class SettingsBackOutcome {
    DISMISS_DIALOG,
    CLOSE_SUB_SCREEN,
    CLEAR_SEARCH_QUERY,
    EXIT_SEARCH_MODE,
    RETURN_FROM_QUICK_JUMP,
    FOCUS_RAIL,
    EXIT_SETTINGS,
}

/**
 * Computes the next Back transition for Settings from current UI flags so TV and unit tests
 * share one unwinding priority order.
 */
fun resolveSettingsBack(
    hasDialog: Boolean,
    hasSubScreen: Boolean,
    hasSearchQuery: Boolean,
    inSearchMode: Boolean,
    searchFromMore: Boolean,
    hasQuickDeepReturn: Boolean,
    inQuickGroup: Boolean,
    paneFocus: MonoSettingsPaneFocus,
): SettingsBackOutcome = when {
    hasDialog -> SettingsBackOutcome.DISMISS_DIALOG
    hasSubScreen -> SettingsBackOutcome.CLOSE_SUB_SCREEN
    hasSearchQuery -> SettingsBackOutcome.CLEAR_SEARCH_QUERY
    inSearchMode -> if (searchFromMore) SettingsBackOutcome.EXIT_SETTINGS else SettingsBackOutcome.EXIT_SEARCH_MODE
    hasQuickDeepReturn && !inQuickGroup -> SettingsBackOutcome.RETURN_FROM_QUICK_JUMP
    paneFocus == MonoSettingsPaneFocus.CONTENT -> SettingsBackOutcome.FOCUS_RAIL
    else -> SettingsBackOutcome.EXIT_SETTINGS
}

/** Formats a setting or section count with Western digits in every locale. */
fun formatSettingsCount(count: Int): String = formatCount(count).westernDigits()

/** Normalizes a build version badge string (`v1.2.3`) to Western digits. */
fun formatVersionBadge(version: String): String {
    val trimmed = version.trim().westernDigits()
    return if (trimmed.isEmpty() || trimmed.startsWith("v", ignoreCase = true)) trimmed else "v$trimmed"
}

/** Formats an integer percentage with Western digits (e.g. `100%`). */
fun formatPercentLabel(percent: Int): String = "${formatCount(percent).westernDigits()}%"

/** Joins non-blank [parts] with [separator], normalizing digits to Western numerals. */
fun formatRatioOrDotList(parts: List<String>, separator: String): String =
    parts.map { it.trim().westernDigits() }
        .filter { it.isNotEmpty() }
        .joinToString(separator)
