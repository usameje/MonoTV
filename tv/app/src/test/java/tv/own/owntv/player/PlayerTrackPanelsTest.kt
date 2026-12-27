package tv.own.owntv.player

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.koin.compose.KoinApplication
import org.koin.dsl.koinConfiguration
import org.koin.dsl.module
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.theme.OwnTVTheme

/** The Audio and Subtitles bars driven by the remote: open the list, move in it, pick. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerTrackPanelsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun audioList_takesFocusAndPicksWithTheRemote() {
        val engine = FakeTrackEngine()
        showAudio(engine)
        press(Key.DirectionCenter)
        rule.onNodeWithText("Commentary").assertIsDisplayed()
        assertFocusOn("Main sound")
        press(Key.DirectionDown)
        // The bar reads the tracks again while it is open: focus stays where it is.
        rule.mainClock.advanceTimeBy(1_000)
        assertFocusOn("Commentary")
        press(Key.DirectionCenter)
        assertEquals(listOf(2), engine.audioPicks)
        rule.mainClock.advanceTimeBy(1_000)
        // The list closed and the bar has focus again, now naming the new track.
        assertFocusOn("Commentary")
        press(Key.DirectionCenter)
        rule.onNodeWithText("Main sound").assertIsDisplayed()
    }

    @Test
    fun subtitleList_takesFocusAndPicksWithTheRemote() {
        val engine = FakeTrackEngine()
        showSubtitles(engine)
        press(Key.DirectionRight)
        press(Key.DirectionCenter)
        rule.onNodeWithText("Full captions").assertIsDisplayed()
        press(Key.DirectionDown)
        assertFocusOn("Full captions")
        press(Key.DirectionDown)
        rule.mainClock.advanceTimeBy(1_000)
        assertFocusOn("Signs only")
        press(Key.DirectionCenter)
        assertEquals(listOf(12), engine.subtitlePicks)
    }

    @Test
    fun subtitlesPill_turnsSubtitlesOnAndOff() {
        val engine = FakeTrackEngine()
        showSubtitles(engine)
        press(Key.DirectionCenter)
        assertEquals(listOf(11), engine.subtitlePicks)
        press(Key.DirectionCenter)
        assertEquals(1, engine.subtitleOffs)
    }

    @Test
    fun openBars_followTheNextEpisodesTracks() {
        val engine = FakeTrackEngine()
        showAudio(engine)
        rule.onNodeWithText("Main sound").assertIsDisplayed()
        engine.startNext(listOf(track(7, "Next episode sound", TrackLabelKind.AUDIO, selected = true)))
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithText("Next episode sound").assertIsDisplayed()
    }

    private fun showAudio(engine: FakeTrackEngine) = show {
        AudioBottomBar(engine, audioDelayMs = 0, tunneled = false, onOpenTimingSync = {}, onDismiss = {})
    }

    private fun showSubtitles(engine: FakeTrackEngine) = show {
        SubtitlesBottomBar(engine, onOpenSubtitleStyle = {}, onOpenTimingSync = {}, onOpenAddSubtitles = null, onDismiss = {})
    }

    private fun show(content: @androidx.compose.runtime.Composable () -> Unit) {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        rule.setContent {
            KoinApplication(configuration = koinConfiguration { modules(module { single { settings } }) }) {
                OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                    CompositionLocalProvider(LocalInputModeManager provides KeyboardMode) {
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
        rule.onNode(isFocused().and(hasText(text).or(hasAnyDescendant(hasText(text))))).assertExists()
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
