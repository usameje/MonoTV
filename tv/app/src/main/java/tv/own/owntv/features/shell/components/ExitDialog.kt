package tv.own.owntv.features.shell.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog

/**
 * The exit question shown when the user presses Back from the main menu, as a centred window.
 * Cancel takes initial focus so an accidental second Back doesn't quit the app.
 */
@Composable
fun ExitDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    MonoConfirmDialog(
        icon = OwnTVIcon.POWER,
        title = stringResource(R.string.content_exit_owntv),
        body = stringResource(R.string.window_exit_line),
        confirmLabel = stringResource(R.string.common_exit),
        onConfirm = onConfirm,
        onCancel = onDismiss,
        focusCancel = true,
    )
}
