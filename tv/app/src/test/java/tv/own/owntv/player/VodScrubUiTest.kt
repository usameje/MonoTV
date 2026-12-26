package tv.own.owntv.player

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.components.RemoteShortcutEnvironment
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class VodScrubUiTest {
    @get:Rule val rule = createComposeRule()

    private class RecordingEngine(override val isLiveContent: Boolean = false) : PlaybackEngine {
        override val isPlaying = MutableStateFlow(true)
        override val buffering = MutableStateFlow(false)
        override val error = MutableStateFlow<PlaybackFailure?>(null)
        override val currentMeta = MutableStateFlow(MediaMeta(title = "Interstellar", year = "2014"))
        override val videoRes = MutableStateFlow<String?>("4K")
        override val volume = MutableStateFlow(100)
        override val zoomMode = MutableStateFlow(ZoomMode.FIT)
        override val audioCount = MutableStateFlow(1)
        override val subCount = MutableStateFlow(0)

        var beginCount = 0
        val previews = mutableListOf<Long>()
        val ends = mutableListOf<Long?>()

        override fun beginSeekPreview() { beginCount++ }
        override fun previewSeekTo(positionMs: Long) { previews += positionMs }
        override fun endSeekPreview(commitPositionMs: Long?) { ends += commitPositionMs }
        override fun togglePlayPause() {}
        override fun retry() {}
        override fun setZoomMode(mode: ZoomMode) {}
        override fun adjustVolume(delta: Int) {}
        override fun toggleMute() {}
        override fun audioTracks(): List<TrackOption> = emptyList()
        override fun textTracks(): List<TrackOption> = emptyList()
        override fun selectAudio(id: Int) {}
        override fun selectSubtitle(id: Int) {}
        override fun disableSubtitles() {}
    }

    @Test
    fun vodScrubState_beginStepCommitAndBackCancel() {
        val engine = RecordingEngine()
        val scrub = VodScrubState(engine)

        scrub.step(deltaMs = 10_000L, currentPositionMs = 100_000L, durationMs = 600_000L)
        scrub.step(deltaMs = 10_000L, currentPositionMs = 100_000L, durationMs = 600_000L)
        assertTrue(scrub.active)
        assertEquals(1, engine.beginCount)
        assertEquals(120_000L, scrub.previewPositionMs)
        assertEquals(listOf(110_000L, 120_000L), engine.previews)

        scrub.cancel()
        assertFalse(scrub.active)
        assertEquals(listOf<Long?>(null), engine.ends)

        scrub.step(deltaMs = -30_000L, currentPositionMs = 20_000L, durationMs = 600_000L)
        assertEquals(0L, scrub.previewPositionMs) // clamped at 0
        scrub.commit()
        assertFalse(scrub.active)
        assertEquals(listOf<Long?>(null, 0L), engine.ends)
    }

    @Test
    fun backDuringActiveVodScrubCancelsWithoutExitingAndLeftRightStepPhysically() {
        val steps = mutableListOf<Boolean>()
        var commits = 0
        var cancels = 0

        for (dir in listOf(LayoutDirection.Ltr, LayoutDirection.Rtl)) {
            assertTrue(
                handlePlayerHudPreviewKey(
                    input = PlayerHudKeyInput(Key.DirectionLeft, KeyEventType.KeyDown),
                    keyState = PlayerHudKeyState(),
                    directTune = DirectTuneState(),
                    remoteShortcuts = RemoteShortcutEnvironment(),
                    remoteOptions = PlayerRemoteOptions(),
                    layoutDirection = dir,
                    controlsVisible = true,
                    inert = false,
                    dialog = HudDialog.NONE,
                    showNextNotice = false,
                    showNextCard = false,
                    showSkipPill = false,
                    liveFailure = null,
                    hasError = false,
                    isLive = false,
                    duration = 3_600_000L,
                    canZap = false,
                    hasDirectTune = false,
                    liveLeftRightRewinds = false,
                    onDismissNextNotice = {},
                    onZap = {},
                    onOpenDialog = {},
                    onToggleInfo = {},
                    onControlsVisibleChange = {},
                    onChannelFlash = {},
                    onOpenChannelList = null,
                    onOpenHistoryList = null,
                    onScrubLive = null,
                    onSeekVod = {},
                    onFocusSeekOnShow = {},
                    onToastOk = null,
                    onWake = {},
                    isScrubbingVod = true,
                    onStepVodScrub = { fwd, _ -> steps += fwd },
                    onCommitVodScrub = { commits++ },
                    onCancelVodScrub = { cancels++ },
                ),
            )
        }
        assertEquals(listOf(false, false), steps)

        assertTrue(
            handlePlayerHudPreviewKey(
                input = PlayerHudKeyInput(Key.Back, KeyEventType.KeyDown),
                keyState = PlayerHudKeyState(),
                directTune = DirectTuneState(),
                remoteShortcuts = RemoteShortcutEnvironment(),
                remoteOptions = PlayerRemoteOptions(),
                layoutDirection = LayoutDirection.Ltr,
                controlsVisible = true,
                inert = false,
                dialog = HudDialog.NONE,
                showNextNotice = false,
                showNextCard = false,
                showSkipPill = false,
                liveFailure = null,
                hasError = false,
                isLive = false,
                duration = 3_600_000L,
                canZap = false,
                hasDirectTune = false,
                liveLeftRightRewinds = false,
                onDismissNextNotice = {},
                onZap = {},
                onOpenDialog = {},
                onToggleInfo = {},
                onControlsVisibleChange = {},
                onChannelFlash = {},
                onOpenChannelList = null,
                onOpenHistoryList = null,
                onScrubLive = null,
                onSeekVod = {},
                onFocusSeekOnShow = {},
                onToastOk = null,
                onWake = {},
                isScrubbingVod = true,
                onStepVodScrub = { fwd, _ -> steps += fwd },
                onCommitVodScrub = { commits++ },
                onCancelVodScrub = { cancels++ },
            ),
        )
        assertEquals(1, cancels)
        assertEquals(0, commits)
    }

    @Test
    fun hudControlsLayer_hidesTopHeaderAndActionButtonsWhileScrubbingLeavingOnlyTimelineAndTimestampPill() {
        val engine = RecordingEngine()
        var scrubbing by mutableStateOf(false)
        var pauseDesc = ""
        val playFocus = FocusRequester()
        val seekFocus = FocusRequester()
        val skipFocus = FocusRequester()

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    pauseDesc = stringResource(R.string.player_pause)
                    Box(Modifier.fillMaxSize()) {
                        HudControlsLayer(
                            HudControlsModel(
                                player = engine,
                                isLive = false,
                                isPlaying = true,
                                position = { 600_000L },
                                duration = 5_400_000L,
                                nav = NavState(hasPrev = false, hasNext = false),
                                specs = listOf("4K"),
                                opening = null,
                                timeshiftOffset = { null },
                                watchingWallMs = null,
                                liveProgrammes = emptyList(),
                                liveGaps = { emptyList() },
                                liveNowNextFlow = null,
                                archiveNowNextFlow = null,
                                matchLine = null,
                                playFocus = playFocus,
                                seekFocus = seekFocus,
                                skipFocus = skipFocus,
                                showSkipPill = false,
                                recordingThis = false,
                                catchupOpensArchive = false,
                                episodes = emptyList(),
                                liveChannels = emptyList(),
                                onOpenGuideOrArchive = null,
                                onGoToLive = null,
                                onScrubLive = null,
                                onRecordThis = null,
                                onMultiview = null,
                                onOpenDialog = {},
                                onOpenShelf = null,
                                scrubbingVod = scrubbing,
                                scrubPositionMs = 3_322_000L, // 55:22
                                onVodScrubStep = { _, _ -> },
                            ),
                        )
                    }
                }
            }
        }

        // Resting HUD shows top header and Play/Pause button.
        rule.onNodeWithText("Interstellar").assertIsDisplayed()
        rule.onNodeWithContentDescription(pauseDesc).assertIsDisplayed()

        // Actively scrubbing clears top header & action buttons, leaving timeline + 55:22 timestamp pill.
        scrubbing = true
        rule.waitForIdle()
        rule.onNodeWithText("Interstellar").assertDoesNotExist()
        rule.onNodeWithContentDescription(pauseDesc).assertDoesNotExist()
        val timeNodes = rule.onAllNodes(hasText("55:22", substring = true))
        timeNodes.assertCountEquals(2) // left cap + floating timestamp pill above thumb
        timeNodes[0].assertIsDisplayed()
        timeNodes[1].assertIsDisplayed()
    }

    @Test
    fun hiddenHudLeftRightAndMediaKeysEnterLiveVodScrubWithComfortableHoldRamp() {
        val engine = RecordingEngine(isLiveContent = false)
        var nowMs = 1_000L
        val scrub = VodScrubState(engine) { nowMs }
        var controlsVisible = false

        fun dispatch(key: Key, repeat: Int = 0) = handlePlayerHudPreviewKey(
            input = PlayerHudKeyInput(key, KeyEventType.KeyDown, repeatCount = repeat),
            keyState = PlayerHudKeyState(),
            directTune = DirectTuneState(),
            remoteShortcuts = RemoteShortcutEnvironment(),
            remoteOptions = PlayerRemoteOptions(),
            layoutDirection = LayoutDirection.Ltr,
            controlsVisible = controlsVisible,
            inert = false,
            dialog = HudDialog.NONE,
            showNextNotice = false,
            showNextCard = false,
            showSkipPill = false,
            liveFailure = null,
            hasError = false,
            isLive = false,
            duration = 7_200_000L,
            canZap = false,
            hasDirectTune = false,
            liveLeftRightRewinds = false,
            onDismissNextNotice = {},
            onZap = {},
            onOpenDialog = {},
            onToggleInfo = {},
            onControlsVisibleChange = { controlsVisible = it },
            onChannelFlash = {},
            onOpenChannelList = null,
            onOpenHistoryList = null,
            onScrubLive = null,
            onSeekVod = { back ->
                controlsVisible = true
                scrub.stepFromKey(!back, 0, 10_000L, 600_000L, 7_200_000L)
            },
            onFocusSeekOnShow = {},
            onToastOk = null,
            onWake = {},
            isScrubbingVod = scrub.active,
            onStepVodScrub = { fwd, rep ->
                scrub.stepFromKey(fwd, rep, 10_000L, 600_000L, 7_200_000L)
            },
            onCommitVodScrub = { scrub.commit() },
            onCancelVodScrub = { scrub.cancel() },
        )

        // Pressing Right from hidden HUD enters live scrub and reveals timeline.
        assertTrue(dispatch(Key.DirectionRight, repeat = 0))
        assertTrue(scrub.active)
        assertTrue(controlsVisible)
        assertEquals(1, engine.beginCount)
        assertEquals(610_000L, scrub.previewPositionMs)

        // Holding Right for 4 seconds at 50ms hardware repeat cadence stays comfortable (~6m, never 15m+).
        for (i in 1..80) {
            nowMs += 50L
            assertTrue(dispatch(Key.DirectionRight, repeat = i))
        }
        val deltaAfter4s = scrub.previewPositionMs - 600_000L
        assertTrue("Expected comfortable scrub delta (<= 8 min), got ${deltaAfter4s / 1000}s", deltaAfter4s in 240_000L..480_000L)

        // MediaFastForward / MediaRewind also enter live scrub from hidden HUD.
        scrub.cancel()
        controlsVisible = false
        nowMs += 1_000L
        assertTrue(dispatch(Key.MediaFastForward, repeat = 0))
        assertTrue(scrub.active)
        assertEquals(2, engine.beginCount)
    }
}
