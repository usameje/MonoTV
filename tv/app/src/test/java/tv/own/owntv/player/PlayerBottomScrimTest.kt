package tv.own.owntv.player

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import kotlin.math.roundToInt

/** The panels under the player's controls, drawn over the picture that reads worst: white. Every text in all palettes. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class PlayerBottomScrimTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var input: InputModeManager

    @Test
    fun liveTabsAndTheirContentStayReadable() {
        val now = System.currentTimeMillis()
        val programme = XtEpgEntry("The match", "Both teams need the win.", now - 1_200_000L, now + 2_400_000L)
        val next = XtEpgEntry("The late news", "News of the day.", now + 2_400_000L, now + 4_200_000L)
        val schedule = listOf(programme, next).mapIndexed { i, e -> HudScheduleItem(i + 1L, e.title, e.description, e.startMs, e.stopMs, false) }
        inEveryPalette({
            HudExpandedShelfOverlay(
                shelf = HudShelf.LIVE_ON_NOW,
                episodes = emptyList(),
                liveChannels = listOf(
                    HudLiveChannelItem(1L, "Channel one", null, "The match", 0.3f, playing = true),
                    HudLiveChannelItem(2L, "Channel two", null, "A film", 0.3f, playing = false),
                ),
                liveEpgShelf = HudLiveEpgShelfData("Channel one", null, EpgNowNext(programme, next), schedule = schedule),
                onPickEpisode = {}, onPickChannel = {}, onClose = {},
                modifier = Modifier.align(Alignment.BottomStart),
            )
        }) { palette ->
            rule.assertReadable("On now", palette.ink)
            rule.assertReadable("Info", palette.inkSubtle)
            rule.assertReadable("Schedule", palette.inkSubtle)
            rule.assertReadable("Channel two", palette.inkSubtle)
            rule.assertReadable("A film", palette.inkMuted)
            press(Key.DirectionUp)
            press(Key.DirectionRight)
            rule.assertReadable("Both teams need the win.", palette.inkSubtle)
            rule.assertReadable("UP NEXT", palette.inkSubtle)
            press(Key.DirectionRight)
            rule.assertReadable("Info", palette.inkSubtle)
            rule.assertReadable("News of the day.", palette.inkSubtle)
        }
    }

    @Test
    fun episodesStayReadable() = inEveryPalette({
        HudExpandedShelfOverlay(
            shelf = HudShelf.VOD_EPISODES,
            episodes = listOf(
                HudEpisodeItem(1L, 1, 1, "Pilot", null, null, playing = true),
                HudEpisodeItem(2L, 1, 2, "The second one", null, null, playing = false),
                HudEpisodeItem(3L, 2, 1, "Back again", null, null, playing = false),
            ),
            liveChannels = emptyList(),
            onPickEpisode = {}, onPickChannel = {}, onClose = {},
            modifier = Modifier.align(Alignment.BottomStart),
        )
    }) { palette ->
        rule.assertReadable("Episodes", palette.ink)
        rule.assertReadable("Season 1", palette.ink)
        rule.assertReadable("The second one", palette.inkSubtle)
    }

    private fun inEveryPalette(content: @Composable BoxScope.() -> Unit, check: (PlayerHudPalette) -> Unit) {
        // Nothing is shown until a key was pressed last, as on a TV: only then the panel's first card takes the focus.
        var theme by mutableStateOf<MonoThemeId?>(null)
        rule.setContent {
            input = LocalInputModeManager.current
            Box(Modifier.fillMaxSize().focusable()) { theme?.let { key(it) { OverWhite(it, content) } } }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        for (id in MonoThemeId.entries) {
            theme = id
            rule.waitForIdle()
            check(playerHudPalette(MonoPalettes.of(id)))
        }
    }

    private fun press(key: Key) {
        rule.onRoot().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }
}

/** [content] with the player's colours over a white picture. */
@Composable
internal fun OverWhite(theme: MonoThemeId, content: @Composable BoxScope.() -> Unit) {
    MonoTheme(MonoFormFactor.TV, theme) {
        ProvidePlayerCinemaTheme { Box(Modifier.fillMaxSize().background(Color.White), content = content) }
    }
}

/** [text] in [ink] has at least 4.5:1 against what is drawn behind it: the pixels of its box's top line, above the letters. */
internal fun ComposeContentTestRule.assertReadable(text: String, ink: Color, least: Float = 4.5f) {
    val box = onNodeWithMonoText(text, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
    val page: Bitmap = onRoot().captureToImage().asAndroidBitmap()
    val y = box.top.roundToInt() + 1
    val under = (box.left.roundToInt() until box.right.roundToInt()).map { Color(page.getPixel(it, y)) }.sortedBy { it.luminance() }
    val back = under[under.size / 2]
    val ratio = (ink.compositeOver(back).luminance() + 0.05f) / (back.luminance() + 0.05f)
    assertTrue("'$text' over white: $ratio", ratio >= least)
}
