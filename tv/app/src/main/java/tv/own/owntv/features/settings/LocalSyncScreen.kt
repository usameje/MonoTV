package tv.own.owntv.features.settings

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.companion.CompanionController
import tv.own.owntv.core.companion.CompanionServerState
import tv.own.owntv.core.sync.local.AutoSyncAgreement
import tv.own.owntv.core.sync.local.AutoSyncEvent
import tv.own.owntv.core.sync.local.AutoSyncOutcome
import tv.own.owntv.core.sync.local.PairedDevice
import tv.own.owntv.core.sync.local.shortCodes
import tv.own.owntv.features.settings.mono.MonoSyncHostingCard
import tv.own.owntv.features.settings.page.SettingsActions
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.shared.format.westernDigits
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.key
import androidx.compose.runtime.withFrameNanos

/**
 * Settings → App → Local sync. The television's half of swapping data with the phone over the home Wi-Fi.
 */
@Composable
fun LocalSyncScreen(
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
) {
    val vm: LocalSyncViewModel = koinViewModel()
    val autoSyncVm: LocalAutoSyncViewModel = koinViewModel()
    val paired by vm.paired.collectAsStateWithLifecycle()
    val hosting by vm.hosting.collectAsStateWithLifecycle()
    val agreements by autoSyncVm.agreements.collectAsStateWithLifecycle()
    val turnedOff by autoSyncVm.turnedOff.collectAsStateWithLifecycle()
    val autoEvents by autoSyncVm.events.collectAsStateWithLifecycle()
    val listenAlways by autoSyncVm.listenAlways.collectAsStateWithLifecycle()
    val autoListening by autoSyncVm.listening.collectAsStateWithLifecycle()
    val autoSyncRequests by vm.autoSyncRequests.collectAsStateWithLifecycle()

    val firstFocus = remember { FocusRequester() }
    val connectFocus = remember { FocusRequester() }
    var autoSyncFor by remember { mutableStateOf<PairedDevice?>(null) }
    var actionsFor by remember { mutableStateOf<PairedDevice?>(null) }
    var openedId by remember { mutableStateOf<String?>(null) }
    val scrollState = rememberScrollState()
    LaunchedEffect(Unit) { restoreAfterDialogClose(firstFocus, scrollState, 0) }
    val anyDialogOpen = vm.step != null || autoSyncFor != null || actionsFor != null || autoSyncRequests.isNotEmpty()
    val stepFocus = rememberDialogFocusRestore(anyDialogOpen, scrollState)
    UnpairFocusGuard(paired, openedId, anyDialogOpen, stepFocus, firstFocus) { openedId = null }
    DisposableEffect(Unit) { onDispose { vm.stopHosting() } }
    BackHandler { if (vm.step != null) vm.cancel() else onBack() }

    val listening = hosting as? CompanionServerState.Listening
    StageFullPage(
        parents = emptyList(), title = stringResource(R.string.local_sync_title), count = "", onBack = onBack, modifier = modifier,
        scroll = scrollState, handleBack = false,
        panelTop = listening?.let { { HostingCard(vm.deviceName, it) } },
    ) {
        LocalSyncRows(
            firstFocus, connectFocus, listening != null, listenAlways, autoListening,
            onToggleHosting = { if (listening != null) vm.stopHosting() else vm.startHosting() },
            onBeginPairing = { stepFocus.value = connectFocus; vm.beginPairing() },
            onToggleListenAlways = { autoSyncVm.setListenAlways(!listenAlways) },
        )
        LocalSyncMessages(vm, firstFocus)
        PairedDevices(paired, agreements, turnedOff, autoEvents) { device, row -> openedId = device.id; stepFocus.value = row; actionsFor = device }
    }
    actionsFor?.let { device ->
        SettingsActions(
            OwnTVIcon.PHONE, device.name, null,
            listOf(
                StageAction(OwnTVIcon.REFRESH, stringResource(R.string.settings_sync_now), { vm.chooseDevice(device) }),
                StageAction(OwnTVIcon.CLOCK, stringResource(R.string.local_auto_sync_title), { autoSyncFor = device }),
                StageAction(OwnTVIcon.CLOSE, stringResource(R.string.more_sync_unpair), { openedId = null; stepFocus.value = firstFocus; vm.unpair(device) }, danger = true),
            ),
            onClose = { actionsFor = null },
        )
    }
    LocalSyncOverlays(vm, autoSyncFor, { autoSyncFor = null }, autoSyncRequests.firstOrNull())
}

/** If a paired device is unpaired after its row opened a panel or sync step, put focus back on the first row. */
@Composable
private fun UnpairFocusGuard(
    paired: List<PairedDevice>,
    openedId: String?,
    anyDialogOpen: Boolean,
    stepFocus: MutableState<FocusRequester?>,
    fallback: FocusRequester,
    onCleared: () -> Unit,
) {
    LaunchedEffect(paired) {
        if (openedId != null && paired.none { it.id == openedId }) {
            onCleared()
            if (anyDialogOpen) stepFocus.value = fallback
            else restoreAfterDialogClose(fallback)
        }
    }
}

/** The PIN and the picture the phone scans, beside the list as long as this TV can be found. */
@Composable
private fun HostingCard(deviceName: String, listening: CompanionServerState.Listening) = MonoSyncHostingCard(
    deviceName = deviceName, hint = stringResource(R.string.local_sync_host_hint),
    pin = listening.pin, qr = listening.qr, urls = listening.urls,
    qrDescription = stringResource(R.string.local_sync_qr_description),
    width = HOSTING_CARD_WIDTH, qrSize = QR_SIZE,
)

@Composable
private fun LocalSyncRows(
    firstFocus: FocusRequester,
    connectFocus: FocusRequester,
    isListening: Boolean,
    listenAlways: Boolean,
    autoListening: Boolean,
    onToggleHosting: () -> Unit,
    onBeginPairing: () -> Unit,
    onToggleListenAlways: () -> Unit,
) {
    val mode = stringResource(R.string.local_sync_mode)
    val connect = stringResource(R.string.local_sync_connect_device)
    val always = stringResource(R.string.local_auto_sync_listen)
    StageSettingRow(
        OwnTVIcon.PHONE, mode, null, SettingValue.Switch(isListening), onToggleHosting, Modifier.focusRequester(firstFocus),
        help = SettingHelp(mode, stringResource(R.string.more_sync_mode_description)),
    )
    StageSettingRow(
        OwnTVIcon.SEARCH, connect, null, SettingValue.Opens(null), onBeginPairing, Modifier.focusRequester(connectFocus),
        help = SettingHelp(connect, stringResource(R.string.local_sync_connect_description)),
    )
    StageSettingRow(
        OwnTVIcon.CLOCK, always, null, SettingValue.Switch(listenAlways), onToggleListenAlways,
        help = SettingHelp(
            always,
            listOfNotNull(
                stringResource(R.string.local_auto_sync_listen_description),
                if (autoListening) stringResource(R.string.local_auto_sync_listening) else null,
            ).joinToString("\n\n"),
        ),
    )
}

@Composable
private fun LocalSyncMessages(vm: LocalSyncViewModel, firstFocus: FocusRequester) {
    var dismissed by remember { mutableStateOf(false) }
    // Close goes away with the error; the focus goes back to the first row.
    LaunchedEffect(dismissed) {
        if (dismissed) {
            withFrameNanos { }
            runCatching { firstFocus.requestFocus() }
            dismissed = false
        }
    }
    if (vm.busy) StageSettingsNote(stringResource(R.string.local_sync_working), null)
    vm.error?.let { failure ->
        StageSettingsNote(stringResource(failure.messageRes()), null)
        StageSettingRow(OwnTVIcon.CLOSE, stringResource(R.string.settings_close), null, null, { dismissed = true; vm.dismissError() })
    }
}

/** The devices this one knows; OK opens what can be done with one. */
@Composable
private fun PairedDevices(
    paired: List<PairedDevice>,
    agreements: Map<String, AutoSyncAgreement>,
    turnedOff: Map<String, Long>,
    autoEvents: Map<String, AutoSyncEvent>,
    onOpen: (PairedDevice, FocusRequester) -> Unit,
) {
    if (paired.isEmpty()) return
    StageSettingsHeading(stringResource(R.string.local_sync_paired_devices), null)
    val codes = shortCodes(paired)
    val sep = stringResource(R.string.content_epg_bits_separator)
    paired.forEach { device ->
        key(device.id) {
            val rowFocus = remember { FocusRequester() }
            val name = codes[device.id]?.let { stringResource(R.string.local_sync_device_with_code, device.name, it) } ?: device.name
            val synced = lastSyncedText(device.lastSyncAt).takeUnless { device.lastSyncAt <= 0 && (agreements[device.id]?.lastSuccessAt ?: 0) > 0 }
            val auto = autoSyncLine(device, agreements[device.id], turnedOff[device.id], autoEvents[device.id])
            StageSettingRow(
                OwnTVIcon.PHONE, name, listOfNotNull(synced, auto).joinToString(sep), SettingValue.Opens(null), { onOpen(device, rowFocus) },
                Modifier.focusRequester(rowFocus),
                help = SettingHelp(name, listOfNotNull(synced, auto, device.address.takeIf { it.isNotBlank() }).joinToString("\n").westernDigits()),
            )
        }
    }
}

@Composable
private fun LocalSyncOverlays(
    vm: LocalSyncViewModel,
    autoSyncFor: PairedDevice?,
    onDismissAutoSync: () -> Unit,
    autoSyncRequest: CompanionController.AutoSyncRequest?,
) {
    when (val step = vm.step) {
        null -> Unit
        is LocalSyncViewModel.Step.FindDevice -> LocalSyncStepPopup(vm::cancel) { FindDeviceBlock(vm) }
        is LocalSyncViewModel.Step.EnterPin -> LocalSyncStepPopup(vm::cancel) { PinBlock(vm) }
        is LocalSyncViewModel.Step.ChooseDirection -> LocalSyncStepPopup(vm::cancel) { DirectionBlock(vm, step) }
        is LocalSyncViewModel.Step.ChooseSections -> LocalSyncStepPopup(vm::cancel) { SectionsBlock(vm, step) }
        is LocalSyncViewModel.Step.Confirm -> LocalSyncStepPopup(vm::cancel) { ConfirmBlock(vm, step) }
        is LocalSyncViewModel.Step.Result -> LocalSyncStepPopup(vm::cancel) { ResultBlock(vm, step) }
    }
    autoSyncFor?.let { device -> LocalAutoSyncSheet(device, onDismiss = onDismissAutoSync) }
    autoSyncRequest?.let { request ->
        MonoConfirmDialog(
            icon = OwnTVIcon.PHONE,
            title = stringResource(R.string.local_auto_sync_accept_title),
            body = stringResource(R.string.local_auto_sync_accept_body, request.deviceName),
            confirmLabel = stringResource(R.string.local_auto_sync_accept),
            onConfirm = { vm.answerAutoSync(request.id, accepted = true) },
            cancelLabel = stringResource(R.string.local_auto_sync_decline),
            onCancel = { vm.answerAutoSync(request.id, accepted = false) },
            focusCancel = true,
        )
    }
}

@Composable
private fun autoSyncLine(
    device: PairedDevice,
    agreement: AutoSyncAgreement?,
    turnedOffAt: Long?,
    event: AutoSyncEvent?,
): String? = when {
    agreement == null -> turnedOffAt?.let { stringResource(R.string.local_auto_sync_turned_off, device.name) }
    agreement.failures > 0 || event?.outcome == AutoSyncOutcome.UNREACHABLE ->
        stringResource(R.string.local_auto_sync_unreachable, device.name)
    agreement.lastSuccessAt > 0 -> stringResource(
        R.string.local_auto_sync_last_run,
        DateUtils.getRelativeTimeSpanString(agreement.lastSuccessAt, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString(),
    )
    else -> stringResource(R.string.local_auto_sync_title) + stringResource(R.string.content_epg_bits_separator) + stringResource(agreement.timing.labelRes())
}

private val HOSTING_CARD_WIDTH = 250.dp
private val QR_SIZE = 188.dp
