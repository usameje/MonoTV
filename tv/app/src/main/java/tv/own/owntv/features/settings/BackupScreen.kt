package tv.own.owntv.features.settings

import android.text.format.DateUtils
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.settings.mono.MonoActionPill
import tv.own.owntv.features.settings.mono.MonoBackupActionCard
import tv.own.owntv.features.settings.mono.MonoBackupIncludedChips
import tv.own.owntv.features.settings.mono.MonoBackupStatusCard
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.format.formatBestDateTime
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Backup & Restore (More → Backup & Restore), with selective sections: the user picks what to
 * back up and, on restore, which of the file's sections to apply. Uses an in-app file picker.
 */
@Composable
fun BackupScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    entry: FocusRequester? = null,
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
    val ownFocus = remember { FocusRequester() }
    val firstFocus = entry ?: ownFocus
    val restoreBtnFocus = remember { FocusRequester() }
    val phoneFocus = remember { FocusRequester() }
    val restoreRemoteFocus = remember { FocusRequester() }

    if (onBack != null) BackHandler { onBack() }
    BackupScreenEffects(entry, firstFocus, vm, state, dialogs)
    val working = state == BackupViewModel.State.Working
    val startExport: (Boolean, FocusRequester) -> Unit = { remote, from ->
        if (!working) { dialogs.dialogReturn = from; dialogs.exportToRemote = remote; vm.loadProfiles(); dialogs.showProfilePicker = true }
    }
    MonoShellTheme {
        MonoBackupMainBody(
            modifier = modifier, firstFocus = firstFocus, phoneFocus = phoneFocus, restoreBtnFocus = restoreBtnFocus, restoreRemoteFocus = restoreRemoteFocus,
            lastBackup = lastBackup, playlists = playlists, favoritesTotal = favorites.total, historyTotal = history.total,
            sep = stringResource(R.string.content_epg_bits_separator), state = state,
            onEnterFocus = { val t = dialogs.dialogReturn ?: firstFocus; dialogs.dialogReturn = null; runCatching { t.requestFocus() } },
            onExportLocal = { startExport(false, firstFocus) },
            onExportRemote = { startExport(true, phoneFocus) },
            onRestoreLocal = { if (!working) { dialogs.dialogReturn = restoreBtnFocus; dialogs.browser = BrowseMode.FILE; dialogs.showBrowser = true } },
            onRestoreRemote = { if (!working) { dialogs.dialogReturn = restoreRemoteFocus; dialogs.showRemoteRestore = true } },
        )
    }
    BackupDialogsHost(vm, state, profileChoices, dialogs)
    BackupRemotePanels(vm, state, remoteState, dialogs)
}

@Composable
private fun BackupScreenEffects(
    entry: FocusRequester?,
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
    if (entry == null) {
        LaunchedEffect(Unit) { delay(50); runCatching { firstFocus.requestFocus() } }
    }
    LaunchedEffect(state) {
        if (state is BackupViewModel.State.Error && dialogs.showRemoteExport) {
            vm.stopRemoteExport()
            dialogs.showRemoteExport = false
        }
    }
    val anyOpen = dialogs.isAnyOpen(state)
    LaunchedEffect(anyOpen) {
        if (!anyOpen) {
            dialogs.dialogReturn?.let { btn -> delay(80); runCatching { btn.requestFocus() } }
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
        MonoShellTheme {
            Box(Modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
                RemoteBackupExportScreen(
                    state = remoteState,
                    preparing = state == BackupViewModel.State.Working,
                    onStop = { vm.stopRemoteExport() },
                    onBack = { vm.stopRemoteExport(); dialogs.showRemoteExport = false },
                )
            }
        }
    }
    if (dialogs.showRemoteRestore) {
        MonoShellTheme {
            Box(Modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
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

@Composable
private fun MonoBackupMainBody(
    modifier: Modifier,
    firstFocus: FocusRequester,
    phoneFocus: FocusRequester,
    restoreBtnFocus: FocusRequester,
    restoreRemoteFocus: FocusRequester,
    lastBackup: SettingsRepository.LastBackup?,
    playlists: Int,
    favoritesTotal: Int,
    historyTotal: Int,
    sep: String,
    state: BackupViewModel.State,
    onEnterFocus: () -> Unit,
    onExportLocal: () -> Unit,
    onExportRemote: () -> Unit,
    onRestoreLocal: () -> Unit,
    onRestoreRemote: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val locale = LocalConfiguration.current.locales[0]
    val (statusTitle, statusBody) = backupStatusPair(lastBackup, playlists, favoritesTotal, historyTotal, sep)
    Column(modifier = modifier.verticalScroll(rememberScrollState()).focusProperties { onEnter = { onEnterFocus() } }.focusGroup()) {
        MonoText(stringResource(R.string.settings_backup_title), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoBackupStatusCard(statusTitle, statusBody, warning = lastBackup == null, modifier = Modifier.padding(top = spacing.lg))
        Row(Modifier.padding(top = spacing.md).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            MonoBackupActionCard(OwnTVIcon.DOWNLOADS, stringResource(R.string.more_backup_now), stringResource(R.string.more_backup_now_body), Modifier.weight(1f).fillMaxHeight()) {
                MonoActionPill(stringResource(R.string.more_backup_file_tv), OwnTVIcon.FOLDER, onExportLocal, Modifier.focusRequester(firstFocus))
                MonoActionPill(stringResource(R.string.settings_backup_remote), OwnTVIcon.NETWORK, onExportRemote, Modifier.focusRequester(phoneFocus))
            }
            MonoBackupActionCard(OwnTVIcon.REFRESH, stringResource(R.string.settings_backup_restore_action), stringResource(R.string.more_restore_body), Modifier.weight(1f).fillMaxHeight()) {
                MonoActionPill(stringResource(R.string.more_backup_file_tv), OwnTVIcon.FOLDER, onRestoreLocal, Modifier.focusRequester(restoreBtnFocus))
                MonoActionPill(stringResource(R.string.settings_backup_remote), OwnTVIcon.NETWORK, onRestoreRemote, Modifier.focusRequester(restoreRemoteFocus))
            }
        }
        MonoText(
            stringResource(R.string.more_backup_included).uppercase(locale),
            style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = spacing.lg, bottom = spacing.sm),
        )
        MonoBackupIncludedChips(BackupManager.Section.entries.map { stringResource(sectionLabelRes(it)) })
        MonoBackupOutcomeMessage(state)
    }
}

@Composable
private fun MonoBackupOutcomeMessage(state: BackupViewModel.State) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    when (state) {
        BackupViewModel.State.Working -> Row(Modifier.padding(top = spacing.md), verticalAlignment = Alignment.CenterVertically) {
            OwnTVSpinner(sizeDp = 20)
            Spacer(Modifier.width(spacing.sm))
            MonoText(stringResource(R.string.settings_backup_working), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        }
        is BackupViewModel.State.Done -> when (state.kind) {
            DoneKind.EXPORTED -> MonoText(
                if (state.passwordsOmitted) stringResource(R.string.settings_backup_saved_to_without_passwords, state.path.orEmpty())
                else stringResource(R.string.settings_backup_saved_to, state.path.orEmpty()),
                style = MonoThemeTokens.typography.meta, color = colors.accent, modifier = Modifier.padding(top = spacing.md),
            )
            DoneKind.RESTORED -> Column(Modifier.padding(top = spacing.md)) {
                MonoText(pluralStringResource(R.plurals.settings_backup_restored, state.items, state.items).westernDigits(), style = MonoThemeTokens.typography.meta, color = colors.accent)
                MonoText(stringResource(R.string.settings_backup_restore_resync), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
                if (state.passwordsOmitted) MonoText(stringResource(R.string.settings_backup_restore_password_note), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
                if (state.skippedSources > 0) MonoText(pluralStringResource(R.plurals.settings_backup_skipped_sources, state.skippedSources, state.skippedSources).westernDigits(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
                if (state.invalidLocale) MonoText(stringResource(R.string.settings_backup_invalid_locale), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
            }
        }
        is BackupViewModel.State.Error -> {
            val res = when (state.kind) {
                BackupError.EXPORT -> R.string.settings_backup_export_error
                BackupError.READ -> R.string.settings_backup_read_error
                BackupError.IMPORT -> R.string.settings_backup_import_error
            }
            MonoText(stringResource(res), style = MonoThemeTokens.typography.meta, color = colors.error, modifier = Modifier.padding(top = spacing.md))
        }
        else -> Unit
    }
}
