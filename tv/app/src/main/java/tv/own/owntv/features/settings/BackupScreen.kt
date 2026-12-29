package tv.own.owntv.features.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * Backup & Restore (Settings → App), with selective sections: the user picks what to
 * back up and, on restore, which of the file's sections to apply. Uses an in-app file picker.
 */
@Composable
fun BackupScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val vm: BackupViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val remoteState by vm.remoteState.collectAsStateWithLifecycle()
    val profileChoices by vm.profileChoices.collectAsStateWithLifecycle()
    val counts: MoreCountsViewModel = koinViewModel()
    val lastBackup by counts.lastBackup.collectAsStateWithLifecycle()
    val favorites by counts.favorites.collectAsStateWithLifecycle()
    val history by counts.history.collectAsStateWithLifecycle()
    val playlists by counts.playlistCount.collectAsStateWithLifecycle()
    val dialogs = remember { BackupDialogState() }
    val firstFocus = remember { FocusRequester() }
    val restoreBtnFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    val restoreRemoteFocus = remember { FocusRequester() }

    BackupScreenEffects(firstFocus, vm, state, dialogs)
    val working = state == BackupViewModel.State.Working
    val startExport: (Boolean, FocusRequester) -> Unit = { remote, from ->
        if (!working) { dialogs.dialogReturn = from; dialogs.exportToRemote = remote; vm.loadProfiles(); dialogs.showProfilePicker = true }
    }
    BackupMainPage(
        onBack = onBack, modifier = modifier, firstFocus = firstFocus, phoneFocus = phoneFocus, restoreBtnFocus = restoreBtnFocus, restoreRemoteFocus = restoreRemoteFocus,
        status = backupStatusPair(lastBackup, playlists, favorites.total, history.total, stringResource(R.string.content_epg_bits_separator)),
        state = state,
        onExportLocal = { startExport(false, firstFocus) },
        onExportRemote = { startExport(true, phoneFocus) },
        onRestoreLocal = { if (!working) { dialogs.dialogReturn = restoreBtnFocus; dialogs.browser = BrowseMode.FILE; dialogs.showBrowser = true } },
        onRestoreRemote = { if (!working) { dialogs.dialogReturn = restoreRemoteFocus; dialogs.showRemoteRestore = true } },
    )
    BackupDialogsHost(vm, state, profileChoices, dialogs)
    BackupRemotePanels(vm, state, remoteState, dialogs)
}

@Composable
private fun BackupScreenEffects(
    firstFocus: FocusRequester,
    vm: BackupViewModel,
    state: BackupViewModel.State,
    dialogs: BackupDialogState,
) {
    LaunchedEffect(dialogs.pendingFolderBrowser) {
        if (dialogs.pendingFolderBrowser) {
            delay(120)
            dialogs.browser = BrowseMode.FOLDER
            dialogs.showBrowser = true
            dialogs.pendingFolderBrowser = false
        }
    }
    LaunchedEffect(Unit) { delay(50); runCatching { firstFocus.requestFocus() } }
    LaunchedEffect(state) {
        if (state is BackupViewModel.State.Error && dialogs.showRemoteExport) {
            vm.stopRemoteExport()
            dialogs.showRemoteExport = false
        }
    }
    val anyOpen = dialogs.isAnyOpen(state)
    LaunchedEffect(anyOpen) {
        if (!anyOpen) {
            dialogs.dialogReturn?.let { btn -> dialogs.dialogReturn = null; delay(80); runCatching { btn.requestFocus() } }
        }
    }
}

@Composable
private fun BackupRemotePanels(
    vm: BackupViewModel,
    state: BackupViewModel.State,
    remoteState: tv.own.owntv.core.companion.CompanionServerState,
    dialogs: BackupDialogState,
) {
    if (dialogs.showRemoteExport) {
        RemoteBackupExportScreen(
            state = remoteState,
            preparing = state == BackupViewModel.State.Working,
            onStop = { vm.stopRemoteExport() },
            onBack = { vm.stopRemoteExport(); dialogs.showRemoteExport = false },
        )
    }
    if (dialogs.showRemoteRestore) {
        RemoteBackupRestoreScreen(
            state = remoteState,
            backups = vm.remoteBackups,
            onStart = { port -> vm.startRemoteRestore(port) },
            onStop = { vm.stopRemoteRestore() },
            onBackupReceived = { file -> dialogs.showRemoteRestore = false; vm.inspect(file) },
            onBack = { vm.stopRemoteRestore(); dialogs.showRemoteRestore = false },
        )
    }
}

@Composable
private fun backupStatusPair(
    lastBackup: SettingsRepository.LastBackup?,
    playlists: Int,
    favoritesTotal: Int,
    historyTotal: Int,
    sep: String,
): Pair<String, String> {
    val context = LocalContext.current
    if (lastBackup == null) {
        return stringResource(R.string.more_backup_never_title) to stringResource(
            R.string.more_backup_never_body,
            pluralStringResource(R.plurals.more_playlist_count, playlists, playlists),
            pluralStringResource(R.plurals.more_count_favorites, favoritesTotal, favoritesTotal),
            pluralStringResource(R.plurals.more_count_history, historyTotal, historyTotal),
        ).westernDigits()
    }
    val title = (stringResource(R.string.more_pane_last_backup) + sep + DateUtils.getRelativeTimeSpanString(lastBackup.at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS)).westernDigits()
    val body = listOfNotNull(
        formatBestDateTime(context, "dMMMyyyy", lastBackup.at),
        Formatter.formatShortFileSize(context, lastBackup.bytes),
        if (lastBackup.encrypted) stringResource(R.string.more_pane_encrypted) else null,
        lastBackup.path.takeIf { it.isNotBlank() },
    ).joinToString(sep).westernDigits()
    return title to body
}

/** Title string IDs of the four backup and restore rows, in page order. */
internal val BACKUP_ROW_TITLES = listOf(
    R.string.settings_backup_save_device,
    R.string.settings_backup_save_phone,
    R.string.settings_backup_restore_device,
    R.string.settings_backup_restore_phone,
)

@Composable
private fun BackupMainPage(
    onBack: () -> Unit,
    modifier: Modifier,
    firstFocus: FocusRequester,
    phoneFocus: FocusRequester,
    restoreBtnFocus: FocusRequester,
    restoreRemoteFocus: FocusRequester,
    status: Pair<String, String>,
    state: BackupViewModel.State,
    onExportLocal: () -> Unit,
    onExportRemote: () -> Unit,
    onRestoreLocal: () -> Unit,
    onRestoreRemote: () -> Unit,
) {
    val saveDevice = stringResource(BACKUP_ROW_TITLES[0])
    val savePhone = stringResource(BACKUP_ROW_TITLES[1])
    val restoreDevice = stringResource(BACKUP_ROW_TITLES[2])
    val restorePhone = stringResource(BACKUP_ROW_TITLES[3])
    StageFullPage(parents = emptyList(), title = stringResource(R.string.settings_backup_title), count = "", onBack = onBack, modifier = modifier, rowsFocus = remember { FocusRequester() }) {
        val outcome = backupOutcome(state)
        if (outcome != null) StageSettingsNote(outcome.first, outcome.second) else StageSettingsNote(status.first, status.second)
        StageSettingsHeading(stringResource(R.string.more_backup_now), null)
        StageSettingRow(OwnTVIcon.FOLDER, saveDevice, null, SettingValue.Opens(null), onExportLocal, Modifier.focusRequester(firstFocus), help = SettingHelp(saveDevice, stringResource(R.string.more_backup_now_body)))
        StageSettingRow(OwnTVIcon.PHONE, savePhone, null, SettingValue.Opens(null), onExportRemote, Modifier.focusRequester(phoneFocus), help = SettingHelp(savePhone, stringResource(R.string.settings_backup_save_phone_help)))
        StageSettingsHeading(stringResource(R.string.settings_backup_restore_action), null)
        StageSettingRow(OwnTVIcon.FOLDER, restoreDevice, null, SettingValue.Opens(null), onRestoreLocal, Modifier.focusRequester(restoreBtnFocus), help = SettingHelp(restoreDevice, stringResource(R.string.more_restore_body)))
        StageSettingRow(OwnTVIcon.PHONE, restorePhone, null, SettingValue.Opens(null), onRestoreRemote, Modifier.focusRequester(restoreRemoteFocus), help = SettingHelp(restorePhone, stringResource(R.string.settings_backup_restore_phone_help)))
    }
}

/** How the last backup or restore went, and what to know about it; null while there is nothing to say. */
@Composable
private fun backupOutcome(state: BackupViewModel.State): Pair<String, String?>? = when (state) {
    BackupViewModel.State.Working -> stringResource(R.string.settings_backup_working) to null
    is BackupViewModel.State.Done -> when (state.kind) {
        DoneKind.EXPORTED -> stringResource(
            if (state.passwordsOmitted) R.string.settings_backup_saved_to_without_passwords else R.string.settings_backup_saved_to,
            state.path.orEmpty(),
        ) to null
        DoneKind.RESTORED -> pluralStringResource(R.plurals.settings_backup_restored, state.items, state.items).westernDigits() to listOfNotNull(
            stringResource(R.string.settings_backup_restore_resync),
            if (state.passwordsOmitted) stringResource(R.string.settings_backup_restore_password_note) else null,
            if (state.skippedSources > 0) pluralStringResource(R.plurals.settings_backup_skipped_sources, state.skippedSources, state.skippedSources).westernDigits() else null,
            if (state.invalidLocale) stringResource(R.string.settings_backup_invalid_locale) else null,
        ).joinToString("\n")
    }
    is BackupViewModel.State.Error -> stringResource(
        when (state.kind) {
            BackupError.EXPORT -> R.string.settings_backup_export_error
            BackupError.READ -> R.string.settings_backup_read_error
            BackupError.IMPORT -> R.string.settings_backup_import_error
        },
    ) to null
    else -> null
}
