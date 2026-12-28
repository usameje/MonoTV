package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.util.FriendlySyncFailure
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.displayText
import tv.own.owntv.ui.components.formatCount
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Semi-automatic EPG flow after a playlist import: ask → sync with a live programme count → done. */
sealed interface EpgSyncUi {
    data object Hidden : EpgSyncUi
    data class Ask(val sourceName: String) : EpgSyncUi
    data class Syncing(val count: Int) : EpgSyncUi
    data object Done : EpgSyncUi
    data class Failed(val failure: FriendlySyncFailure) : EpgSyncUi
}

/**
 * After a playlist imports, ask whether to sync its TV guide now (syncing it automatically,
 * which was slow). "Sync now" runs in the foreground and shows a **live programme count** — exactly like the
 * playlist import — then a brief "Done", and closes itself.
 */
@Composable
fun EpgSyncDialog(
    state: EpgSyncUi,
    onSync: () -> Unit,
    onDismiss: () -> Unit,
    // When non-null, the "Syncing" step offers "Run in background": enter the app now while the guide
    // keeps downloading (the sync runs in the activity-scoped ViewModel, so it survives). Null hides it.
    onBackground: (() -> Unit)? = null,
) {
    if (state is EpgSyncUi.Done) LaunchedEffect(Unit) { delay(1_800); onDismiss() } // auto-close
    when (state) {
        EpgSyncUi.Hidden -> Unit
        is EpgSyncUi.Ask -> MonoWindow(
            icon = OwnTVIcon.EPG,
            title = stringResource(R.string.settings_sync_guide_question),
            line = stringResource(R.string.settings_sync_guide_description, state.sourceName),
            onDismiss = onDismiss,
            buttons = listOf(
                MonoWindowButton(stringResource(R.string.settings_not_now), onDismiss),
                MonoWindowButton(stringResource(R.string.settings_sync_now), onSync, focused = true),
            ),
        )
        is EpgSyncUi.Syncing -> MonoWindow(
            icon = OwnTVIcon.REFRESH,
            title = stringResource(R.string.settings_syncing_guide),
            line = null,
            onDismiss = onDismiss,
            // Back does nothing while it syncs: the user leaves with the button, not by accident.
            closable = false,
            buttons = listOfNotNull(
                onBackground?.let { MonoWindowButton(stringResource(R.string.window_continue_background), it, focused = true) },
            ),
        ) { GuideCount(state.count) }
        EpgSyncUi.Done -> MonoWindow(
            icon = OwnTVIcon.CHECK_CIRCLE,
            title = stringResource(R.string.settings_guide_synced),
            line = null,
            onDismiss = onDismiss,
            buttons = listOf(MonoWindowButton(stringResource(R.string.common_done), onDismiss, focused = true)),
        )
        is EpgSyncUi.Failed -> MonoWindow(
            icon = OwnTVIcon.WARNING,
            title = stringResource(R.string.settings_guide_sync_failed),
            line = state.failure.displayText(),
            onDismiss = onDismiss,
            buttons = listOf(MonoWindowButton(stringResource(R.string.content_close), onDismiss, focused = true)),
        )
    }
}

/** How many programmes have arrived so far. */
@Composable
private fun GuideCount(count: Int) {
    Row(
        Modifier.fillMaxWidth().padding(bottom = MonoThemeTokens.spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVSpinner(sizeDp = 18, color = MonoThemeTokens.colors.onBackground)
        MonoText(
            if (count > 0) formatCount(count) else stringResource(R.string.settings_connecting),
            style = MonoThemeTokens.typography.heading,
            color = MonoThemeTokens.colors.onBackground,
        )
    }
}
