package tv.own.owntv.features.customize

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
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider

/**
 * One destination row in the "Move to…" dialog: a user-created custom category plus how
 * many items it currently holds. Exposed here (not in the view models) so Live TV, Movies and Series
 * all share the same dialog and the same target model.
 */
data class MoveTarget(val id: String, val displayName: String, val count: Int)

/**
 * "Move to category": OK on one of the user's own categories moves the item there at once. New category
 * ([onNewCategory]) swaps this panel for a name prompt at the call site; the switch under the list keeps
 * the item in [originName] as well.
 */
@Composable
fun MoveToCategoryDialog(
    moveTargets: List<MoveTarget>,
    originName: String,
    onNewCategory: () -> Unit,
    onMove: (targetId: String, keepInOrigin: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    var keepInOrigin by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.settings_move_category_title),
        onBack = onDismiss,
        icon = OwnTVIcon.FOLDER,
        line = stringResource(R.string.window_move_category_line),
        initialFocus = first,
        // The list can arrive after the panel; the focus then goes to its first category.
        focusKey = moveTargets.isEmpty(),
    ) {
        moveTargets.forEachIndexed { index, target ->
            MonoSidePanelItem(
                text = target.displayName,
                icon = OwnTVIcon.FOLDER,
                count = target.count,
                onClick = { onMove(target.id, keepInOrigin) },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
        MonoSidePanelItem(
            text = stringResource(R.string.settings_customize_new_category_title),
            icon = OwnTVIcon.ADD,
            onClick = onNewCategory,
            modifier = if (moveTargets.isEmpty()) Modifier.focusRequester(first) else Modifier,
        )
        if (moveTargets.isNotEmpty()) {
            MonoSidePanelDivider()
            MonoSwitchRow(
                text = stringResource(R.string.settings_move_category_keep, originName),
                subtitle = stringResource(R.string.window_move_category_both),
                on = keepInOrigin,
                onToggle = { keepInOrigin = !keepInOrigin },
            )
        }
    }
}
