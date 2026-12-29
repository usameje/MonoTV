package tv.own.owntv.features.settings

import android.text.format.DateUtils
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.companion.CompanionLink
import tv.own.owntv.core.sync.local.SyncDirection
import tv.own.owntv.core.sync.local.SyncFailure
import tv.own.owntv.features.setup.WizardAction
import tv.own.owntv.features.setup.WizardFrame
import tv.own.owntv.features.setup.WizardStep
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.LocalPanelRows
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoCheckOptionRow
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoWindowButtons
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.panelWordsInset
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val PIN_LENGTH = 6

/** First-run setup entry reusing the Local sync step blocks inside [WizardFrame]. */
@Composable
fun SetupLocalSyncScreen(onRestored: () -> Unit, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val vm: LocalSyncViewModel = koinViewModel()
    var started by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { vm.beginPairing(); started = true }
    val step = vm.step
    LaunchedEffect(step, started) {
        when {
            !started -> Unit
            step == null -> onBack()
            step is LocalSyncViewModel.Step.ChooseDirection -> vm.chooseDirection(SyncDirection.RECEIVE)
            else -> Unit
        }
    }
    val leave = { if (step is LocalSyncViewModel.Step.Result) onRestored() else vm.cancel() }
    var manual by remember { mutableStateOf(String()) }
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(step is LocalSyncViewModel.Step.FindDevice) { delay(80); runCatching { firstFocus.requestFocus() } }
    val finding = step is LocalSyncViewModel.Step.FindDevice
    WizardFrame(
        step = WizardStep.PROFILE,
        title = stringResource(R.string.setup_sync_device),
        sub = stringResource(R.string.local_sync_find_hint),
        back = WizardAction(stringResource(R.string.common_cancel), leave),
        next = if (finding) WizardAction(stringResource(R.string.settings_backup_continue), { if (manual.isNotBlank()) vm.chooseAddress(manual.trim(), portOf(manual)) }, enabled = manual.isNotBlank()) else null,
    ) {
        SetupLocalSyncBody(vm, step, manual, { manual = it }, firstFocus, onRestored)
    }
}

@Composable
private fun SetupLocalSyncBody(
    vm: LocalSyncViewModel,
    step: LocalSyncViewModel.Step?,
    manual: String,
    onManualChange: (String) -> Unit,
    firstFocus: FocusRequester,
    onRestored: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    when (step) {
        null -> Unit
        is LocalSyncViewModel.Step.FindDevice -> SetupFindDeviceRows(vm, manual, onManualChange, firstFocus)
        is LocalSyncViewModel.Step.EnterPin -> PinBlock(vm)
        is LocalSyncViewModel.Step.ChooseDirection -> Unit
        is LocalSyncViewModel.Step.ChooseSections -> SectionsBlock(vm, step)
        is LocalSyncViewModel.Step.Confirm -> ConfirmBlock(vm, step)
        is LocalSyncViewModel.Step.Result -> SetupResultBlock(step, onDone = onRestored)
    }
    vm.error?.let { failure ->
        MonoText(stringResource(failure.messageRes()), style = MonoThemeTokens.typography.body, color = colors.error, modifier = Modifier.padding(top = spacing.md))
        PillButton(stringResource(R.string.settings_close), onClick = vm::dismissError, primary = false, modifier = Modifier.padding(top = spacing.sm))
    }
    if (vm.busy) {
        MonoText(stringResource(R.string.local_sync_working), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = spacing.md))
    }
}

@Composable
private fun SetupFindDeviceRows(
    vm: LocalSyncViewModel,
    manual: String,
    onManualChange: (String) -> Unit,
    firstFocus: FocusRequester,
) {
    if (vm.found.isEmpty()) {
        StageSettingRow(
            icon = OwnTVIcon.REFRESH,
            title = stringResource(R.string.local_sync_searching),
            desc = stringResource(R.string.setup_device_appear),
            value = SettingValue.Custom {
                MonoText("…", style = MonoThemeTokens.typography.label, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            },
            onClick = {},
            modifier = Modifier.focusRequester(firstFocus),
        )
    } else {
        vm.found.forEachIndexed { i, device ->
            val known = vm.pairedMatch(device)
            StageSettingRow(
                icon = OwnTVIcon.PHONE,
                title = device.name,
                desc = if (known != null) stringResource(R.string.local_sync_already_paired) else device.address,
                value = SettingValue.Opens(null),
                onClick = { vm.choose(device) },
                modifier = if (i == 0) Modifier.focusRequester(firstFocus) else Modifier,
            )
        }
    }
    val addressLabel = stringResource(R.string.local_sync_manual_address_label)
    StageFieldRow(
        OwnTVIcon.PENCIL, addressLabel, manual, onManualChange,
        help = SettingHelp(addressLabel, stringResource(R.string.settings_form_field_help)),
        placeholder = stringResource(R.string.setup_device_address_hint),
    )
}

@Composable
private fun SetupResultBlock(step: LocalSyncViewModel.Step.Result, onDone: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        MonoText(stringResource(R.string.local_sync_done), style = MonoThemeTokens.typography.title, color = colors.onBackground)
        step.received?.let {
            MonoText(stringResource(R.string.local_sync_received_items, it.items).westernDigits(), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted)
        }
        Spacer(Modifier.height(spacing.sm))
        PillButton(stringResource(R.string.common_done), onClick = onDone, primary = true)
    }
}

/** The steps of a sync, one after the other in the same side panel. Back leaves the sync. */
@Composable
internal fun LocalSyncStepPanel(vm: LocalSyncViewModel, step: LocalSyncViewModel.Step) {
    val first = remember { FocusRequester() }
    val (title, line) = stepWords(step)
    MonoActionPanel(icon = OwnTVIcon.PHONE, title = title, line = line, onDismiss = vm::cancel, first = first, focusKey = step::class) {
        Column(Modifier.focusGroup().focusRequester(first), verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
            when (step) {
                is LocalSyncViewModel.Step.FindDevice -> FindDeviceBlock(vm)
                is LocalSyncViewModel.Step.EnterPin -> PinBlock(vm)
                is LocalSyncViewModel.Step.ChooseDirection -> DirectionBlock(vm, step)
                is LocalSyncViewModel.Step.ChooseSections -> SectionsBlock(vm, step)
                is LocalSyncViewModel.Step.Confirm -> ConfirmBlock(vm, step)
                is LocalSyncViewModel.Step.Result -> ResultBlock(vm, step)
            }
        }
    }
}

/** A step's title and the line under it. */
@Composable
private fun stepWords(step: LocalSyncViewModel.Step): Pair<String, String?> = when (step) {
    is LocalSyncViewModel.Step.FindDevice -> stringResource(R.string.local_sync_title) to stringResource(R.string.local_sync_find_hint)
    is LocalSyncViewModel.Step.EnterPin -> stringResource(R.string.local_sync_title) to stringResource(R.string.local_sync_enter_pin_description)
    is LocalSyncViewModel.Step.ChooseDirection -> step.device.name to lastSyncedText(step.device.lastSyncAt)
    is LocalSyncViewModel.Step.ChooseSections -> stringResource(step.direction.whatRes()) to stringResource(R.string.local_sync_sections_hint)
    is LocalSyncViewModel.Step.Confirm -> stringResource(R.string.local_sync_confirm_title) to
        stringResource(if (step.preview.isEmpty) R.string.local_sync_nothing_to_change else R.string.local_sync_confirm_hint)
    is LocalSyncViewModel.Step.Result -> stringResource(R.string.local_sync_done) to null
}

private fun SyncDirection.whatRes(): Int = when (this) {
    SyncDirection.SEND -> R.string.local_sync_what_to_send
    SyncDirection.RECEIVE -> R.string.local_sync_what_to_receive
    SyncDirection.MERGE -> R.string.local_sync_what_to_merge
}

/** The words of a step inside the setup page; the side panel has them at its top. */
@Composable
private fun PageOnly(words: @Composable () -> Unit) {
    if (!LocalPanelRows.current) words()
}

/** Plain words stand on the line of the panel's rows. */
@Composable
private fun wordsInset(): Modifier = if (LocalPanelRows.current) Modifier.padding(horizontal = panelWordsInset) else Modifier

@Composable
internal fun FindDeviceBlock(vm: LocalSyncViewModel) {
    var manual by remember { mutableStateOf(String()) }
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        if (vm.found.isEmpty()) {
            MonoText(stringResource(R.string.local_sync_searching), wordsInset(), style = MonoThemeTokens.typography.body, color = MonoThemeTokens.colors.onSurfaceMuted)
        } else {
            vm.found.forEach { device ->
                val known = vm.pairedMatch(device)
                MonoSidePanelItem(
                    text = device.name,
                    icon = OwnTVIcon.PHONE,
                    subtitle = if (known != null) stringResource(R.string.local_sync_already_paired) else device.address,
                    onClick = { vm.choose(device) },
                )
            }
        }
        Spacer(Modifier.height(MonoListRhythm.GroupGap))
        StageFieldRow(
            icon = OwnTVIcon.PENCIL,
            label = stringResource(R.string.local_sync_manual_address_label),
            value = manual,
            onValueChange = { manual = it },
        )
        StepButtons(
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = vm::cancel,
            confirmLabel = stringResource(R.string.settings_backup_continue),
            onConfirm = { if (manual.isNotBlank()) vm.chooseAddress(manual.trim(), portOf(manual)) },
        )
    }
}

@Composable
internal fun PinBlock(vm: LocalSyncViewModel) {
    var pin by remember { mutableStateOf(String()) }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        PageOnly {
            MonoText(stringResource(R.string.local_sync_enter_pin_description), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted)
            Spacer(Modifier.height(spacing.sm))
        }
        StageFieldRow(
            icon = OwnTVIcon.PENCIL,
            label = stringResource(R.string.local_sync_pin_label),
            value = pin,
            onValueChange = { pin = it.filter(Char::isDigit).take(PIN_LENGTH) },
            keyboardType = KeyboardType.NumberPassword,
        )
        StepButtons(
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = vm::cancel,
            confirmLabel = stringResource(R.string.local_sync_pair),
            onConfirm = { if (pin.length == PIN_LENGTH) vm.submitPin(pin) },
        )
    }
}

@Composable
internal fun DirectionBlock(vm: LocalSyncViewModel, step: LocalSyncViewModel.Step.ChooseDirection) {
    val name = step.device.name
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        MonoSidePanelItem(stringResource(R.string.local_sync_send_to, name), { vm.chooseDirection(SyncDirection.SEND) }, icon = OwnTVIcon.SEND, wrapText = true)
        MonoSidePanelItem(stringResource(R.string.local_sync_receive_from, name), { vm.chooseDirection(SyncDirection.RECEIVE) }, icon = OwnTVIcon.DOWNLOADS, wrapText = true)
        MonoSidePanelItem(stringResource(R.string.local_sync_merge_with, name), { vm.chooseDirection(SyncDirection.MERGE) }, icon = OwnTVIcon.SWAP, wrapText = true)
        MonoSidePanelDivider()
        MonoSidePanelItem(stringResource(R.string.local_sync_unpair), { vm.unpair(step.device); vm.cancel() }, icon = OwnTVIcon.CLOSE, danger = true)
    }
}

@Composable
internal fun SectionsBlock(vm: LocalSyncViewModel, step: LocalSyncViewModel.Step.ChooseSections) {
    var sections by remember { mutableStateOf(BackupManager.Section.entries.toSet()) }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val profile by vm.activeProfileName.collectAsStateWithLifecycle()
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        PageOnly {
            MonoText(stringResource(step.direction.whatRes()), style = MonoThemeTokens.typography.heading, color = colors.onBackground)
            MonoText(stringResource(R.string.local_sync_sections_hint), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        }
        MonoText(stringResource(R.string.local_sync_profile_note, profile), wordsInset(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        Spacer(Modifier.height(MonoListRhythm.HeadingToRows))
        BackupManager.Section.entries.forEach { section ->
            MonoCheckOptionRow(
                label = stringResource(section.labelRes()),
                desc = null,
                checked = section in sections,
                onToggle = { sections = if (section in sections) sections - section else sections + section },
            )
        }
        StepButtons(
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = vm::cancel,
            confirmLabel = stringResource(R.string.settings_backup_continue),
            onConfirm = { if (sections.isNotEmpty()) vm.start(sections) },
        )
    }
}

@Composable
internal fun ConfirmBlock(vm: LocalSyncViewModel, step: LocalSyncViewModel.Step.Confirm) {
    val preview = step.preview
    var deviceSettings by remember(step.file) { mutableStateOf(false) }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        PageOnly { MonoText(stringResource(R.string.local_sync_confirm_title), style = MonoThemeTokens.typography.heading, color = colors.onBackground) }
        if (preview.isEmpty) {
            PageOnly { MonoText(stringResource(R.string.local_sync_nothing_to_change), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted) }
        } else {
            ConfirmChangesList(preview)
        }
        if (preview.hasDeviceSettings) {
            Spacer(Modifier.height(MonoListRhythm.HeadingToRows))
            MonoCheckOptionRow(
                label = stringResource(R.string.settings_backup_device_settings),
                desc = stringResource(R.string.settings_backup_device_settings_desc),
                checked = deviceSettings,
                onToggle = { deviceSettings = !deviceSettings },
            )
        }
        if (step.direction == SyncDirection.MERGE) {
            MonoText(stringResource(R.string.local_sync_merge_note), wordsInset(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted)
        }
        StepButtons(
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = vm::cancel,
            confirmLabel = stringResource(R.string.local_sync_apply),
            onConfirm = { if (!preview.isEmpty) vm.confirm(deviceSettings) },
        )
    }
}

@Composable
private fun ConfirmChangesList(preview: BackupManager.Preview) {
    val colors = MonoThemeTokens.colors
    PageOnly { MonoText(stringResource(R.string.local_sync_confirm_hint), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted) }
    ChangeLine(R.string.local_sync_change_profiles, preview.newProfiles)
    ChangeLine(R.string.local_sync_change_sources, preview.newSources)
    ChangeLine(R.string.local_sync_change_favorites, preview.newFavorites)
    ChangeLine(R.string.local_sync_change_history, preview.newHistory)
    ChangeLine(R.string.local_sync_change_resume, preview.newResume)
    ChangeLine(R.string.local_sync_change_reorder, preview.newReorder)
    ChangeLine(R.string.local_sync_change_settings, preview.changedSettings)
    ChangeLine(R.string.local_sync_change_deletions, preview.deletions)
    if (preview.hasCustomizations) {
        MonoText(stringResource(R.string.local_sync_change_customize), wordsInset(), style = MonoThemeTokens.typography.label, color = colors.onBackground)
    }
}

@Composable
private fun ChangeLine(labelRes: Int, count: Int) {
    if (count <= 0) return
    MonoText(stringResource(labelRes, count).westernDigits(), wordsInset(), style = MonoThemeTokens.typography.label, color = MonoThemeTokens.colors.onBackground)
}

@Composable
internal fun ResultBlock(vm: LocalSyncViewModel, step: LocalSyncViewModel.Step.Result) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(MonoListRhythm.RowGap)) {
        step.received?.let {
            MonoText(stringResource(R.string.local_sync_received_items, it.items).westernDigits(), wordsInset(), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted)
        }
        if (step.sent) {
            MonoText(stringResource(R.string.local_sync_sent), wordsInset(), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted)
        }
        MonoWindowButtons(listOf(MonoWindowButton(stringResource(R.string.common_done), vm::cancel, primary = true)))
    }
}

@Composable
private fun StepButtons(
    cancelLabel: String,
    onCancel: () -> Unit,
    confirmLabel: String,
    onConfirm: () -> Unit,
) {
    if (LocalPanelRows.current) {
        MonoWindowButtons(listOf(MonoWindowButton(confirmLabel, onConfirm, primary = true), MonoWindowButton(cancelLabel, onCancel)))
        return
    }
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.fillMaxWidth().padding(top = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
    ) {
        PillButton(cancelLabel, onClick = onCancel, primary = false)
        PillButton(confirmLabel, onClick = onConfirm, primary = true)
    }
}

@Composable
internal fun lastSyncedText(at: Long): String = if (at <= 0) {
    stringResource(R.string.settings_epg_sources_not_synced)
} else {
    stringResource(
        R.string.local_sync_last_synced,
        DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
    )
}

internal fun SyncFailure.messageRes(): Int = when (this) {
    SyncFailure.Unreachable -> R.string.local_sync_error_unreachable
    SyncFailure.NotAuthorized -> R.string.local_sync_error_unauthorized
    SyncFailure.BadPayload -> R.string.local_sync_error_bad_payload
    SyncFailure.Unknown -> R.string.local_sync_error_unknown
}

/** The words the backup sections are named by, everywhere in the app. */
internal fun BackupManager.Section.labelRes(): Int = when (this) {
    BackupManager.Section.SOURCES -> R.string.settings_backup_section_sources
    BackupManager.Section.CUSTOMIZE -> R.string.settings_backup_section_customize
    BackupManager.Section.FAVORITES -> R.string.settings_backup_section_favorites
    BackupManager.Section.HISTORY -> R.string.settings_backup_section_history
    BackupManager.Section.RESUME -> R.string.settings_backup_section_resume
    BackupManager.Section.MANUAL_REORDER -> R.string.settings_backup_section_reorder
    BackupManager.Section.SETTINGS -> R.string.settings_backup_section_settings
}

private fun portOf(address: String): Int =
    address.removePrefix("http://").substringAfter(':', String()).substringBefore('/').toIntOrNull() ?: CompanionLink.DEFAULT_PORT
