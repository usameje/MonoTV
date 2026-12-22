package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelSection

private val PRIMARY_KEYS = listOf("tmdb_details", "favourite", "remove_continue", "hide", "delete_subtitles")

/**
 * The panel's two groups: the few actions up top, in their fixed order, and everything else under the
 * "More options" label. A disabled primary action is left out altogether.
 */
internal fun splitPanelActions(actions: List<MenuAction>, disabled: Set<String>): Pair<List<MenuAction>, List<MenuAction>> {
    val primary = PRIMARY_KEYS.mapNotNull { key -> actions.firstOrNull { it.key == key && key !in disabled } }
    return primary to actions.filterNot { it.key in PRIMARY_KEYS }
}

/** Hold-OK options of a movie or series: the shared side panel, one scrolling list, the few actions first and "More options" below. */
@Composable
fun MonoVodSidePanel(
    title: String,
    menu: ContentMenu,
    actions: List<MenuAction>,
    disabled: Set<String>,
    onDismiss: () -> Unit,
) {
    val (primary, rest) = splitPanelActions(actions, disabled)
    val more = arranged(menu, rest).actions
    val focus = remember { FocusRequester() }
    val first = (primary + more).firstOrNull { it.key !in disabled }?.key
    MonoSidePanelHost(
        title = title,
        titleMaxLines = 2,
        onBack = onDismiss,
        initialFocus = focus,
    ) {
        PanelActions(primary, disabled, first, focus)
        if (more.isNotEmpty()) {
            MonoSidePanelDivider()
            MonoSidePanelSection(
                text = stringResource(R.string.browse_more_options),
                icon = { tint -> OwnTVIcon(OwnTVIcon.LIST, tint, Modifier.size(18.dp)) },
            )
            PanelActions(more, disabled, first, focus)
        }
    }
}

/** A run of actions; the first one that works in the whole list takes the focus. */
@Composable
private fun PanelActions(actions: List<MenuAction>, disabled: Set<String>, first: String?, focus: FocusRequester) {
    actions.forEach { action ->
        MonoSidePanelItem(
            text = action.label,
            icon = action.icon,
            enabled = action.key !in disabled,
            onClick = action.onClick,
            modifier = if (action.key == first) Modifier.focusRequester(focus) else Modifier,
        )
    }
}
