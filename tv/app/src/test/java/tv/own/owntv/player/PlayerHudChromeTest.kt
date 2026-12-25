package tv.own.owntv.player

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.features.shell.host.LocalShowChannelNumbers
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerHudChromeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun volumeIcon_mapsBoundaries() {
        assertEquals(OwnTVIcon.VOLUME_MUTE, volumeIcon(0))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(-1))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(1))
        assertEquals(OwnTVIcon.VOLUME_LOW, volumeIcon(49))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(50))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(100))
        assertEquals(OwnTVIcon.VOLUME_HIGH, volumeIcon(150))
    }

    @Test
    fun topBar_vodUltraHd_showsBadgeOnceAndFormatsMetadata() {
        val engine = StubPlaybackEngine(
            meta = MediaMeta(title = "Dune", subtitle = "Part One", year = "2021"),
            res = "4K",
            isLiveContent = false,
        )
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                TopBar(
                    player = engine,
                    isLive = false,
                    chips = listOf("16:9", "4K", "5.1"),
                    duration = 155 * 60_000L,
                    onBack = {},
                )
            }
        }
        rule.onNodeWithText("Dune").assertIsDisplayed()
        rule.onNodeWithText("Part One").assertIsDisplayed()
        rule.onNodeWithText("2021").assertIsDisplayed()
        rule.onNodeWithText("155 min").assertIsDisplayed()
        rule.onNodeWithText("16:9").assertIsDisplayed()
        rule.onNodeWithText("5.1").assertIsDisplayed()
        // 4K appears only once (in UltraHdBadge), not duplicated in the text chips.
        rule.onAllNodesWithText("4K").assertCountEquals(1)
    }

    @Test
    fun topBar_liveOpening_prefersOpeningChannelAndNumber() {
        val engine = StubPlaybackEngine(
            meta = MediaMeta(title = "Old Channel", subtitle = "#1"),
            isLiveContent = true,
        )
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                CompositionLocalProvider(LocalShowChannelNumbers provides true) {
                    TopBar(
                        player = engine,
                        isLive = true,
                        chips = listOf("HD", "50fps"),
                        duration = 0L,
                        onBack = {},
                        opening = DirectTuneChannelInfo(number = 42, name = "News One"),
                    )
                }
            }
        }
        rule.onNodeWithText("News One").assertIsDisplayed()
        rule.onNodeWithText("#42").assertIsDisplayed()
        rule.onNodeWithText("HD").assertIsDisplayed()
        rule.onAllNodesWithText("Old Channel").assertCountEquals(0)
    }

    @Test
    fun channelOsdCard_fallsBackToInitialsOrQuestionMark() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = "sports hd", subtitle = "#7", logoUrl = null)
            }
        }
        rule.onNodeWithText("SPO").assertIsDisplayed()
        rule.onNodeWithText("sports hd").assertIsDisplayed()
        rule.onNodeWithText("#7").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_nullTitle_showsQuestionMarkPlaceholder() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = null, subtitle = null, logoUrl = null)
            }
        }
        rule.onNodeWithText("?").assertIsDisplayed()
    }

    @Test
    fun channelNumberCard_rendersDigitsAndError_withAnimationsOff() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ChannelNumberCard(digits = "108", error = "No channel")
            }
        }
        rule.onNodeWithText("108").assertIsDisplayed()
        rule.onNodeWithText("No channel").assertIsDisplayed()
    }

    private class StubPlaybackEngine(
        meta: MediaMeta,
        res: String? = null,
        override val isLiveContent: Boolean,
    ) : PlaybackEngine {
        override val isPlaying = MutableStateFlow(true)
        override val buffering = MutableStateFlow(false)
        override val error = MutableStateFlow<PlaybackFailure?>(null)
        override val videoRes = MutableStateFlow(res)
        override val volume = MutableStateFlow(100)
        override val zoomMode = MutableStateFlow(ZoomMode.FIT)
        override val audioCount = MutableStateFlow(0)
        override val subCount = MutableStateFlow(0)
        override val currentMeta = MutableStateFlow(meta)
        override fun togglePlayPause() {}
        override fun setZoomMode(mode: ZoomMode) {}
        override fun adjustVolume(delta: Int) {}
        override fun toggleMute() {}
        override fun retry() {}
        override fun selectAudio(id: Int) {}
        override fun selectSubtitle(id: Int) {}
        override fun disableSubtitles() {}
        override fun audioTracks(): List<TrackOption> = emptyList()
        override fun textTracks(): List<TrackOption> = emptyList()
    }
}
