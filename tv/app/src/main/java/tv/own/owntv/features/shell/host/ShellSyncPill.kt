package tv.own.owntv.features.shell.host

import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier

/**
 * Unobtrusive background-sync pill (bottom middle): visible while any catalog sync runs —
 * backgrounded first import, remainder worker, auto refresh — but never over fullscreen video.
 */
@Composable
internal fun BoxScope.ShellSyncPill(state: ShellOverlayState) {
    if (shouldShowSyncPill(state.playerMode)) {
        tv.own.owntv.features.shell.components.SyncStatusPill(modifier = Modifier.align(Alignment.BottomCenter))
    }
}
