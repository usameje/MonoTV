package tv.own.owntv.features.settings

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.categorylock.PinAttempt
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.profiles.ProtectedProfilePinDialog
import tv.own.owntv.ui.components.BrowseMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.StorageBrowser
import tv.own.owntv.ui.components.mono.MonoCheckOptionRow
import tv.own.owntv.ui.components.mono.MonoMenuDivider
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.io.File

internal class BackupDialogState {
    var browser by mutableStateOf(BrowseMode.FOLDER)
    var showBrowser by mutableStateOf(false)
    var showExportPicker by mutableStateOf(false)
    var pendingFolderBrowser by mutableStateOf(false)
    var exportSections by mutableStateOf(BackupManager.Section.entries.toSet())
    var showProfilePicker by mutableStateOf(false)
    var exportProfiles by mutableStateOf<Set<Long>>(emptySet())
    var exportFolder by mutableStateOf<File?>(null)
    var showRemoteRestore by mutableStateOf(false)
    var exportToRemote by mutableStateOf(false)
    var showRemoteExportPassword by mutableStateOf(false)
    var showRemoteExport by mutableStateOf(false)
    var dialogReturn by mutableStateOf<FocusRequester?>(null)

    fun isAnyOpen(vmState: BackupViewModel.State): Boolean =
        showBrowser || showExportPicker || showProfilePicker || pendingFolderBrowser || exportFolder != null ||
            showRemoteRestore || showRemoteExportPassword || showRemoteExport ||
            vmState is BackupViewModel.State.ChooseRestore || vmState is BackupViewModel.State.NeedPassword ||
            vmState is BackupViewModel.State.ProfileClashes
}

@Composable
internal fun BackupDialogsHost(
    vm: BackupViewModel,
    state: BackupViewModel.State,
    profileChoices: BackupViewModel.ProfileChoices?,
    dialogs: BackupDialogState,
) {
    if (dialogs.showProfilePicker) {
        profileChoices?.let { choices ->
            ProfilePickerDialog(
                profiles = choices.profiles,
                activeId = choices.activeId,
                protectedIds = choices.protectedIds,
                verifyPin = vm::verifyPin,
                onConfirm = { picked ->
                    dialogs.exportProfiles = picked
                    dialogs.showProfilePicker = false
                    dialogs.showExportPicker = true
                },
                onDismiss = { dialogs.showProfilePicker = false },
            )
        }
    }
    if (dialogs.showExportPicker) {
        SectionPickerDialog(
            title = stringResource(R.string.settings_backup_what_backup),
            sections = BackupManager.Section.entries,
            initial = BackupManager.Section.entries.toSet(),
            confirmLabel = if (dialogs.exportToRemote) stringResource(R.string.settings_backup_continue) else stringResource(R.string.settings_backup_choose_folder_action),
            onConfirm = { chosen ->
                dialogs.exportSections = chosen
                dialogs.showExportPicker = false
                if (dialogs.exportToRemote) dialogs.showRemoteExportPassword = true else dialogs.pendingFolderBrowser = true
            },
            onDismiss = { dialogs.showExportPicker = false },
        )
    }
    BackupRestoreDialogsHost(vm, state, dialogs)
}

@Composable
private fun BackupRestoreDialogsHost(
    vm: BackupViewModel,
    state: BackupViewModel.State,
    dialogs: BackupDialogState,
) {
    (state as? BackupViewModel.State.ChooseRestore)?.let { choose ->
        val deviceSettings = remember(choose.file) { mutableStateOf(false) }
        SectionPickerDialog(
            title = stringResource(R.string.settings_backup_what_restore),
            sections = BackupManager.Section.entries.filter { it in choose.available },
            initial = choose.available,
            confirmLabel = stringResource(R.string.settings_backup_restore_action),
            onConfirm = { chosen -> vm.beginImport(choose.file, chosen, choose.encrypted, choose.password, deviceSettings.value) },
            onDismiss = { vm.reset() },
            deviceSettings = deviceSettings.takeIf { choose.fromOtherDevice },
        )
    }
    if (dialogs.showBrowser) {
        StorageBrowser(
            title = stringResource(if (dialogs.browser == BrowseMode.FOLDER) R.string.settings_backup_choose_folder else R.string.settings_backup_pick_file),
            mode = dialogs.browser,
            fileExtensions = BackupManager.RESTORE_EXTENSIONS,
            onPick = { file -> dialogs.showBrowser = false; if (dialogs.browser == BrowseMode.FOLDER) dialogs.exportFolder = file else vm.inspect(file) },
            onDismiss = { dialogs.showBrowser = false },
        )
    }
    (state as? BackupViewModel.State.ProfileClashes)?.let { ask ->
        RestoreClashStep(ask = ask, verify = vm::verifyPin, onDone = { vm.import(ask.file, ask.sections, ask.password, ask.deviceSettings, it) }, onCancel = vm::reset)
    }
    BackupPasswordDialogsHost(vm, state, dialogs)
}

@Composable
private fun BackupPasswordDialogsHost(
    vm: BackupViewModel,
    state: BackupViewModel.State,
    dialogs: BackupDialogState,
) {
    dialogs.exportFolder?.let { folder ->
        BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_encrypt_title),
            message = stringResource(R.string.settings_backup_encrypt_message),
            confirmLabel = stringResource(R.string.settings_backup_encrypt_export),
            skipLabel = stringResource(R.string.settings_backup_export_unencrypted),
            onConfirm = { pass -> dialogs.exportFolder = null; vm.export(folder, dialogs.exportSections, pass, dialogs.exportProfiles) },
            onSkip = { dialogs.exportFolder = null; vm.export(folder, dialogs.exportSections, null, dialogs.exportProfiles) },
            onDismiss = { dialogs.exportFolder = null },
        )
    }
    (state as? BackupViewModel.State.NeedPassword)?.let { need ->
        BackupPasswordDialog(
            title = stringResource(if (need.retry) R.string.settings_backup_wrong_password else R.string.settings_backup_enter_password),
            message = backupNeedPasswordMessage(need),
            confirmLabel = if (need.sealed) stringResource(R.string.settings_backup_unlock) else stringResource(R.string.settings_backup_restore_action),
            skipLabel = if (need.sealed) null else stringResource(R.string.settings_backup_skip_passwords),
            onConfirm = { pass -> val sections = need.sections; if (sections == null) vm.unlock(need.file, pass) else vm.import(need.file, sections, pass, need.deviceSettings) },
            onSkip = { need.sections?.let { vm.import(need.file, it, null, need.deviceSettings) } },
            onDismiss = { vm.reset() },
        )
    }
    if (dialogs.showRemoteExportPassword) {
        BackupPasswordDialog(
            title = stringResource(R.string.settings_backup_encrypt_title),
            message = stringResource(R.string.settings_backup_encrypt_message),
            confirmLabel = stringResource(R.string.settings_backup_encrypt_prepare),
            skipLabel = stringResource(R.string.settings_backup_prepare_unencrypted),
            onConfirm = { pass -> dialogs.showRemoteExportPassword = false; dialogs.showRemoteExport = true; vm.exportRemote(dialogs.exportSections, pass, dialogs.exportProfiles) },
            onSkip = { dialogs.showRemoteExportPassword = false; dialogs.showRemoteExport = true; vm.exportRemote(dialogs.exportSections, null, dialogs.exportProfiles) },
            onDismiss = { dialogs.showRemoteExportPassword = false },
        )
    }
}

@Composable
private fun backupNeedPasswordMessage(need: BackupViewModel.State.NeedPassword): String = stringResource(
    when {
        need.retry && need.sealed -> R.string.settings_backup_password_encrypted_mismatch
        need.retry -> R.string.settings_backup_password_mismatch
        need.sealed -> R.string.settings_backup_encrypted_description
        else -> R.string.settings_backup_saved_passwords_description
    },
)

/** A single-secret prompt with a confirm (encrypt/restore), a skip (no passwords) and cancel. */
@Composable
private fun BackupPasswordDialog(
    title: String,
    message: String,
    confirmLabel: String,
    skipLabel: String?,
    onConfirm: (String) -> Unit,
    onSkip: () -> Unit,
    onDismiss: () -> Unit,
) {
    var password by remember { mutableStateOf(String()) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { firstFocus.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = title,
        body = message,
        width = 520.dp,
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            if (skipLabel != null) PillButton(skipLabel, onClick = onSkip, primary = false)
            PillButton(confirmLabel, onClick = { if (password.isNotBlank()) onConfirm(password) }, primary = true)
        },
    ) {
        StageFieldRow(
            icon = OwnTVIcon.PENCIL,
            label = stringResource(R.string.settings_backup_password),
            value = password,
            onValueChange = { password = it },
            modifier = Modifier.focusRequester(firstFocus),
            password = true,
        )
    }
}

/** Export step 0: choose which profiles the backup contains. */
@Composable
private fun ProfilePickerDialog(
    profiles: List<ProfileEntity>,
    activeId: Long,
    protectedIds: Set<Long>,
    verifyPin: suspend (ProfileEntity, String) -> PinAttempt,
    onConfirm: (Set<Long>) -> Unit,
    onDismiss: () -> Unit,
) {
    var ticked by remember(activeId) { mutableStateOf(if (profiles.any { it.id == activeId }) setOf(activeId) else emptySet()) }
    var pinFor by remember { mutableStateOf<ProfileEntity?>(null) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(pinFor == null) { if (pinFor == null) { withFrameNanos { }; runCatching { firstFocus.requestFocus() } } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_backup_which_profiles),
        body = stringResource(R.string.settings_backup_selected_profiles),
        width = 520.dp,
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            PillButton(stringResource(R.string.settings_backup_continue), onClick = { if (ticked.isNotEmpty()) onConfirm(ticked) }, primary = true)
        },
    ) {
        profiles.forEachIndexed { i, p ->
            val locked = p.id in protectedIds && p.id != activeId
            val desc = when {
                locked -> stringResource(R.string.settings_backup_pin_locked)
                p.isKids -> stringResource(R.string.settings_backup_kids_profile)
                else -> null
            }
            MonoCheckOptionRow(
                label = if (p.id == activeId) stringResource(R.string.settings_backup_profile_current, p.name) else p.name,
                desc = desc,
                checked = p.id in ticked,
                onToggle = {
                    when {
                        p.id in ticked -> ticked = ticked - p.id
                        locked -> pinFor = p
                        else -> ticked = ticked + p.id
                    }
                },
                modifier = Modifier
                    .padding(bottom = MonoThemeTokens.spacing.xs)
                    .then(if (i == 0) Modifier.focusRequester(firstFocus) else Modifier),
            )
        }
    }
    pinFor?.let { profile ->
        ProtectedProfilePinDialog(
            profileName = profile.name,
            body = stringResource(R.string.settings_backup_profile_pin_description),
            verify = { pin -> verifyPin(profile, pin) },
            onUnlocked = { ticked = ticked + profile.id; pinFor = null },
            onDismiss = { pinFor = null },
        )
    }
}

/** Widened for More's Backup pane, which lists what a backup carries. One mapping, not two. */
internal fun sectionLabelRes(section: BackupManager.Section): Int = when (section) {
    BackupManager.Section.SOURCES -> R.string.settings_backup_section_sources
    BackupManager.Section.CUSTOMIZE -> R.string.settings_backup_section_customize
    BackupManager.Section.FAVORITES -> R.string.settings_backup_section_favorites
    BackupManager.Section.HISTORY -> R.string.settings_backup_section_history
    BackupManager.Section.RESUME -> R.string.settings_backup_section_resume
    BackupManager.Section.MANUAL_REORDER -> R.string.settings_backup_section_reorder
    BackupManager.Section.SETTINGS -> R.string.settings_backup_section_settings
}

private fun sectionDescriptionRes(section: BackupManager.Section): Int = when (section) {
    BackupManager.Section.SOURCES -> R.string.settings_backup_section_sources_desc
    BackupManager.Section.CUSTOMIZE -> R.string.settings_backup_section_customize_desc
    BackupManager.Section.FAVORITES -> R.string.settings_backup_section_favorites_desc
    BackupManager.Section.HISTORY -> R.string.settings_backup_section_history_desc
    BackupManager.Section.RESUME -> R.string.settings_backup_section_resume_desc
    BackupManager.Section.MANUAL_REORDER -> R.string.settings_backup_section_reorder_desc
    BackupManager.Section.SETTINGS -> R.string.settings_backup_section_settings_desc
}

/** Multi-select dialog over backup sections, with an "Everything" toggle on top. */
@Composable
internal fun SectionPickerDialog(
    title: String,
    sections: List<BackupManager.Section>,
    initial: Set<BackupManager.Section>,
    confirmLabel: String,
    onConfirm: (Set<BackupManager.Section>) -> Unit,
    onDismiss: () -> Unit,
    deviceSettings: MutableState<Boolean>? = null,
    warnWithoutSources: Boolean = false,
) {
    var selected by remember { mutableStateOf(initial) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { firstFocus.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss, title = title, width = 560.dp,
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            PillButton(confirmLabel, onClick = { if (selected.isNotEmpty()) onConfirm(selected) }, primary = true)
        },
    ) {
        MonoCheckOptionRow(
            label = stringResource(R.string.settings_backup_everything),
            desc = null,
            checked = selected.size == sections.size,
            onToggle = { selected = if (selected.size == sections.size) emptySet() else sections.toSet() },
            modifier = Modifier.focusRequester(firstFocus),
        )
        MonoMenuDivider()
        sections.forEach { section ->
            MonoCheckOptionRow(
                label = stringResource(sectionLabelRes(section)),
                desc = stringResource(sectionDescriptionRes(section)),
                checked = section in selected,
                onToggle = { selected = if (section in selected) selected - section else selected + section },
                modifier = Modifier.padding(bottom = MonoThemeTokens.spacing.xs),
            )
        }
        if (deviceSettings != null && BackupManager.Section.SETTINGS in selected) {
            MonoMenuDivider()
            MonoCheckOptionRow(
                label = stringResource(R.string.settings_backup_device_settings),
                desc = stringResource(R.string.settings_backup_device_settings_desc),
                checked = deviceSettings.value,
                onToggle = { deviceSettings.value = !deviceSettings.value },
            )
        }
        if (warnWithoutSources && selected.isNotEmpty() && BackupManager.Section.SOURCES !in selected) {
            Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
            MonoText(
                text = stringResource(R.string.settings_backup_no_sources_warning),
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.error,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
