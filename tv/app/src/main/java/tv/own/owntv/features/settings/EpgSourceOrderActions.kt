package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Move up / Move down for a guide's panel. The EPG Sources order is the guide priority: where two
 * feeds list the same channel, the higher one is shown. Both moves are always offered, as on
 * Customize; at either end the store changes nothing, so the focused action never disappears.
 */
@Composable
internal fun epgSourceOrderActions(index: Int, count: Int, onMove: (up: Boolean) -> Unit): List<StageAction> {
    if (count < 2) return emptyList()
    // The place counts up and down with each press: the list itself is covered meanwhile.
    val about = epgSourcePriorityLine(index, count)
    return listOf(
        StageAction(OwnTVIcon.CHEVRON_UP, stringResource(R.string.settings_row_menu_move_up), { onMove(true) }, repeats = true, about = about),
        StageAction(OwnTVIcon.CHEVRON_DOWN, stringResource(R.string.settings_row_menu_move_down), { onMove(false) }, repeats = true, about = about),
    )
}

/** Where the guide at [index] stands, or null when there is only one guide and nothing to rank. */
@Composable
internal fun epgSourcePriorityLine(index: Int, count: Int): String? =
    if (count < 2) null else stringResource(R.string.settings_epg_sources_priority, index + 1, count)

/** Short 1-based priority rank for the guide at [index], or null when there is only one guide. */
internal fun epgSourcePriority(index: Int, count: Int): String? =
    if (count < 2) null else (index + 1).toString()
