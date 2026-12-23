package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.rememberInAppToast

/** What [toast] says after "Hide": the settings page that brings it back. Long enough to read. */
@Composable
internal fun rememberHiddenNote(toast: InAppToastState): () -> Unit {
    val text = stringResource(R.string.content_hidden_note)
    val path = listOf(
        stringResource(R.string.common_nav_settings),
        stringResource(R.string.settings_group_content_metadata),
        stringResource(R.string.settings_customize),
    )
    return { toast.show(text, durationMs = HIDDEN_NOTE_MS, kind = ToastKind.INFO, path = path) }
}

/** What the toast says when something hidden is set to show again. */
@Composable
internal fun rememberShownAgainNote(): () -> Unit {
    val toast = rememberInAppToast()
    val text = stringResource(R.string.content_shown_again)
    return { toast.show(text, kind = ToastKind.SUCCESS) }
}

private const val HIDDEN_NOTE_MS = 6_000L
