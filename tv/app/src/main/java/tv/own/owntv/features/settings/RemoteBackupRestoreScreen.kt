package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import kotlinx.coroutines.flow.Flow
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.ui.components.OwnTVIcon
import java.io.File
import tv.own.owntv.ui.components.mono.MonoWindow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.MonoCompanionStatus

/**
 * Remote restore: opens the LAN companion server in backup-upload mode and shows the PIN, a QR of the
 * URL, and the URL text so another device on the same Wi-Fi can send an OwnTV backup file to the TV. When an
 * upload arrives, [onBackupReceived] hands the saved file off to the normal restore flow (section
 * picker, password prompt). The listener stops automatically when this screen leaves composition.
 *
 * Shared by More → Backup & Restore and the first-run/add-profile setup wizard.
 */
@Composable
fun RemoteBackupRestoreScreen(
    state: CompanionServerState,
    backups: Flow<File>,
    onStart: (port: Int) -> Unit,
    onStop: () -> Unit,
    onBackupReceived: (File) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // Open a fresh backup-upload session on entry; stop it when the screen leaves.
    LaunchedEffect(Unit) { onStart(CompanionLink.DEFAULT_PORT) }
    LaunchedEffect(backups) { backups.collect(onBackupReceived) }
    DisposableEffect(Unit) { onDispose { onStop() } }

    val restart = { onStart(CompanionLink.DEFAULT_PORT) }
    MonoWindow(
        icon = OwnTVIcon.BACKUP,
        title = stringResource(R.string.settings_restore_remote_title),
        line = stringResource(R.string.settings_restore_remote_description),
        onDismiss = onBack,
        modifier = modifier,
        focusKey = state::class,
        buttons = listOfNotNull(
            when (state) {
                is CompanionServerState.Failed -> MonoWindowButton(stringResource(R.string.settings_try_again), restart)
                // Restarting mints a fresh PIN, so this is the recovery path — not a retry of a failure.
                CompanionServerState.Locked -> MonoWindowButton(stringResource(R.string.settings_new_pin), restart)
                else -> null
            },
            MonoWindowButton(stringResource(R.string.common_back), onBack, focused = true),
        ),
    ) { MonoCompanionStatus(state) }
}

/**
 * Remote export: the TV has written the backup to a cache file and is serving it over the companion
 * server. Shows the PIN, a QR of the URL, and the URL text so another device on the same Wi-Fi can
 * open it, enter the PIN and download the file. The server is started by the ViewModel (after the
 * export finishes) and stopped when this screen leaves composition.
 */
@Composable
fun RemoteBackupExportScreen(
    state: CompanionServerState,
    preparing: Boolean,
    onStop: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    DisposableEffect(Unit) { onDispose { onStop() } }

    MonoWindow(
        icon = OwnTVIcon.BACKUP,
        title = stringResource(R.string.settings_download_remote_title),
        line = stringResource(if (preparing) R.string.settings_preparing_backup else R.string.settings_download_remote_description),
        onDismiss = onBack,
        modifier = modifier,
        focusKey = state::class,
        buttons = listOf(MonoWindowButton(stringResource(R.string.common_done), onBack, focused = true)),
    ) { if (!preparing) MonoCompanionStatus(state) }
}
