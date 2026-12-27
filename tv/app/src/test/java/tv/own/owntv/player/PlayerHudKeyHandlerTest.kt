package tv.own.owntv.player

import android.view.KeyEvent
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.core.settings.RemoteShortcutAction
import tv.own.owntv.core.settings.RemoteShortcutBinding
import tv.own.owntv.core.settings.RemoteShortcutPress
import tv.own.owntv.ui.components.RemoteShortcutEnvironment

class PlayerHudKeyHandlerTest {

    @Test
    fun playerShortcutBindingsFor_filtersOutPagingActions() {
        val bindings = listOf(
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_FIRST),
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_LAST),
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.SHORT, RemoteShortcutAction.PAGE_TOWARD_LAST),
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.LONG, RemoteShortcutAction.JUMP_TO_FIRST),
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_RED, RemoteShortcutPress.SHORT, RemoteShortcutAction.OPEN_GUIDE),
            RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_BLUE, RemoteShortcutPress.SHORT, RemoteShortcutAction.TOGGLE_PLAYBACK_INFO),
        )
        val filtered = playerShortcutBindingsFor(bindings, KeyEvent.KEYCODE_PROG_RED)
        assertEquals(1, filtered.size)
        assertEquals(RemoteShortcutAction.OPEN_GUIDE, filtered.single().action)
    }

    @Test
    fun resolvePlayerShortcut_shortVsLongWithFallbackToShort() {
        val shortOnly = listOf(
            RemoteShortcutBinding(KeyEvent.KEYCODE_INFO, RemoteShortcutPress.SHORT, RemoteShortcutAction.TOGGLE_PLAYBACK_INFO),
        )
        assertEquals(RemoteShortcutAction.TOGGLE_PLAYBACK_INFO, resolvePlayerShortcut(shortOnly, heldLong = false)?.action)
        assertEquals(RemoteShortcutAction.TOGGLE_PLAYBACK_INFO, resolvePlayerShortcut(shortOnly, heldLong = true)?.action)

        val longOnly = listOf(
            RemoteShortcutBinding(KeyEvent.KEYCODE_INFO, RemoteShortcutPress.LONG, RemoteShortcutAction.OPEN_AUDIO_CONTROLS),
        )
        assertNull(resolvePlayerShortcut(longOnly, heldLong = false))
        assertEquals(RemoteShortcutAction.OPEN_AUDIO_CONTROLS, resolvePlayerShortcut(longOnly, heldLong = true)?.action)

        val both = shortOnly + longOnly
        assertEquals(RemoteShortcutAction.TOGGLE_PLAYBACK_INFO, resolvePlayerShortcut(both, heldLong = false)?.action)
        assertEquals(RemoteShortcutAction.OPEN_AUDIO_CONTROLS, resolvePlayerShortcut(both, heldLong = true)?.action)
    }

    @Test
    fun directTuneTakesPrecedenceOverConfiguredShortcuts() {
        val directTune = DirectTuneState()
        val dispatched = mutableListOf<RemoteShortcutAction>()
        val shortcuts = RemoteShortcutEnvironment(
            enabled = true,
            bindings = listOf(
                RemoteShortcutBinding(KeyEvent.KEYCODE_7, RemoteShortcutPress.SHORT, RemoteShortcutAction.OPEN_GUIDE),
            ),
            dispatch = { dispatched += it },
        )
        val keyState = PlayerHudKeyState()

        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.Seven, KeyEventType.KeyDown, keyCode = KeyEvent.KEYCODE_7, eventTime = 100L),
                keyState = keyState,
                directTune = directTune,
                remoteShortcuts = shortcuts,
                hasDirectTune = true,
            ),
        )
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.Seven, KeyEventType.KeyUp, keyCode = KeyEvent.KEYCODE_7, eventTime = 150L),
                keyState = keyState,
                directTune = directTune,
                remoteShortcuts = shortcuts,
                hasDirectTune = true,
            ),
        )
        assertEquals("7", directTune.digitBuffer)
        assertTrue(dispatched.isEmpty())
    }

    @Test
    fun channelUpDownConsumesKeyDownAndKeyUpBeforeShortcuts() {
        val zaps = mutableListOf<Int>()
        val dispatched = mutableListOf<RemoteShortcutAction>()
        val shortcuts = RemoteShortcutEnvironment(
            enabled = true,
            bindings = listOf(
                RemoteShortcutBinding(KeyEvent.KEYCODE_CHANNEL_UP, RemoteShortcutPress.SHORT, RemoteShortcutAction.OPEN_GUIDE),
            ),
            dispatch = { dispatched += it },
        )
        val keyState = PlayerHudKeyState()

        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.ChannelUp, KeyEventType.KeyDown, keyCode = KeyEvent.KEYCODE_CHANNEL_UP, eventTime = 100L),
                keyState = keyState,
                remoteShortcuts = shortcuts,
                canZap = true,
                onZap = { zaps += it },
            ),
        )
        // KeyUp is also consumed and does not zap twice or fire the shortcut.
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.ChannelUp, KeyEventType.KeyUp, keyCode = KeyEvent.KEYCODE_CHANNEL_UP, eventTime = 150L),
                keyState = keyState,
                remoteShortcuts = shortcuts,
                canZap = true,
                onZap = { zaps += it },
            ),
        )
        assertEquals(listOf(1), zaps)
        assertTrue(dispatched.isEmpty())
    }

    @Test
    fun rtlAndLtrMapLogicalStartAndEndToChannelListAndHistoryList() {
        assertEquals(
            HiddenSideKeyAction.CHANNEL_LIST,
            resolveHiddenSideKey(
                key = Key.DirectionLeft,
                layoutDirection = LayoutDirection.Ltr,
                controlsVisible = false,
                hasError = false,
                hasScrubLive = false,
                liveLeftRightRewinds = false,
                isLive = true,
                duration = 0L,
                hasChannelList = true,
                hasHistoryList = true,
            ),
        )
        assertEquals(
            HiddenSideKeyAction.HISTORY_LIST,
            resolveHiddenSideKey(
                key = Key.DirectionRight,
                layoutDirection = LayoutDirection.Ltr,
                controlsVisible = false,
                hasError = false,
                hasScrubLive = false,
                liveLeftRightRewinds = false,
                isLive = true,
                duration = 0L,
                hasChannelList = true,
                hasHistoryList = true,
            ),
        )
        // In RTL (Arabic), physical Right is logical START (channel list) and physical Left is logical END (history).
        assertEquals(
            HiddenSideKeyAction.CHANNEL_LIST,
            resolveHiddenSideKey(
                key = Key.DirectionRight,
                layoutDirection = LayoutDirection.Rtl,
                controlsVisible = false,
                hasError = false,
                hasScrubLive = false,
                liveLeftRightRewinds = false,
                isLive = true,
                duration = 0L,
                hasChannelList = true,
                hasHistoryList = true,
            ),
        )
        assertEquals(
            HiddenSideKeyAction.HISTORY_LIST,
            resolveHiddenSideKey(
                key = Key.DirectionLeft,
                layoutDirection = LayoutDirection.Rtl,
                controlsVisible = false,
                hasError = false,
                hasScrubLive = false,
                liveLeftRightRewinds = false,
                isLive = true,
                duration = 0L,
                hasChannelList = true,
                hasHistoryList = true,
            ),
        )
    }

    @Test
    fun physicalLeftRightAlwaysRewindOrSeekInBothLtrAndRtl() {
        for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            // Catch-up channel with liveLeftRightRewinds = true: physical Left = back, physical Right = forward.
            assertEquals(
                HiddenSideKeyAction.SCRUB_BACK,
                resolveHiddenSideKey(
                    key = Key.DirectionLeft,
                    layoutDirection = dir,
                    controlsVisible = false,
                    hasError = false,
                    hasScrubLive = true,
                    liveLeftRightRewinds = true,
                    isLive = true,
                    duration = 0L,
                    hasChannelList = true,
                    hasHistoryList = true,
                ),
            )
            assertEquals(
                HiddenSideKeyAction.SCRUB_FORWARD,
                resolveHiddenSideKey(
                    key = Key.DirectionRight,
                    layoutDirection = dir,
                    controlsVisible = false,
                    hasError = false,
                    hasScrubLive = true,
                    liveLeftRightRewinds = true,
                    isLive = true,
                    duration = 0L,
                    hasChannelList = true,
                    hasHistoryList = true,
                ),
            )
            // Rewound catch-up channel (isLive = false, duration > 0, hasScrubLive = true) with setting OFF:
            // must NOT fall into VOD seek — opens the lists instead.
            val expectedList = if (dir == LayoutDirection.Ltr) HiddenSideKeyAction.CHANNEL_LIST else HiddenSideKeyAction.HISTORY_LIST
            assertEquals(
                expectedList,
                resolveHiddenSideKey(
                    key = Key.DirectionLeft,
                    layoutDirection = dir,
                    controlsVisible = false,
                    hasError = false,
                    hasScrubLive = true,
                    liveLeftRightRewinds = false,
                    isLive = false,
                    duration = 60_000L,
                    hasChannelList = true,
                    hasHistoryList = true,
                ),
            )
            // Plain VOD (hasScrubLive = false, !isLive, duration > 0): physical Left = seek back, Right = seek forward.
            assertEquals(
                HiddenSideKeyAction.SEEK_BACK,
                resolveHiddenSideKey(
                    key = Key.DirectionLeft,
                    layoutDirection = dir,
                    controlsVisible = false,
                    hasError = false,
                    hasScrubLive = false,
                    liveLeftRightRewinds = false,
                    isLive = false,
                    duration = 60_000L,
                    hasChannelList = false,
                    hasHistoryList = false,
                ),
            )
            assertEquals(
                HiddenSideKeyAction.SEEK_FORWARD,
                resolveHiddenSideKey(
                    key = Key.DirectionRight,
                    layoutDirection = dir,
                    controlsVisible = false,
                    hasError = false,
                    hasScrubLive = false,
                    liveLeftRightRewinds = false,
                    isLive = false,
                    duration = 60_000L,
                    hasChannelList = false,
                    hasHistoryList = false,
                ),
            )
        }
    }

    @Test
    fun hiddenVodPhysicalLeftRightSeeksSilentlyWithoutWakingHudInLtrAndRtl() {
        for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            val seeks = mutableListOf<Boolean>()
            val scrubSteps = mutableListOf<Boolean>()
            val hudWakeCalls = mutableListOf<Boolean>()
            var focusSeekCalls = 0

            assertTrue(
                dispatchPreviewKey(
                    input = PlayerHudKeyInput(Key.DirectionLeft, KeyEventType.KeyDown),
                    layoutDirection = dir,
                    controlsVisible = false,
                    isLive = false,
                    duration = 120_000L,
                    onControlsVisibleChange = { hudWakeCalls += it },
                    onSeekVod = { seeks += it },
                    onFocusSeekOnShow = { focusSeekCalls++ },
                    onStepVodScrub = { fwd, _ -> scrubSteps += fwd },
                ),
            )
            assertTrue(
                dispatchPreviewKey(
                    input = PlayerHudKeyInput(Key.DirectionRight, KeyEventType.KeyDown),
                    layoutDirection = dir,
                    controlsVisible = false,
                    isLive = false,
                    duration = 120_000L,
                    onControlsVisibleChange = { hudWakeCalls += it },
                    onSeekVod = { seeks += it },
                    onFocusSeekOnShow = { focusSeekCalls++ },
                    onStepVodScrub = { fwd, _ -> scrubSteps += fwd },
                ),
            )
            assertEquals("Physical Left then Right should seek back then forward ($dir)", listOf(true, false), seeks)
            assertTrue("Silent VOD quick seek must NOT enter VodScrubState ($dir)", scrubSteps.isEmpty())
            assertTrue("Silent VOD quick seek must NOT wake the main HUD ($dir)", hudWakeCalls.isEmpty())
            assertEquals("Silent VOD quick seek must NOT focus seek bar ($dir)", 0, focusSeekCalls)
        }
    }

    @Test
    fun dedicatedSeekKeysEnterVodScrubFromHiddenAndVisibleHudWhileVisibleDpadStaysNavigation() {
        val backKeys = listOf(Key.MediaRewind, Key.MediaSkipBackward, Key.MediaStepBackward)
        val fwdKeys = listOf(Key.MediaFastForward, Key.MediaSkipForward, Key.MediaStepForward)

        for (visible in listOf(false, true)) {
            val steps = mutableListOf<Boolean>()
            val quickSeeks = mutableListOf<Boolean>()
            val hudWakeCalls = mutableListOf<Boolean>()

            for (key in backKeys + fwdKeys) {
                assertTrue(
                    dispatchPreviewKey(
                        input = PlayerHudKeyInput(key, KeyEventType.KeyDown),
                        controlsVisible = visible,
                        isLive = false,
                        duration = 120_000L,
                        onControlsVisibleChange = { hudWakeCalls += it },
                        onSeekVod = { quickSeeks += it },
                        onStepVodScrub = { fwd, _ -> steps += fwd },
                    ),
                )
            }
            assertEquals(listOf(false, false, false, true, true, true), steps)
            assertTrue(quickSeeks.isEmpty())
            assertEquals(List(6) { true }, hudWakeCalls)
        }

        // Visible-HUD D-pad Left/Right must pass through to normal D-pad navigation, never VodScrubState.
        val scrubSteps = mutableListOf<Boolean>()
        var wakeCount = 0
        assertFalse(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionLeft, KeyEventType.KeyDown),
                controlsVisible = true,
                isLive = false,
                duration = 120_000L,
                onWake = { wakeCount++ },
                onStepVodScrub = { fwd, _ -> scrubSteps += fwd },
            ),
        )
        assertFalse(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionRight, KeyEventType.KeyDown),
                controlsVisible = true,
                isLive = false,
                duration = 120_000L,
                onWake = { wakeCount++ },
                onStepVodScrub = { fwd, _ -> scrubSteps += fwd },
            ),
        )
        assertTrue(scrubSteps.isEmpty())
        assertEquals(2, wakeCount)
    }

    @Test
    fun hiddenLiveCatchupLeftRightSeeksSilentlyWhileStandardLiveKeepsListShortcuts() {
        val scrubs = mutableListOf<Int>()
        val hudWakeCalls = mutableListOf<Boolean>()
        var channelListOpens = 0
        var historyOpens = 0

        // Live TV with catch-up seek enabled: physical Left/Right seek ±10s silently without waking HUD.
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionLeft, KeyEventType.KeyDown),
                controlsVisible = false,
                isLive = true,
                liveLeftRightRewinds = true,
                onScrubLive = { scrubs += it },
                onControlsVisibleChange = { hudWakeCalls += it },
                onOpenChannelList = { channelListOpens++ },
                onOpenHistoryList = { historyOpens++ },
            ),
        )
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionRight, KeyEventType.KeyDown),
                controlsVisible = false,
                isLive = true,
                liveLeftRightRewinds = true,
                onScrubLive = { scrubs += it },
                onControlsVisibleChange = { hudWakeCalls += it },
                onOpenChannelList = { channelListOpens++ },
                onOpenHistoryList = { historyOpens++ },
            ),
        )
        assertEquals(listOf(QUICK_SEEK_SECONDS, -QUICK_SEEK_SECONDS), scrubs)
        assertTrue(hudWakeCalls.isEmpty())
        assertEquals(0, channelListOpens)
        assertEquals(0, historyOpens)

        // Standard Live TV (liveLeftRightRewinds = false): keeps Channel List / History shortcuts intact (incl. RTL).
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionRight, KeyEventType.KeyDown),
                layoutDirection = LayoutDirection.Rtl,
                controlsVisible = false,
                isLive = true,
                liveLeftRightRewinds = false,
                onOpenChannelList = { channelListOpens++ },
                onOpenHistoryList = { historyOpens++ },
            ),
        )
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.DirectionLeft, KeyEventType.KeyDown),
                layoutDirection = LayoutDirection.Rtl,
                controlsVisible = false,
                isLive = true,
                liveLeftRightRewinds = false,
                onOpenChannelList = { channelListOpens++ },
                onOpenHistoryList = { historyOpens++ },
            ),
        )
        assertEquals(1, channelListOpens)
        assertEquals(1, historyOpens)
    }

    @Test
    fun nextNoticeDismissesOnAnyKeyDownBeforeDigitsOrChannelKeys() {
        var dismissed = 0
        var zapped = 0
        val directTune = DirectTuneState()

        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.ChannelUp, KeyEventType.KeyDown),
                directTune = directTune,
                showNextNotice = true,
                canZap = true,
                hasDirectTune = true,
                onDismissNextNotice = { dismissed++ },
                onZap = { zapped++ },
            ),
        )
        assertEquals(1, dismissed)
        assertEquals(0, zapped)
        assertEquals("", directTune.digitBuffer)
    }

    @Test
    fun shortcutLongPressOpensDialogAndControls() {
        val openedDialogs = mutableListOf<HudDialog>()
        val controlsStates = mutableListOf<Boolean>()
        val shortcuts = RemoteShortcutEnvironment(
            enabled = true,
            bindings = listOf(
                RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_YELLOW, RemoteShortcutPress.SHORT, RemoteShortcutAction.TOGGLE_PLAYBACK_INFO),
                RemoteShortcutBinding(KeyEvent.KEYCODE_PROG_YELLOW, RemoteShortcutPress.LONG, RemoteShortcutAction.OPEN_SUBTITLE_CONTROLS),
            ),
        )
        val keyState = PlayerHudKeyState()

        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.Unknown, KeyEventType.KeyDown, keyCode = KeyEvent.KEYCODE_PROG_YELLOW, eventTime = 1_000L),
                keyState = keyState,
                remoteShortcuts = shortcuts,
                onOpenDialog = { openedDialogs += it },
                onControlsVisibleChange = { controlsStates += it },
            ),
        )
        assertTrue(
            dispatchPreviewKey(
                input = PlayerHudKeyInput(Key.Unknown, KeyEventType.KeyUp, keyCode = KeyEvent.KEYCODE_PROG_YELLOW, eventTime = 1_000L + PLAYER_SHORTCUT_LONG_PRESS_MS),
                keyState = keyState,
                remoteShortcuts = shortcuts,
                onOpenDialog = { openedDialogs += it },
                onControlsVisibleChange = { controlsStates += it },
            ),
        )
        assertEquals(listOf(HudDialog.SUBS), openedDialogs)
        assertEquals(listOf(true), controlsStates)
    }

    @Test
    fun liveUpDownZapsWhenHiddenOrZapPeekAndNavigatesWhenFullHudOpen() {
        val zaps = mutableListOf<Int>()
        val hudCalls = mutableListOf<Boolean>()
        var wakes = 0
        var dismissed = 0
        val keyState = PlayerHudKeyState()

        // Hidden HUD + zap peek: rapid Up/Down/CH+/CH- (including repeats & KeyUp) zap without opening full HUD.
        for ((peek, input) in listOf(
            false to PlayerHudKeyInput(Key.DirectionUp, KeyEventType.KeyDown),
            true to PlayerHudKeyInput(Key.DirectionUp, KeyEventType.KeyUp),
            true to PlayerHudKeyInput(Key.DirectionUp, KeyEventType.KeyDown, repeatCount = 1),
            true to PlayerHudKeyInput(Key.ChannelUp, KeyEventType.KeyDown),
            true to PlayerHudKeyInput(Key.DirectionDown, KeyEventType.KeyDown, repeatCount = 2),
            true to PlayerHudKeyInput(Key.ChannelDown, KeyEventType.KeyDown),
        )) {
            assertTrue(dispatchPreviewKey(input = input, keyState = keyState, isLive = true, canZap = true, zapPeekVisible = peek, onZap = { zaps += it }, onControlsVisibleChange = { hudCalls += it }))
        }
        assertEquals(listOf(1, 1, 1, -1, -1), zaps)
        assertTrue(hudCalls.isEmpty())

        // Back dismisses zap peek; OK expands full HUD; once full HUD is open, Up/Down navigate controls.
        assertTrue(dispatchPreviewKey(PlayerHudKeyInput(Key.Back, KeyEventType.KeyDown), keyState = keyState, isLive = true, canZap = true, zapPeekVisible = true, onDismissZapPeek = { dismissed++ }))
        assertTrue(dispatchPreviewKey(PlayerHudKeyInput(Key.Back, KeyEventType.KeyUp), keyState = keyState, isLive = true, canZap = true, zapPeekVisible = false, onDismissZapPeek = { dismissed++ }))
        assertEquals(1, dismissed)
        assertTrue(dispatchPreviewKey(PlayerHudKeyInput(Key.DirectionCenter, KeyEventType.KeyDown), keyState = keyState, isLive = true, canZap = true, zapPeekVisible = true, onControlsVisibleChange = { hudCalls += it }))
        assertEquals(listOf(true), hudCalls)
        assertFalse(dispatchPreviewKey(PlayerHudKeyInput(Key.DirectionUp, KeyEventType.KeyDown), keyState = keyState, controlsVisible = true, isLive = true, canZap = true, onZap = { zaps += it }, onWake = { wakes++ }))
        assertFalse(dispatchPreviewKey(PlayerHudKeyInput(Key.DirectionDown, KeyEventType.KeyDown), keyState = keyState, controlsVisible = true, isLive = true, canZap = true, onZap = { zaps += it }, onWake = { wakes++ }))
        assertEquals(5, zaps.size)
        assertEquals(2, wakes)
    }

    @Test
    fun hiddenLiveUpDownZapsWhenSettingIsZap() {
        val zaps = mutableListOf<Int>()
        for (key in listOf(Key.DirectionUp, Key.DirectionDown)) {
            assertTrue(
                dispatchPreviewKey(
                    input = PlayerHudKeyInput(key, KeyEventType.KeyDown),
                    remoteOptions = PlayerRemoteOptions(dpadUpDown = PlayerDpadUpDownAction.ZAP),
                    isLive = true,
                    canZap = true,
                    onZap = { zaps += it },
                ),
            )
        }
        assertEquals(listOf(1, -1), zaps)
    }

    @Test
    fun hiddenLiveUpDownOpensControlsAndHistoryWhenSettingIsControlsAndHistory() {
        for (peek in listOf(false, true)) {
            val zaps = mutableListOf<Int>()
            val hudCalls = mutableListOf<Boolean>()
            var historyOpens = 0
            val options = PlayerRemoteOptions(dpadUpDown = PlayerDpadUpDownAction.CONTROLS_AND_HISTORY)
            assertTrue(
                dispatchPreviewKey(
                    input = PlayerHudKeyInput(Key.DirectionDown, KeyEventType.KeyDown),
                    remoteOptions = options,
                    isLive = true,
                    canZap = true,
                    zapPeekVisible = peek,
                    onZap = { zaps += it },
                    onControlsVisibleChange = { hudCalls += it },
                    onOpenHistoryList = { historyOpens++ },
                ),
            )
            assertTrue(
                dispatchPreviewKey(
                    input = PlayerHudKeyInput(Key.DirectionUp, KeyEventType.KeyDown),
                    remoteOptions = options,
                    isLive = true,
                    canZap = true,
                    zapPeekVisible = peek,
                    onZap = { zaps += it },
                    onControlsVisibleChange = { hudCalls += it },
                    onOpenHistoryList = { historyOpens++ },
                ),
            )
            assertTrue(zaps.isEmpty())
            assertEquals(listOf(true), hudCalls)
            assertEquals(1, historyOpens)
        }
    }

    @Test
    fun hiddenLiveUpDownDoesNothingWhenSettingIsDisabled() {
        for (peek in listOf(false, true)) {
            val zaps = mutableListOf<Int>()
            val hudCalls = mutableListOf<Boolean>()
            var historyOpens = 0
            val options = PlayerRemoteOptions(dpadUpDown = PlayerDpadUpDownAction.DISABLED)
            for (key in listOf(Key.DirectionUp, Key.DirectionDown)) {
                assertTrue(
                    dispatchPreviewKey(
                        input = PlayerHudKeyInput(key, KeyEventType.KeyDown),
                        remoteOptions = options,
                        isLive = true,
                        canZap = true,
                        zapPeekVisible = peek,
                        onZap = { zaps += it },
                        onControlsVisibleChange = { hudCalls += it },
                        onOpenHistoryList = { historyOpens++ },
                    ),
                )
            }
            assertTrue(zaps.isEmpty())
            assertTrue(hudCalls.isEmpty())
            assertEquals(0, historyOpens)
        }
    }

    private fun dispatchPreviewKey(
        input: PlayerHudKeyInput,
        keyState: PlayerHudKeyState = PlayerHudKeyState(),
        directTune: DirectTuneState = DirectTuneState(),
        remoteShortcuts: RemoteShortcutEnvironment = RemoteShortcutEnvironment(),
        remoteOptions: PlayerRemoteOptions = PlayerRemoteOptions(),
        layoutDirection: LayoutDirection = LayoutDirection.Ltr,
        controlsVisible: Boolean = false,
        inert: Boolean = false,
        dialog: HudDialog = HudDialog.NONE,
        showNextNotice: Boolean = false,
        showNextCard: Boolean = false,
        showSkipPill: Boolean = false,
        liveFailure: LiveFailure? = null,
        hasError: Boolean = false,
        isLive: Boolean = true,
        duration: Long = 0L,
        canZap: Boolean = false,
        hasDirectTune: Boolean = false,
        liveLeftRightRewinds: Boolean = false,
        onDismissNextNotice: () -> Unit = {},
        onZap: (Int) -> Unit = {},
        onOpenDialog: (HudDialog) -> Unit = {},
        onToggleInfo: () -> Unit = {},
        onControlsVisibleChange: (Boolean) -> Unit = {},
        onChannelFlash: () -> Unit = {},
        onOpenChannelList: (() -> Unit)? = null,
        onOpenHistoryList: (() -> Unit)? = null,
        onScrubLive: ((Int) -> Unit)? = null,
        onSeekVod: (Boolean) -> Unit = {},
        onFocusSeekOnShow: () -> Unit = {},
        onToastOk: (() -> Unit)? = null,
        onWake: () -> Unit = {},
        isScrubbingVod: Boolean = false,
        onStepVodScrub: (forward: Boolean, repeatCount: Int) -> Unit = { _, _ -> },
        onCommitVodScrub: () -> Unit = {},
        onCancelVodScrub: () -> Unit = {},
        zapPeekVisible: Boolean = false,
        onDismissZapPeek: () -> Unit = {},
    ): Boolean = handlePlayerHudPreviewKey(
        input, keyState, directTune, remoteShortcuts, remoteOptions, layoutDirection,
        controlsVisible, inert, dialog, showNextNotice, showNextCard, showSkipPill,
        liveFailure, hasError, isLive, duration, canZap, hasDirectTune, liveLeftRightRewinds,
        onDismissNextNotice, onZap, onOpenDialog, onToggleInfo, onControlsVisibleChange,
        onChannelFlash, onOpenChannelList, onOpenHistoryList, onScrubLive, onSeekVod,
        onFocusSeekOnShow, onToastOk, onWake, isScrubbingVod, onStepVodScrub,
        onCommitVodScrub, onCancelVodScrub, zapPeekVisible, onDismissZapPeek,
    )
}
