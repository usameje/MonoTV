package tv.own.owntv.features.shell.components

import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon

/**
 * Warn before enabling Auto frame rate below Android 12, where smooth refresh-rate alternatives cannot
 * be queried and a mode switch can trigger a visible HDMI re-handshake.
 */
@Composable
internal fun AutoFrameRateWarningDialog(onEnable: () -> Unit, onDismiss: () -> Unit) {
    MonoConfirmDialog(
        icon = OwnTVIcon.WARNING,
        title = stringResource(R.string.settings_auto_frame_rate_warning_title),
        body = stringResource(R.string.settings_auto_frame_rate_warning_description, android.os.Build.VERSION.RELEASE),
        cancelLabel = stringResource(R.string.settings_auto_frame_rate_keep_off),
        confirmLabel = stringResource(R.string.settings_auto_frame_rate_turn_on_anyway),
        onConfirm = onEnable,
        onCancel = onDismiss,
        focusCancel = true,
    )
}
