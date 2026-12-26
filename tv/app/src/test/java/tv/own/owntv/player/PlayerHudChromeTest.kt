package tv.own.owntv.player

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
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
    fun cleanHudTitle_stripsProviderPrefixesAndPreservesLegitimateTitles() {
        assertEquals("Klara and the Sun", cleanHudTitle("TOP: Klara and the Sun"))
        assertEquals("Breaking Bad", cleanHudTitle("4K-AR: Breaking Bad"))
        assertEquals("Dune", cleanHudTitle("4K: Dune"))
        assertEquals("Arrival", cleanHudTitle("UHD: Arrival"))
        assertEquals("The Matrix", cleanHudTitle("FHD: The Matrix"))
        assertEquals("الكثيب", cleanHudTitle("AR: الكثيب"))
        assertEquals("Mission: Impossible", cleanHudTitle("Mission: Impossible"))
        assertEquals("2001: A Space Odyssey", cleanHudTitle("2001: A Space Odyssey"))
        assertEquals("TRON: LEGACY", cleanHudTitle("TRON: LEGACY"))
        assertEquals(
            listOf("4K", "HDR10", "5.1"),
            formatTechSpecs(listOf("MPV", "4K", "HDR10", "4K", "5.1"), "4K", excludeBackend = "MPV"),
        )
    }

    @Test
    fun primeVodTopHeader_rendersCleanedTitleAndPlainSpecs() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    PrimeVodTopHeader(
                        meta = MediaMeta(title = "TOP: Grilled", subtitle = "Breaking Bad", seasonNumber = 2, episodeNumber = 2),
                        specs = listOf("4K", "HDR10", "5.1"),
                        watchingMs = null,
                    )
                }
            }
        }
        rule.onNodeWithText("Grilled").assertIsDisplayed()
        rule.onNodeWithText("Breaking Bad · Season 2 · Episode 2").assertIsDisplayed()
        rule.onNodeWithText("4K · HDR10 · 5.1", substring = true).assertIsDisplayed()
    }

    @Test
    fun minimalQuietHeader_rendersSingleLineTitleWithoutClock() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ProvidePlayerCinemaTheme {
                    MinimalQuietHeader(
                        isLive = false,
                        meta = MediaMeta(title = "TOP: Klara and the Sun"),
                        channelName = "",
                        logoUrl = null,
                        epg = null,
                    )
                }
            }
        }
        rule.onNodeWithText("Klara and the Sun").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_fallsBackToInitialsOrQuestionMark() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = "sports hd", subtitle = "#7", logoUrl = null)
            }
        }
        rule.onNodeWithText("SPO", substring = true).assertIsDisplayed()
        rule.onNodeWithText("sports").assertIsDisplayed()
        rule.onNodeWithText("#7").assertIsDisplayed()
    }

    @Test
    fun channelOsdCard_nullTitle_showsQuestionMarkPlaceholder() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL) {
                ChannelOsdCard(title = null, subtitle = null, logoUrl = null)
            }
        }
        rule.onNodeWithText("?", substring = true).assertIsDisplayed()
    }

    @Test
    fun channelNumberCard_rendersDigitsAndError_withAnimationsOff() {
        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ChannelNumberCard(digits = "108", error = "No channel")
            }
        }
        rule.onNodeWithText("108", substring = true).assertIsDisplayed()
        rule.onNodeWithText("No channel").assertIsDisplayed()
    }
}
