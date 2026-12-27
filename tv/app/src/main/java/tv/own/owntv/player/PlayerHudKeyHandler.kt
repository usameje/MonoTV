package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutPress
import tv.own.owntv.ui.components.LocalRemoteShortcuts
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

/**
 * Preview key handling, shortcut matching, and D-pad routing for [PlayerHud].
 * Split out of [PlayerHud] — behaviour unchanged; preserves the exact 7-stage key priority order.
 */

internal const val PLAYER_SHORTCUT_LONG_PRESS_MS = 600L

internal data class PlayerHudKeyInput(
    val key: Key,
    val type: KeyEventType,
    val keyCode: Int = android.view.KeyEvent.KEYCODE_UNKNOWN,
    val repeatCount: Int = 0,
    val eventTime: Long = 0L,
)

internal class PlayerHudKeyState {
    var shortcutKeyCode: Int = android.view.KeyEvent.KEYCODE_UNKNOWN
    var shortcutPressedAt: Long = 0L
    var consumeZapPeekBackUp: Boolean = false
    val okPress = PlayerOkPressTracker()
}

internal enum class HiddenSideKeyAction {
    SCRUB_BACK,
    SCRUB_FORWARD,
    SEEK_BACK,
    SEEK_FORWARD,
    CHANNEL_LIST,
    HISTORY_LIST,
    NONE,
}

internal fun playerShortcutBindingsFor(
    bindings: List<RemoteShortcutBinding>,
    keyCode: Int,
): List<RemoteShortcutBinding> = bindings.filter {
    it.keyCode == keyCode &&
        it.action != RemoteShortcutAction.PAGE_TOWARD_FIRST &&
        it.action != RemoteShortcutAction.PAGE_TOWARD_LAST &&
        it.action != RemoteShortcutAction.JUMP_TO_FIRST &&
        it.action != RemoteShortcutAction.JUMP_TO_LAST
}

internal fun resolvePlayerShortcut(
    keyBindings: List<RemoteShortcutBinding>,
    heldLong: Boolean,
): RemoteShortcutBinding? = if (heldLong) {
    keyBindings.firstOrNull { it.press == RemoteShortcutPress.LONG }
        ?: keyBindings.firstOrNull { it.press == RemoteShortcutPress.SHORT }
} else {
    keyBindings.firstOrNull { it.press == RemoteShortcutPress.SHORT }
}

internal fun resolveHiddenSideKey(
    key: Key,
    layoutDirection: LayoutDirection,
    controlsVisible: Boolean,
    hasError: Boolean,
    hasScrubLive: Boolean,
    liveLeftRightRewinds: Boolean,
    isLive: Boolean,
    duration: Long,
    hasChannelList: Boolean,
    hasHistoryList: Boolean,
): HiddenSideKeyAction {
    if (controlsVisible) return HiddenSideKeyAction.NONE
    // Left/Right with the controls hidden:
    // - On VOD (and on Live TV only when catch-up/timeshift seek on Left/Right is enabled),
    //   physical Left/Right perform a silent ±10s quick seek without waking the main HUD (left is
    //   always back in time in every locale, including RTL Arabic).
    // - On Live TV without catch-up seek enabled, logical Start/End keep their Channel List and
    //   History Browser shortcuts intact.
    if (!hasError && (key == Key.DirectionLeft || key == Key.DirectionRight) &&
        (if (hasScrubLive) liveLeftRightRewinds else !isLive && duration > 0L)
    ) {
        val back = key == Key.DirectionLeft
        return if (hasScrubLive) {
            if (back) HiddenSideKeyAction.SCRUB_BACK else HiddenSideKeyAction.SCRUB_FORWARD
        } else {
            if (back) HiddenSideKeyAction.SEEK_BACK else HiddenSideKeyAction.SEEK_FORWARD
        }
    }
    // The category list lives at logical Start; history lives at logical End.
    if (hasChannelList && key.horizontalDirection(layoutDirection) == HorizontalDirection.START) {
        return HiddenSideKeyAction.CHANNEL_LIST
    }
    if (hasHistoryList && key.horizontalDirection(layoutDirection) == HorizontalDirection.END) {
        return HiddenSideKeyAction.HISTORY_LIST
    }
    return HiddenSideKeyAction.NONE
}

internal fun isVodScrubBackwardKey(key: Key): Boolean =
    key == Key.MediaRewind || key == Key.MediaSkipBackward || key == Key.MediaStepBackward

internal fun isVodScrubForwardKey(key: Key): Boolean =
    key == Key.MediaFastForward || key == Key.MediaSkipForward || key == Key.MediaStepForward

internal fun handleActiveVodScrubKey(
    input: PlayerHudKeyInput,
    onStepVodScrub: (forward: Boolean, repeatCount: Int) -> Unit,
    onCommitVodScrub: () -> Unit,
    onCancelVodScrub: () -> Unit,
): Boolean = when {
    input.key == Key.Back || input.key == Key.Escape -> {
        if (input.type == KeyEventType.KeyDown) onCancelVodScrub()
        true
    }
    isVodScrubBackwardKey(input.key) -> {
        if (input.type == KeyEventType.KeyDown) onStepVodScrub(false, input.repeatCount)
        true
    }
    isVodScrubForwardKey(input.key) -> {
        if (input.type == KeyEventType.KeyDown) onStepVodScrub(true, input.repeatCount)
        true
    }
    input.key == Key.DirectionCenter || input.key == Key.Enter || input.key == Key.NumPadEnter ||
        input.key == Key.MediaPlayPause || input.key == Key.MediaPlay ||
        input.key == Key.DirectionUp || input.key == Key.DirectionDown ||
        input.key == Key.DirectionLeft || input.key == Key.DirectionRight -> {
        if (input.type == KeyEventType.KeyDown) onCommitVodScrub()
        true
    }
    else -> false
}

internal fun handlePlayerHudPreviewKey(
    input: PlayerHudKeyInput,
    keyState: PlayerHudKeyState,
    directTune: DirectTuneState,
    remoteShortcuts: RemoteShortcutEnvironment,
    remoteOptions: PlayerRemoteOptions,
    layoutDirection: LayoutDirection,
    controlsVisible: Boolean,
    inert: Boolean,
    dialog: HudDialog,
    showNextNotice: Boolean,
    showNextCard: Boolean,
    showSkipPill: Boolean,
    liveFailure: LiveFailure?,
    hasError: Boolean,
    isLive: Boolean,
    duration: Long,
    canZap: Boolean,
    hasDirectTune: Boolean,
    liveLeftRightRewinds: Boolean,
    onDismissNextNotice: () -> Unit,
    onZap: (Int) -> Unit,
    onOpenDialog: (HudDialog) -> Unit,
    onToggleInfo: () -> Unit,
    onControlsVisibleChange: (Boolean) -> Unit,
    onChannelFlash: () -> Unit,
    onOpenChannelList: (() -> Unit)?,
    onOpenHistoryList: (() -> Unit)?,
    onScrubLive: ((Int) -> Unit)?,
    onSeekVod: (back: Boolean) -> Unit,
    onFocusSeekOnShow: () -> Unit,
    onToastOk: (() -> Unit)?,
    onWake: () -> Unit,
    isScrubbingVod: Boolean = false,
    onStepVodScrub: (forward: Boolean, repeatCount: Int) -> Unit = { _, _ -> },
    onCommitVodScrub: () -> Unit = {},
    onCancelVodScrub: () -> Unit = {},
    zapPeekVisible: Boolean = false,
    onDismissZapPeek: () -> Unit = {},
): Boolean {
    val digitsActive = directTune.digitsActive
    val failureButton = liveFailure != null && liveFailure.button != FailureButton.NONE
    val dispatchPlayerShortcut: (RemoteShortcutAction) -> Unit = { action ->
        when (action) {
            RemoteShortcutAction.OPEN_SUBTITLE_CONTROLS -> { onControlsVisibleChange(true); onOpenDialog(HudDialog.SUBS) }
            RemoteShortcutAction.OPEN_AUDIO_CONTROLS -> { onControlsVisibleChange(true); onOpenDialog(HudDialog.AUDIO) }
            RemoteShortcutAction.OPEN_ASPECT_CONTROLS -> { onControlsVisibleChange(true); onOpenDialog(HudDialog.ZOOM) }
            RemoteShortcutAction.TOGGLE_PLAYBACK_INFO -> onToggleInfo()
            else -> remoteShortcuts.dispatch(action)
        }
    }

    // Active live-keyframe VOD scrubbing (entered via dedicated remote seek keys): dedicated seek
    // keys step continuously, OK/Enter/Play commits, and Back cancels cleanly back to the pre-scrub
    // position without exiting the player.
    if (isScrubbingVod && !inert && dialog == HudDialog.NONE) {
        if (handleActiveVodScrubKey(input, onStepVodScrub, onCommitVodScrub, onCancelVodScrub)) {
            return true
        }
    }
    // The 3-second "Next episode" notice at the end credits: any key stays on the credits.
    if (showNextNotice && !inert && dialog == HudDialog.NONE) {
        if (input.type == KeyEventType.KeyDown) onDismissNextNotice()
        return true
    }
    // ---- Direct-tune digit capture (before the existing KeyDown guard) ----
    // Number keys are consumed globally here, HUD visible or not: on a TV remote a digit press
    // during live playback can only mean "tune to this channel", and swallowing both KeyDown and
    // KeyUp keeps a half-typed number from leaking into whatever else is focused underneath.
    // onTuneToNumber is null outside fullscreen live (see ShellPlayerOverlay), so nothing else is affected.
    if (hasDirectTune && !inert && dialog == HudDialog.NONE) {
        if (directTune.onKeyEvent(input.key, input.type)) return true
    }
    // A dedicated TV channel key belongs to the channel player for the whole session. Handle it
    // before configurable browse shortcuts so an OSD button, an engine handoff, or a paging binding
    // cannot temporarily claim it. KeyUp is swallowed too, keeping the complete press inside the HUD.
    if (canZap && (input.key == Key.ChannelUp || input.key == Key.ChannelDown)) {
        if (input.type == KeyEventType.KeyDown) {
            onZap(zapDirection(up = input.key == Key.ChannelUp, remoteOptions))
        }
        return true
    }
    // Live TV D-pad Up/Down zap directly whenever the full HUD is not open (hidden OR zap peek),
    // matching CH+/CH- (including key repeats and KeyUp swallow) with zero full-HUD expansion.
    if (remoteOptions.dpadUpDown == PlayerDpadUpDownAction.ZAP &&
        (isLive || zapPeekVisible) && !controlsVisible && !inert && dialog == HudDialog.NONE &&
        !digitsActive && liveFailure == null &&
        (input.key == Key.DirectionUp || input.key == Key.DirectionDown)
    ) {
        if (canZap && input.type == KeyEventType.KeyDown) {
            onZap(zapDirection(up = input.key == Key.DirectionUp, remoteOptions))
        }
        return canZap || zapPeekVisible
    }
    // During a bottom-only Live TV zap peek, Back dismisses immediately without exiting the player,
    // and only OK expands the full bottom Live HUD.
    if (input.key == Key.Back || input.key == Key.Escape) {
        if (keyState.consumeZapPeekBackUp) {
            if (input.type == KeyEventType.KeyUp) {
                keyState.consumeZapPeekBackUp = false
                return true
            }
            if (input.type == KeyEventType.KeyDown && input.repeatCount > 0) return true
        }
        if (input.type == KeyEventType.KeyDown) {
            keyState.consumeZapPeekBackUp = false
            if (zapPeekVisible && !inert && dialog == HudDialog.NONE && !digitsActive && liveFailure == null) {
                keyState.consumeZapPeekBackUp = true
                onDismissZapPeek()
                return true
            }
        }
    }
    if (zapPeekVisible && !inert && dialog == HudDialog.NONE && !digitsActive && liveFailure == null &&
        isPlayerOkKey(input.key)
    ) {
        if (input.type == KeyEventType.KeyDown) onControlsVisibleChange(true)
        return true
    }
    // Configured player shortcuts run inside this original, stable preview handler. Direct
    // tune above has first priority, so number keys keep changing live channels fullscreen.
    if (remoteShortcuts.enabled && !inert && dialog == HudDialog.NONE && !digitsActive) {
        val keyCode = input.keyCode
        val keyBindings = playerShortcutBindingsFor(remoteShortcuts.bindings, keyCode)
        if (keyBindings.isNotEmpty()) {
            when (input.type) {
                KeyEventType.KeyDown -> {
                    if (keyState.shortcutKeyCode != keyCode) {
                        keyState.shortcutKeyCode = keyCode
                        keyState.shortcutPressedAt = input.eventTime
                    }
                    return true
                }
                KeyEventType.KeyUp -> if (keyState.shortcutKeyCode == keyCode) {
                    val heldLong = input.eventTime - keyState.shortcutPressedAt >= PLAYER_SHORTCUT_LONG_PRESS_MS
                    val binding = resolvePlayerShortcut(keyBindings, heldLong)
                    keyState.shortcutKeyCode = android.view.KeyEvent.KEYCODE_UNKNOWN
                    binding?.let { dispatchPlayerShortcut(it.action) }
                    return true
                }
            }
        }
    }
    // Player buttons: OK with the controls hidden. No plan (the default) leaves OK to the code below.
    if (isPlayerOkKey(input.key) && input.type != KeyEventType.Unknown) {
        val okPlan = if (controlsVisible || showNextCard || showSkipPill || inert || dialog != HudDialog.NONE || digitsActive || onToastOk != null || failureButton) null
            else playerOkPlan(remoteOptions, PlayerOkTargets(channelList = onOpenChannelList != null, guide = isLive, programmeInfo = isLive))
        val ok = keyState.okPress.onKey(input.type == KeyEventType.KeyDown, input.repeatCount, input.eventTime, okPlan)
        if (ok is PlayerOkResult.Fire) when (ok.outcome) {
            PlayerOkOutcome.SHOW_CONTROLS -> onControlsVisibleChange(liveFailure == null)
            PlayerOkOutcome.CHANNEL_LIST -> onOpenChannelList?.invoke()
            PlayerOkOutcome.GUIDE -> dispatchPlayerShortcut(RemoteShortcutAction.OPEN_GUIDE)
            PlayerOkOutcome.PROGRAMME_INFO -> onChannelFlash()
        }
        if (ok != PlayerOkResult.Pass) return true
    }
    // ---- Existing key handling (unchanged, but skip for digit KeyUp already consumed above) ----
    if (input.type != KeyEventType.KeyDown) return false
    return when {
        // Channel surfing: media prev/next always zap alongside the dedicated CH keys handled
        // above. D-pad Up/Down zap ONLY on live streams while the HUD is hidden (when it's visible,
        // Up/Down navigate the controls) —
        // this is the only way to change channels on remotes without CH keys (e.g. Fire TV).
        //
        // Direction is channel-number order, not list-position order: "up" (CH+, D-pad Up) is
        // the NEXT channel — further down an ascending list, delta +1 — matching the
        // de facto TV convention (Live Channels, YouTube TV, Pluto TV). CH and D-pad keys move together:
        // Swap channel up/down flips both (see zapDirection), never the media keys. Wrapping is
        // intended: CH-/Down from the first channel lands on the last, and vice versa.
        canZap && input.key == Key.MediaNext -> { onZap(1); true }
        canZap && input.key == Key.MediaPrevious -> { onZap(-1); true }
        !inert && dialog == HudDialog.NONE && !hasError && !isLive && duration > 0L &&
            (isVodScrubBackwardKey(input.key) || isVodScrubForwardKey(input.key)) -> {
            onStepVodScrub(isVodScrubForwardKey(input.key), input.repeatCount)
            onControlsVisibleChange(true)
            true
        }
        //
        // Player buttons can give D-pad Up/Down another job instead: Down shows the controls and
        // Up opens the recently watched channels (the controls when there is no such list), or
        // nothing at all. The CH keys above zap whatever the choice.
        (liveFailure != null || (!controlsVisible && isLive)) && (input.key == Key.DirectionUp || input.key == Key.DirectionDown) -> {
            val action = LiveFailurePolicy.upDown(input.key == Key.DirectionUp, remoteOptions, canZap, onOpenHistoryList != null)
            when (action) {
                UpDownAction.NEXT -> onZap(1)
                UpDownAction.PREVIOUS -> onZap(-1)
                UpDownAction.HISTORY -> onOpenHistoryList?.invoke()
                // A failure has no controls to show.
                UpDownAction.CONTROLS -> onControlsVisibleChange(liveFailure == null)
                UpDownAction.NOTHING, UpDownAction.PASS -> Unit
            }
            action != UpDownAction.PASS
        }
        liveFailure != null && (input.key == Key.DirectionLeft || input.key == Key.DirectionRight) -> {
            val direction = input.key.horizontalDirection(layoutDirection) ?: HorizontalDirection.START
            val action = LiveFailurePolicy.side(direction, liveFailure.button, onOpenChannelList != null, onOpenHistoryList != null)
            when (action) {
                SideAction.CHANNEL_LIST -> onOpenChannelList?.invoke()
                SideAction.HISTORY -> onOpenHistoryList?.invoke()
                SideAction.BUTTONS, SideAction.NOTHING -> Unit
            }
            action != SideAction.BUTTONS
        }
        else -> when (
            if (inert || dialog != HudDialog.NONE) {
                HiddenSideKeyAction.NONE
            } else {
                resolveHiddenSideKey(
                    key = input.key,
                    layoutDirection = layoutDirection,
                    controlsVisible = controlsVisible,
                    hasError = hasError,
                    hasScrubLive = onScrubLive != null,
                    liveLeftRightRewinds = liveLeftRightRewinds,
                    isLive = isLive,
                    duration = duration,
                    hasChannelList = onOpenChannelList != null,
                    hasHistoryList = onOpenHistoryList != null,
                )
            }
        ) {
            HiddenSideKeyAction.SCRUB_BACK -> {
                onScrubLive?.invoke(QUICK_SEEK_SECONDS)
                true
            }
            HiddenSideKeyAction.SCRUB_FORWARD -> {
                onScrubLive?.invoke(-QUICK_SEEK_SECONDS)
                true
            }
            HiddenSideKeyAction.SEEK_BACK -> {
                onSeekVod(true)
                true
            }
            HiddenSideKeyAction.SEEK_FORWARD -> {
                onSeekVod(false)
                true
            }
            HiddenSideKeyAction.CHANNEL_LIST -> { onOpenChannelList?.invoke(); true }
            HiddenSideKeyAction.HISTORY_LIST -> { onOpenHistoryList?.invoke(); true }
            HiddenSideKeyAction.NONE -> when {
                onToastOk != null && !controlsVisible && !failureButton &&
                    (input.key == Key.DirectionCenter || input.key == Key.Enter || input.key == Key.NumPadEnter) -> { onToastOk(); true }
                controlsVisible -> { onWake(); false }
                else -> false
            }
        }
    }
}

@Composable
internal fun Modifier.playerHudKeys(
    directTune: DirectTuneState,
    remoteOptions: PlayerRemoteOptions,
    layoutDirection: LayoutDirection,
    controlsVisible: Boolean,
    inert: Boolean,
    dialog: HudDialog,
    showNextNotice: Boolean,
    showNextCard: Boolean,
    showSkipPill: Boolean,
    liveFailure: LiveFailure?,
    hasError: Boolean,
    isLive: Boolean,
    duration: Long,
    canZap: Boolean,
    hasDirectTune: Boolean,
    liveLeftRightRewinds: Boolean,
    onDismissNextNotice: () -> Unit,
    onZap: (Int) -> Unit,
    onOpenDialog: (HudDialog) -> Unit,
    onToggleInfo: () -> Unit,
    onControlsVisibleChange: (Boolean) -> Unit,
    onChannelFlash: () -> Unit,
    onOpenChannelList: (() -> Unit)?,
    onOpenHistoryList: (() -> Unit)?,
    onScrubLive: ((Int) -> Unit)?,
    onSeekVod: (back: Boolean) -> Unit,
    onFocusSeekOnShow: () -> Unit,
    onToastOk: (() -> Unit)?,
    onWake: () -> Unit,
    isScrubbingVod: Boolean = false,
    onStepVodScrub: (forward: Boolean, repeatCount: Int) -> Unit = { _, _ -> },
    onCommitVodScrub: () -> Unit = {},
    onCancelVodScrub: () -> Unit = {},
    zapPeekVisible: Boolean = false,
    onDismissZapPeek: () -> Unit = {},
): Modifier {
    val remoteShortcuts = LocalRemoteShortcuts.current
    val keyState = remember { PlayerHudKeyState() }
    return onPreviewKeyEvent { e ->
        handlePlayerHudPreviewKey(
            input = PlayerHudKeyInput(
                key = e.key,
                type = e.type,
                keyCode = e.nativeKeyEvent.keyCode,
                repeatCount = e.nativeKeyEvent.repeatCount,
                eventTime = e.nativeKeyEvent.eventTime,
            ),
            keyState = keyState,
            directTune = directTune,
            remoteShortcuts = remoteShortcuts,
            remoteOptions = remoteOptions,
            layoutDirection = layoutDirection,
            controlsVisible = controlsVisible,
            inert = inert,
            dialog = dialog,
            showNextNotice = showNextNotice,
            showNextCard = showNextCard,
            showSkipPill = showSkipPill,
            liveFailure = liveFailure,
            hasError = hasError,
            isLive = isLive,
            duration = duration,
            canZap = canZap,
            hasDirectTune = hasDirectTune,
            liveLeftRightRewinds = liveLeftRightRewinds,
            onDismissNextNotice = onDismissNextNotice,
            onZap = onZap,
            onOpenDialog = onOpenDialog,
            onToggleInfo = onToggleInfo,
            onControlsVisibleChange = onControlsVisibleChange,
            onChannelFlash = onChannelFlash,
            onOpenChannelList = onOpenChannelList,
            onOpenHistoryList = onOpenHistoryList,
            onScrubLive = onScrubLive,
            onSeekVod = onSeekVod,
            onFocusSeekOnShow = onFocusSeekOnShow,
            onToastOk = onToastOk,
            onWake = onWake,
            isScrubbingVod = isScrubbingVod,
            onStepVodScrub = onStepVodScrub,
            onCommitVodScrub = onCommitVodScrub,
            onCancelVodScrub = onCancelVodScrub,
            zapPeekVisible = zapPeekVisible,
            onDismissZapPeek = onDismissZapPeek,
        )
    }
}
