package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.backup.BackupManager
import tv.own.owntv.core.sync.local.AutoSyncAgreement
import tv.own.owntv.core.sync.local.LocalAutoSyncTiming
import tv.own.owntv.core.sync.local.PairedDevice
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider

/**
 * One paired device's auto-sync: the switch, what this device lets travel, whose profiles, how often.
 *
 * Turning the switch on asks the other device (its Local sync page open), whose screen shows the
 * question; this side's terms are written only on its yes, with the choices below as they are then —
 * so they can be set first. Turning it off is local and immediate, and the other device is told.
 * Once on, the choices are a draft until Save.
 */
@Composable
fun LocalAutoSyncSheet(device: PairedDevice, onDismiss: () -> Unit) {
    val vm: LocalAutoSyncViewModel = koinViewModel()
    val agreements by vm.agreements.collectAsStateWithLifecycle()
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val enableState by vm.enableState.collectAsStateWithLifecycle()
    val agreement = agreements[device.id]
    val enabled = agreement != null
    var timing by remember(device.id) { mutableStateOf<LocalAutoSyncTiming?>(null) }
    var sections by remember(device.id) { mutableStateOf<Set<BackupManager.Section>?>(null) }
    val asking = enableState is LocalAutoSyncViewModel.EnableState.Asking

    val chosenTiming = timing ?: agreement?.timing ?: LocalAutoSyncTiming.DEFAULT
    val chosenSections = sections ?: agreement?.sections ?: AutoSyncAgreement.DEFAULT_SECTIONS
    val choicesValid = chosenSections.isNotEmpty()

    val first = remember { FocusRequester() }
    val dismiss = {
        vm.cancelEnable()
        onDismiss()
    }

    MonoActionPanel(
        icon = OwnTVIcon.PHONE,
        title = device.name,
        line = stringResource(R.string.local_auto_sync_for_device, device.name),
        onDismiss = dismiss,
        first = first,
        buttons = listOf(
            MonoWindowButton(
                stringResource(R.string.common_save),
                onClick = {
                    vm.save(device.id, chosenSections, chosenTiming)
                    onDismiss()
                },
                enabled = enabled && !asking && choicesValid,
            ),
        ),
        focusKey = asking,
    ) {
        MonoSwitchRow(
            text = stringResource(R.string.local_auto_sync_enable),
            subtitle = when {
                asking -> stringResource(R.string.local_auto_sync_waiting, device.name)
                enabled -> null
                else -> stringResource(R.string.local_auto_sync_enable_hint)
            },
            on = enabled,
            onToggle = {
                if (enabled) vm.disable(device.id) else vm.enable(device, chosenSections, chosenTiming)
            },
            enabled = !asking && (enabled || choicesValid),
            modifier = Modifier.focusRequester(first),
        )
        when (val state = enableState) {
            is LocalAutoSyncViewModel.EnableState.Declined -> MonoPanelNote(stringResource(R.string.local_auto_sync_declined, state.deviceName), error = true)
            is LocalAutoSyncViewModel.EnableState.Failed -> MonoPanelNote(stringResource(state.reason.messageRes()), error = true)
            else -> Unit
        }
        // Which profiles this is between: fixed when it was set up, whatever is on screen later.
        val activeId by vm.activeProfileId.collectAsStateWithLifecycle()
        val hereName = profiles.firstOrNull { it.id == (agreement?.localProfileId ?: activeId) }?.name.orEmpty()
        MonoPanelNote(
            if (agreement != null) stringResource(R.string.local_auto_sync_profiles, hereName, agreement.theirProfileName)
            else stringResource(R.string.local_auto_sync_profile_hint, hereName, device.name),
        )
        agreement?.theirSections?.takeIf { it.isNotEmpty() }?.let { theirs ->
            MonoPanelNote(
                stringResource(
                    R.string.local_auto_sync_their_sections,
                    device.name,
                    BackupManager.Section.entries.filter { it in theirs }.map { stringResource(it.labelRes()) }
                        .joinToString(stringResource(R.string.content_epg_bits_separator)),
                ),
            )
        }
        MonoSidePanelDivider()
        MonoSidePanelSection(stringResource(R.string.local_auto_sync_what_to_sync))
        BackupManager.Section.entries.forEach { section ->
            MonoSwitchRow(
                text = stringResource(section.labelRes()),
                on = section in chosenSections,
                onToggle = { sections = if (section in chosenSections) chosenSections - section else chosenSections + section },
                enabled = !asking,
            )
        }
        MonoSidePanelDivider()
        MonoSidePanelSection(stringResource(R.string.local_auto_sync_when))
        LocalAutoSyncTiming.entries.forEach { option ->
            MonoSidePanelItem(
                text = stringResource(option.labelRes()),
                onClick = { timing = option },
                enabled = !asking,
                checked = option == chosenTiming,
            )
        }
        MonoPanelNote(stringResource(R.string.local_auto_sync_note))
    }
}

/** The words on the "How often" rows and on the paired device's row. */
internal fun LocalAutoSyncTiming.labelRes(): Int = when (this) {
    LocalAutoSyncTiming.IMMEDIATELY -> R.string.local_auto_sync_timing_immediately
    LocalAutoSyncTiming.HOURS_6 -> R.string.settings_epg_refresh_6h
    LocalAutoSyncTiming.HOURS_24 -> R.string.local_auto_sync_timing_daily
    LocalAutoSyncTiming.DAYS_7 -> R.string.local_auto_sync_timing_weekly
}
