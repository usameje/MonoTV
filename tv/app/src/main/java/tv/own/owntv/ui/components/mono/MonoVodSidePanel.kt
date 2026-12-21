package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.arranged

private val PRIMARY_KEYS = listOf("tmdb_details", "favourite", "hide", "delete_subtitles")

/**
 * The panel's two pages: the few actions on the first, in their fixed order, and everything else
 * behind "More options". A disabled primary action is left out altogether.
 */
internal fun splitPanelActions(actions: List<MenuAction>, disabled: Set<String>): Pair<List<MenuAction>, List<MenuAction>> {
    val primary = PRIMARY_KEYS.mapNotNull { key -> actions.firstOrNull { it.key == key && key !in disabled } }
    return primary to actions.filterNot { it.key in PRIMARY_KEYS }
}

/** Hold-OK options of a movie or series: the shared side panel, with the few actions first and "More options" behind. */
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
    var showMore by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    MonoSidePanelHost(
        title = title,
        titleMaxLines = 2,
        onBack = { if (showMore) showMore = false else onDismiss() },
        initialFocus = focus,
        focusKey = showMore,
    ) {
        PanelPage(if (showMore) more else primary, disabled, focus)
        if (!showMore && more.isNotEmpty()) {
            MonoSidePanelItem(
                text = stringResource(R.string.browse_more_options),
                icon = OwnTVIcon.LIST,
                onClick = { showMore = true },
            )
        }
    }
}

/** One page of actions; the first one that works takes the focus. */
@Composable
private fun PanelPage(actions: List<MenuAction>, disabled: Set<String>, focus: FocusRequester) {
    val first = actions.firstOrNull { it.key !in disabled }?.key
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
