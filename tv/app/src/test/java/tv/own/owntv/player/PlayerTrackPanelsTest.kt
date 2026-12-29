package tv.own.owntv.player

import android.app.Application
import androidx.activity.ComponentDialog
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.core.context.stopKoin
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.theme.OwnTVTheme

/** The two small panels of the player driven by the remote: audio and subtitles, and the options. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerTrackPanelsTest {
    @get:Rule val rule = createComposeRule()
    private var dismissed = 0
    private lateinit var settings: SettingsRepository
    private val sleepTimer = SleepTimer(active = MutableStateFlow(true))

    /** Otherwise the next test is given this one's sleep timer. */
    @After
    fun closeKoin() {
        sleepTimer.cancel()
        stopKoin()
    }

    @Test
    fun oneBarHoldsSubtitlesAudioStyleAndSync() {
        showTracks(FakeTrackEngine())
        assertFocusOn("Subtitles")
        for (pill in listOf("Audio", "Subtitle style", "Sync")) {
            press(Key.DirectionRight)
            assertFocusOn(pill)
        }
    }

    @Test
    fun audioList_takesFocusAndPicksWithTheRemote() {
        val engine = FakeTrackEngine()
        showTracks(engine)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.onNodeWithMonoText("Commentary").assertIsDisplayed()
        assertFocusOn("Main sound")
        press(Key.DirectionDown)
        // The panel reads the tracks again while it is open: focus stays where it is.
        rule.mainClock.advanceTimeBy(1_000)
        assertFocusOn("Commentary")
        press(Key.DirectionCenter)
        assertEquals(listOf(2), engine.audioPicks)
        rule.mainClock.advanceTimeBy(1_000)
        // The list closed and its pill has focus again, now naming the new track.
        assertFocusOn("Commentary")
        assertFocusOn("Audio")
    }

    @Test
    fun audioList_switchesNightModeAndVolumeLevelling_andStaysOpen() {
        showTracks(FakeTrackEngine(), startOpen = PlayerPill.AUDIO)
        repeat(2) { press(Key.DirectionDown) }
        assertFocusOn("Night mode")
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { runBlocking { settings.nightMode.first() } }
        press(Key.DirectionDown)
        assertFocusOn("Volume leveling")
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { runBlocking { settings.volumeLevelling.first() } }
        assertFocusOn("Volume leveling")
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { runBlocking { !settings.volumeLevelling.first() } }
        press(Key.DirectionUp)
        press(Key.DirectionCenter)
        rule.waitUntil(5_000) { runBlocking { !settings.nightMode.first() } }
    }

    @Test
    fun audioList_opensOnItsTogglesWhenAVideoNamesNoTrack() {
        showTracks(FakeTrackEngine().apply { startNext(emptyList()) }, startOpen = PlayerPill.AUDIO)
        assertFocusOn("Night mode")
    }

    @Test
    fun subtitleList_picksATrackAndTurnsItOffAgain() {
        val engine = FakeTrackEngine()
        showTracks(engine)
        press(Key.DirectionCenter)
        assertFocusOn("Off")
        press(Key.DirectionDown)
        assertFocusOn("Full captions")
        press(Key.DirectionDown)
        rule.mainClock.advanceTimeBy(1_000)
        assertFocusOn("Signs only")
        press(Key.DirectionCenter)
        assertEquals(listOf(12), engine.subtitlePicks)
        assertFocusOn("Subtitles")
        press(Key.DirectionCenter)
        assertFocusOn("Signs only")
        repeat(2) { press(Key.DirectionUp) }
        press(Key.DirectionCenter)
        assertEquals(1, engine.subtitleOffs)
    }

    @Test
    fun subtitleList_endsWithTheWaysToAddOne() {
        var searched = 0
        showTracks(FakeTrackEngine(), AddSubtitles(search = { searched++ }, localFile = null, folder = null))
        press(Key.DirectionCenter)
        repeat(3) { press(Key.DirectionDown) }
        assertFocusOn("Search OpenSubtitles")
        press(Key.DirectionCenter)
        assertEquals(1, searched)
        assertEquals(1, dismissed)
    }

    @Test
    fun back_goesFromAChoiceToTheStyleThenToThePillThenOut() {
        showTracks(FakeTrackEngine())
        repeat(2) { press(Key.DirectionRight) }
        press(Key.DirectionCenter)
        assertFocusOn("Size")
        press(Key.DirectionDown)
        assertFocusOn("Background")
        press(Key.DirectionCenter)
        rule.onNodeWithMonoText("Default").assertIsDisplayed()
        back()
        assertFocusOn("Background")
        back()
        assertFocusOn("Subtitle style")
        assertEquals(0, dismissed)
        back()
        assertEquals(1, dismissed)
    }

    @Test
    fun sync_leftTakesOffAndRightAdds_inEveryLanguage() {
        val engine = FakeTrackEngine()
        showTracks(engine, rtl = true)
        repeat(3) { press(Key.DirectionLeft) }
        press(Key.DirectionCenter)
        assertFocusOn("Subtitle timing")
        press(Key.DirectionRight)
        assertEquals(100, engine.subDelayMs.value)
        repeat(2) { press(Key.DirectionLeft) }
        assertEquals(-100, engine.subDelayMs.value)
        press(Key.DirectionCenter)
        assertEquals(0, engine.subDelayMs.value)
        press(Key.DirectionDown)
        assertFocusOn("Audio sync")
        press(Key.DirectionLeft)
        assertEquals(-25, engine.audioDelayMs.value)
    }

    @Test
    fun aDelayStopsAtItsLimit() {
        assertEquals(60_000, steppedDelay(60_000, 100, 60_000))
        assertEquals(-5_000, steppedDelay(-5_000, -25, 5_000))
        assertEquals(125, steppedDelay(100, 25, 5_000))
    }

    @Test
    fun openPanel_followsTheNextEpisodesTracks() {
        val engine = FakeTrackEngine()
        showTracks(engine)
        rule.onNodeWithMonoText("Main sound").assertIsDisplayed()
        engine.startNext(listOf(track(7, "Next episode sound", TrackLabelKind.AUDIO, selected = true)))
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithMonoText("Next episode sound").assertIsDisplayed()
    }

    @Test
    fun aRemoteShortcutOpensItsListAtOnce() {
        showTracks(FakeTrackEngine(), startOpen = PlayerPill.AUDIO)
        assertFocusOn("Main sound")
        back()
        assertFocusOn("Audio")
    }

    @Test
    fun theBarReadsFromTheRightInArabic() {
        showTracks(FakeTrackEngine(), rtl = true)
        val subtitles = rule.onNodeWithMonoText("Subtitles").getUnclippedBoundsInRoot()
        val sync = rule.onNodeWithMonoText("Sync").getUnclippedBoundsInRoot()
        assertTrue(subtitles.left > sync.left)
    }

    @Test
    fun aListStandsAboveItsOwnPill() {
        val pill = PillSpan(left = 300, width = 200)
        assertEquals(300, pillListLeft(pill, listWidth = 400, rowWidth = 1_000, rtl = false))
        assertEquals(100, pillListLeft(pill, listWidth = 400, rowWidth = 1_000, rtl = true))
        // Never outside the row.
        assertEquals(600, pillListLeft(PillSpan(800, 200), listWidth = 400, rowWidth = 1_000, rtl = false))
        assertEquals(0, pillListLeft(PillSpan(0, 200), listWidth = 400, rowWidth = 1_000, rtl = true))
    }

    @Test
    fun aFilmOffersSpeedPictureSizeAndTheSleepTimer() {
        val engine = FakeTrackEngine()
        show { PlayerOptionsPanel(engine, live = null, onDismiss = { dismissed++ }) }
        for (gone in listOf("Sources", "Favorite", "Record", "Quality", "Volume")) rule.onNodeWithMonoText(gone).assertDoesNotExist()
        assertFocusOn("Speed")
        press(Key.DirectionCenter)
        assertFocusOn("1.0x (Normal)")
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(1.25, engine.speed.value, 0.0)
        assertFocusOn("Speed")
        press(Key.DirectionRight)
        assertFocusOn("Aspect")
        press(Key.DirectionRight)
        assertFocusOn("Sleep timer")
    }

    @Test
    fun theSleepTimerShowsItsTimeLeftAndTurnsOff() {
        show { PlayerOptionsPanel(FakeTrackEngine(), live = null, onDismiss = { dismissed++ }, startOpen = PlayerPill.SLEEP) }
        assertFocusOn("Off")
        repeat(2) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        assertFocusOn("Sleep timer")
        assertFocusOn("30 min")
        assertEquals(30, SleepTimer.minutesLeft(sleepTimer.remainingMs.value!!))
        press(Key.DirectionCenter)
        assertFocusOn("Off")
        press(Key.DirectionCenter)
        assertEquals(null, sleepTimer.remainingMs.value)
        assertEquals(0, dismissed)
    }

    @Test
    fun aChannelsSleepTimerCanWaitForTheProgrammeToEnd() {
        val live = LiveOptions(null, false, null, false, null, programmeEndMs = { System.currentTimeMillis() + 20 * 60_000L })
        show { PlayerOptionsPanel(FakeTrackEngine(), live, onDismiss = { dismissed++ }, startOpen = PlayerPill.SLEEP) }
        repeat(6) { press(Key.DirectionDown) }
        assertFocusOn("End of programme")
        press(Key.DirectionCenter)
        assertFocusOn("20 min")
        assertEquals(20, SleepTimer.minutesLeft(sleepTimer.remainingMs.value!!))
    }

    @Test
    fun aChannelOffersSourcesFavouritePictureSizeAndRecord() {
        var favourite = 0
        var record = 0
        val live = LiveOptions(HudSources({ emptyList() }, playingId = 1L, onPick = {}), false, { favourite++ }, false, { record++ })
        show { PlayerOptionsPanel(FakeTrackEngine(), live, onDismiss = { dismissed++ }) }
        for (gone in listOf("Speed", "Quality")) rule.onNodeWithMonoText(gone).assertDoesNotExist()
        assertFocusOn("Sources")
        press(Key.DirectionRight)
        assertFocusOn("Favorite")
        press(Key.DirectionCenter)
        assertEquals(1, favourite)
        assertEquals(0, dismissed)
        press(Key.DirectionRight)
        assertFocusOn("Aspect")
        press(Key.DirectionRight)
        assertFocusOn("Record")
        press(Key.DirectionRight)
        assertFocusOn("Sleep timer")
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        assertEquals(1, record)
        assertEquals(1, dismissed)
    }

    private fun showTracks(
        engine: FakeTrackEngine,
        add: AddSubtitles = AddSubtitles(null, null, null),
        rtl: Boolean = false,
        startOpen: PlayerPill? = null,
    ) = show(rtl) { PlayerTracksPanel(engine, add, onDismiss = { dismissed++ }, startOpen = startOpen) }

    private fun back() {
        rule.runOnUiThread { (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    private fun show(rtl: Boolean = false, content: @androidx.compose.runtime.Composable () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        settings = SettingsRepository(app, LocaleStore.from(app))
        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings }; single { sleepTimer }; single { ScreenOff(app) } }) }) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    CompositionLocalProvider(LocalInputModeManager provides KeyboardMode, LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr) {
                        ProvidePlayerCinemaTheme { content() }
                    }
                }
            }
        }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        rule.mainClock.advanceTimeBy(500)
        rule.waitForIdle()
    }

    private fun assertFocusOn(text: String) {
        rule.onNode(isFocused().and(hasMonoText(text).or(hasAnyDescendant(hasMonoText(text))))).assertExists()
    }
}

private object KeyboardMode : InputModeManager {
    override val inputMode = InputMode.Keyboard
    override fun requestInputMode(inputMode: InputMode) = true
}

private fun track(id: Int, label: String, kind: TrackLabelKind, selected: Boolean = false) =
    TrackOption(id = id, label = label, selected = selected, labelKind = kind)

private class FakeTrackEngine : PlaybackEngine {
    private var audio = listOf(
        track(1, "Main sound", TrackLabelKind.AUDIO, selected = true),
        track(2, "Commentary", TrackLabelKind.AUDIO),
    )
    private var text = listOf(
        track(11, "Full captions", TrackLabelKind.SUBTITLE),
        track(12, "Signs only", TrackLabelKind.SUBTITLE),
    )
    val audioPicks = mutableListOf<Int>()
    val subtitlePicks = mutableListOf<Int>()
    var subtitleOffs = 0

    fun startNext(tracks: List<TrackOption>) {
        audio = tracks
        (currentMeta as MutableStateFlow).value = MediaMeta(title = "Episode 2", contentKey = "episode-2")
    }

    override val isLiveContent = false
    override val isPlaying: StateFlow<Boolean> = MutableStateFlow(true)
    override val buffering: StateFlow<Boolean> = MutableStateFlow(false)
    override val error: StateFlow<PlaybackFailure?> = MutableStateFlow(null)
    override val currentMeta: StateFlow<MediaMeta> = MutableStateFlow(MediaMeta(title = "Episode 1", contentKey = "episode-1"))
    override val videoRes: StateFlow<String?> = MutableStateFlow(null)
    override val volume: StateFlow<Int> = MutableStateFlow(100)
    override val zoomMode: StateFlow<ZoomMode> = MutableStateFlow(ZoomMode.FIT)
    override val audioCount: StateFlow<Int> = MutableStateFlow(2)
    override val subCount: StateFlow<Int> = MutableStateFlow(2)
    override val speed = MutableStateFlow(1.0)
    override val subDelayMs = MutableStateFlow(0)
    override val audioDelayMs = MutableStateFlow(0)
    override fun setSpeed(speed: Double) { this.speed.value = speed }
    override fun subtitleTimingAvailable() = true
    override fun adjustSubtitleDelay(deltaMs: Int) { subDelayMs.value += deltaMs }
    override fun resetSubtitleDelay() { subDelayMs.value = 0 }
    override fun audioDelayAvailable() = true
    override fun adjustAudioDelay(deltaMs: Int) { audioDelayMs.value += deltaMs }
    override fun togglePlayPause() {}
    override fun retry() {}
    override fun setZoomMode(mode: ZoomMode) {}
    override fun adjustVolume(delta: Int) {}
    override fun toggleMute() {}
    // Fresh copies, as the real engines build the lists on every call.
    override fun audioTracks() = audio.map { it.copy() }
    override fun textTracks() = text.map { it.copy() }
    override fun selectAudio(id: Int) {
        audioPicks += id
        audio = audio.map { it.copy(selected = it.id == id) }
    }
    override fun selectSubtitle(id: Int) {
        subtitlePicks += id
        text = text.map { it.copy(selected = it.id == id) }
    }
    override fun disableSubtitles() {
        subtitleOffs++
        text = text.map { it.copy(selected = false) }
    }
}
