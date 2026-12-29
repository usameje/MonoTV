package tv.own.owntv.features.shell.components

import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.mpx
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.input.key.type
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.labelRes

/** Stable, non-display choices for the history picker. */
private enum class HistoryScope(val type: tv.own.owntv.core.model.MediaType?, val labelRes: Int) {
    LIVE(tv.own.owntv.core.model.MediaType.LIVE, R.string.settings_history_live),
    MOVIES(tv.own.owntv.core.model.MediaType.MOVIE, R.string.settings_history_movies),
    SERIES(tv.own.owntv.core.model.MediaType.SERIES, R.string.settings_history_series),
    ALL(null, R.string.settings_history_all),
}

/**
 * Pick what watch history to clear: everything, or just Live TV / Movies / Series. Over a dimmed scrim;
 * Cancel is focused first so a stray OK doesn't wipe anything. [onClear] gets null for "all".
 */
@Composable
internal fun ClearHistoryDialog(
    onClear: (tv.own.owntv.core.model.MediaType?) -> Unit,
    onDismiss: () -> Unit,
) {
    var pending by remember { mutableStateOf<HistoryScope?>(null) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(pending) { kotlinx.coroutines.delay(60); runCatching { firstFocus.requestFocus() } }
    val p = pending
    // One popup, two steps: what to clear, then "can't be undone" (focus on No). Back steps back first.
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = { if (pending != null) pending = null else onDismiss() },
        icon = OwnTVIcon.TRASH,
        title = if (p == null) stringResource(R.string.settings_clear_history) else stringResource(R.string.settings_clear_history_confirm, stringResource(p.labelRes)),
        body = if (p == null) stringResource(R.string.settings_choose_history) else stringResource(R.string.settings_cannot_undo),
        width = 760.mpx,
        buttons = {
            if (p == null) {
                tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_cancel), onClick = onDismiss, height = 56.mpx, textSize = 19)
            } else {
                tv.own.owntv.ui.stage.StageButton(stringResource(R.string.settings_no), onClick = { pending = null }, height = 56.mpx, textSize = 19, modifier = Modifier.focusRequester(firstFocus))
                tv.own.owntv.ui.stage.StageButton(stringResource(R.string.settings_yes_clear), onClick = { onClear(p.type) }, height = 56.mpx, textSize = 19, tinted = true)
            }
        },
    ) {
        if (p == null) {
            listOf(HistoryScope.LIVE to OwnTVIcon.LIVE_TV, HistoryScope.MOVIES to OwnTVIcon.MOVIES, HistoryScope.SERIES to OwnTVIcon.SERIES, HistoryScope.ALL to OwnTVIcon.TRASH).forEachIndexed { i, (scope, icon) ->
                val all = scope == HistoryScope.ALL
                tv.own.owntv.ui.stage.StagePopupOption(
                    title = stringResource(if (all) R.string.settings_all_history else scope.labelRes),
                    onClick = { pending = scope }, danger = all,
                    modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
                    leading = { tv.own.owntv.ui.stage.StagePopupIcon(icon, if (all) MonoThemeTokens.colors.error else MonoThemeTokens.colors.onBackground) },
                )
            }
        }
    }
}
