package tv.own.owntv.features.settings

import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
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
import tv.own.owntv.features.settings.mono.MonoActionRow
import tv.own.owntv.features.settings.mono.MonoRowAction
import tv.own.owntv.features.settings.mono.MonoSyncActionTile
import tv.own.owntv.features.settings.mono.MonoSyncHostingCard
import tv.own.owntv.features.settings.mono.MonoToggle
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.components.trapVerticalFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.animationsOn

/**
 * More → Local sync. The television's half of swapping data with the phone over the home Wi-Fi.
 */
@Composable
fun LocalSyncScreen(
    modifier: Modifier = Modifier,
    onBack: (() -> Unit)? = null,
    entry: FocusRequester? = null,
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

    val ownFocus = remember { FocusRequester() }
    val firstFocus = entry ?: ownFocus
    val connectFocus = remember { FocusRequester() }
    var autoSyncFor by remember { mutableStateOf<PairedDevice?>(null) }
    val scrollState = rememberScrollState()
    if (entry == null) LaunchedEffect(Unit) { restoreAfterDialogClose(firstFocus, scrollState, 0) }
    val stepFocus = rememberDialogFocusRestore(
        anyDialogOpen = vm.step != null || autoSyncFor != null || autoSyncRequests.isNotEmpty(),
        scrollState = scrollState,
    )
    DisposableEffect(Unit) { onDispose { vm.stopHosting() } }
    BackHandler(enabled = vm.step != null || onBack != null) { if (vm.step != null) vm.cancel() else onBack?.invoke() }

    val listening = hosting as? CompanionServerState.Listening
    MonoShellTheme {
        LocalSyncMainContent(
            modifier = modifier, scrollState = scrollState, firstFocus = firstFocus, connectFocus = connectFocus,
            vm = vm, paired = paired, listening = listening, agreements = agreements, turnedOff = turnedOff,
            autoEvents = autoEvents, listenAlways = listenAlways, autoListening = autoListening,
            onToggleListenAlways = { autoSyncVm.setListenAlways(!listenAlways) },
            onSelectStepFocus = { stepFocus.value = it },
            onAutoSyncFor = { autoSyncFor = it },
        )
    }
    LocalSyncOverlays(vm, autoSyncFor, { autoSyncFor = null }, autoSyncRequests.firstOrNull())
}

@Composable
private fun LocalSyncMainContent(
    modifier: Modifier,
    scrollState: androidx.compose.foundation.ScrollState,
    firstFocus: FocusRequester,
    connectFocus: FocusRequester,
    vm: LocalSyncViewModel,
    paired: List<PairedDevice>,
    listening: CompanionServerState.Listening?,
    agreements: Map<String, AutoSyncAgreement>,
    turnedOff: Map<String, Long>,
    autoEvents: Map<String, AutoSyncEvent>,
    listenAlways: Boolean,
    autoListening: Boolean,
    onToggleListenAlways: () -> Unit,
    onSelectStepFocus: (FocusRequester) -> Unit,
    onAutoSyncFor: (PairedDevice) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(modifier = modifier.verticalScroll(scrollState).focusGroup().trapVerticalFocusExit()) {
        MonoText(stringResource(R.string.local_sync_title), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoText(stringResource(R.string.more_sync_description), style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = spacing.xs))
        LocalSyncActionTiles(firstFocus, connectFocus, listening != null, listenAlways, autoListening, {
            if (listening != null) vm.stopHosting() else vm.startHosting()
        }, { onSelectStepFocus(connectFocus); vm.beginPairing() }, onToggleListenAlways)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            PairedDevicesColumn(
                vm = vm, paired = paired, agreements = agreements, turnedOff = turnedOff, autoEvents = autoEvents,
                onSelectStepFocus = onSelectStepFocus, onAutoSyncFor = onAutoSyncFor, modifier = Modifier.weight(1f),
            )
            listening?.let {
                Box(Modifier.padding(top = spacing.lg)) {
                    MonoSyncHostingCard(
                        deviceName = vm.deviceName, hint = stringResource(R.string.local_sync_host_hint),
                        pin = it.pin, qr = it.qr, urls = it.urls,
                        qrDescription = stringResource(R.string.local_sync_qr_description),
                        width = HOSTING_CARD_WIDTH, qrSize = QR_SIZE,
                    )
                }
            }
        }
        Spacer(Modifier.height(spacing.xxl))
    }
}

@Composable
private fun LocalSyncActionTiles(
    firstFocus: FocusRequester,
    connectFocus: FocusRequester,
    isListening: Boolean,
    listenAlways: Boolean,
    autoListening: Boolean,
    onToggleHosting: () -> Unit,
    onBeginPairing: () -> Unit,
    onToggleListenAlways: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Row(Modifier.padding(top = spacing.lg).fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
        MonoSyncActionTile(
            icon = OwnTVIcon.PHONE, title = stringResource(R.string.local_sync_mode),
            body = stringResource(R.string.more_sync_mode_description), onClick = onToggleHosting,
            modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(firstFocus),
        ) { MonoToggle(isListening, onFocusSurface = false) }
        MonoSyncActionTile(
            icon = OwnTVIcon.SEARCH, title = stringResource(R.string.local_sync_connect),
            body = stringResource(R.string.local_sync_connect_description), onClick = onBeginPairing,
            modifier = Modifier.weight(1f).fillMaxHeight().focusRequester(connectFocus),
        ) { focused -> OwnTVIcon(OwnTVIcon.CHEVRON, if (focused) colors.onBackground else colors.onSurfaceMuted, Modifier.size(18.dp)) }
    }
    MonoSyncActionTile(
        icon = OwnTVIcon.CLOCK, title = stringResource(R.string.local_auto_sync_listen),
        body = listOfNotNull(
            stringResource(R.string.local_auto_sync_listen_description),
            if (autoListening) stringResource(R.string.local_auto_sync_listening) else null,
        ).joinToString("\n"),
        onClick = onToggleListenAlways, modifier = Modifier.padding(top = spacing.md).fillMaxWidth(),
    ) { MonoToggle(listenAlways, onFocusSurface = false) }
}

@Composable
private fun PairedDevicesColumn(
    vm: LocalSyncViewModel,
    paired: List<PairedDevice>,
    agreements: Map<String, AutoSyncAgreement>,
    turnedOff: Map<String, Long>,
    autoEvents: Map<String, AutoSyncEvent>,
    onSelectStepFocus: (FocusRequester) -> Unit,
    onAutoSyncFor: (PairedDevice) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val locale = LocalConfiguration.current.locales[0]
    Column(modifier) {
        if (paired.isNotEmpty()) {
            MonoText(
                stringResource(R.string.local_sync_paired_devices).uppercase(locale),
                style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.lg, bottom = spacing.sm),
            )
            val codes = shortCodes(paired)
            val sep = stringResource(R.string.content_epg_bits_separator)
            paired.forEach { device ->
                val rowFocus = remember(device.id) { FocusRequester() }
                MonoActionRow(
                    height = 68.dp, focus = rowFocus,
                    onClick = { onSelectStepFocus(rowFocus); vm.chooseDevice(device) },
                    leading = { focused ->
                        Box(Modifier.width(40.dp), contentAlignment = Alignment.Center) {
                            OwnTVIcon(OwnTVIcon.PHONE, if (focused) colors.onBackground else colors.onSurfaceMuted, Modifier.size(24.dp))
                        }
                    },
                    title = codes[device.id]?.let { stringResource(R.string.local_sync_device_with_code, device.name, it) } ?: device.name,
                    line = listOfNotNull(
                        device.address.takeIf { it.isNotBlank() },
                        lastSyncedText(device.lastSyncAt).takeUnless { device.lastSyncAt <= 0 && (agreements[device.id]?.lastSuccessAt ?: 0) > 0 },
                        autoSyncLine(device, agreements[device.id], turnedOff[device.id], autoEvents[device.id]),
                    ).joinToString(sep).westernDigits(),
                    actions = listOf(
                        MonoRowAction(stringResource(R.string.settings_sync_now), OwnTVIcon.REFRESH) { onSelectStepFocus(rowFocus); vm.chooseDevice(device) },
                        MonoRowAction(stringResource(R.string.local_auto_sync_title), OwnTVIcon.CLOCK) { onSelectStepFocus(rowFocus); onAutoSyncFor(device) },
                        MonoRowAction(stringResource(R.string.more_sync_unpair), OwnTVIcon.CLOSE) { vm.unpair(device) },
                    ),
                )
            }
        }
        if (vm.busy) BusyRow()
        vm.error?.let { failure ->
            MonoText(stringResource(failure.messageRes()), style = MonoThemeTokens.typography.meta, color = colors.error, modifier = Modifier.padding(top = spacing.md))
            PillButton(stringResource(R.string.settings_close), onClick = vm::dismissError, modifier = Modifier.padding(top = spacing.sm))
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
private fun BusyRow() {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = spacing.sm).background(colors.surface, MonoThemeTokens.shapes.card).padding(horizontal = spacing.lg, vertical = spacing.md),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        BusySpinner(Modifier.size(18.dp), colors.accent)
        MonoText(stringResource(R.string.local_sync_working), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun BusySpinner(modifier: Modifier, color: Color) {
    val angle = if (animationsOn) {
        rememberInfiniteTransition(label = "localSyncBusy").animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Restart),
            label = "localSyncBusyAngle",
        ).value
    } else 0f
    Canvas(modifier) {
        val stroke = size.minDimension * 0.14f
        val d = size.minDimension - stroke
        drawArc(color = color, startAngle = angle - 90f, sweepAngle = 270f, useCenter = false, topLeft = Offset((size.width - d) / 2f, (size.height - d) / 2f), size = Size(d, d), style = Stroke(stroke, cap = StrokeCap.Round))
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
