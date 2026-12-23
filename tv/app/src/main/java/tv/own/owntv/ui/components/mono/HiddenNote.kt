package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind

/** What [toast] says after "Hide": the settings page that brings it back. Long enough to read. */
@Composable
internal fun rememberHiddenNote(toast: InAppToastState): () -> Unit {
    val text = stringResource(R.string.content_hidden_note, stringResource(R.string.common_nav_settings), stringResource(R.string.settings_customize))
    return { toast.show(text, durationMs = HIDDEN_NOTE_MS, kind = ToastKind.INFO) }
}

private const val HIDDEN_NOTE_MS = 6_000L
