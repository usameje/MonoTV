package tv.own.owntv.player

import android.app.Application
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.theme.AccentColor
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.ui.theme.OwnTVTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerEpisodesShelfTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun episodesShelf_downFromSeasonPillFocusesLastFocusedEpisode() {
        lateinit var input: InputModeManager
        val episodes = buildList {
            for (ep in 1..12) {
                add(
                    HudEpisodeItem(
                        id = ep.toLong(),
                        seasonNumber = 1,
                        episodeNumber = ep,
                        title = "Season 1 Episode $ep",
                        artworkUrl = null,
                        progressFraction = null,
                        playing = ep == 1,
                    ),
                )
            }
            add(HudEpisodeItem(100L, 2, 1, "Season 2 Episode 1", null, null, playing = false))
        }

        rule.setContent {
            OwnTVTheme(accent = AccentColor.TEAL, animationLevel = AnimationLevel.OFF) {
                ProvidePlayerCinemaTheme {
                    input = LocalInputModeManager.current
                    HudExpandedShelfOverlay(
                        shelf = HudShelf.VOD_EPISODES,
                        episodes = episodes,
                        liveChannels = emptyList(),
                        onPickEpisode = {},
                        onPickChannel = {},
                        onClose = {},
                    )
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()

        rule.onNodeWithText("Season 1 Episode 1").assertIsFocused()
        repeat(10) {
            rule.onRoot().performKeyInput { pressKey(Key.DirectionRight) }
            rule.waitForIdle()
        }
        rule.onNodeWithText("Season 1 Episode 11").assertIsFocused()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionUp) }
        rule.waitForIdle()
        rule.onNodeWithText("Season 1").assertIsFocused()

        rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        rule.onNodeWithText("Season 1 Episode 11").assertIsFocused()
    }
}
