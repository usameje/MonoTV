package tv.own.owntv.features.live

import android.app.Application
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.home.mono.VideoResolutionEntity
import tv.own.owntv.core.home.mono.VideoResolutionOrigin
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The badge of a channel: from its measured size only, on that channel only, and nothing beside it moves. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class ChannelQualityBadgeTest {
    @get:Rule val rule = createComposeRule()
    private val sizes = mutableStateOf(emptyMap<String, VideoResolutionEntity>())

    private fun measured(id: String, width: Int, height: Int) {
        rule.runOnIdle { sizes.value += "1:LIVE:$id" to VideoResolutionEntity(1, "LIVE", id, width, height, VideoResolutionOrigin.PLAYBACK, 1) }
        rule.waitForIdle()
    }

    /** The badge texts on the screen; app text stands between two direction marks. */
    private fun badges(text: String, count: Int) = rule.onAllNodesWithText("\u2068$text\u2069").assertCountEquals(count)

    @Test
    fun whiteTextReadsOnTheBoxOfEveryChannelSurface() {
        val colors = MonoPalettes.MidnightDark
        for (under in listOf(colors.background, colors.surface, colors.surfaceVariant)) {
            val box = channelBadgeFill(colors).compositeOver(under)
            val contrast = 1.05f / (box.luminance() + 0.05f)
            assertTrue("$contrast", contrast >= 4.5f)
            assertTrue(box.luminance() > colors.badgeOnPicture.compositeOver(under).luminance())
        }
    }

    @Test
    fun itComesWithTheMeasurementAndMovesNothing() {
        val drawn = mutableMapOf("a" to 0, "b" to 0)
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalMeasuredSizes provides sizes) {
                    Row {
                        for (id in listOf("a", "b")) Row(Modifier.width(200.dp)) {
                            SideEffect { drawn[id] = drawn.getValue(id) + 1 }
                            BasicText("HD Sport", Modifier.weight(1f).testTag(id))
                            ChannelQualityRoom("1:LIVE:$id", Alignment.CenterEnd)
                        }
                    }
                }
            }
        }
        for (text in listOf("HD", "FHD", "4K")) badges(text, 0)
        val before = rule.onNodeWithTag("a").getUnclippedBoundsInRoot()
        measured("a", 1920, 1080)
        badges("FHD", 1)
        assertEquals(before, rule.onNodeWithTag("a").getUnclippedBoundsInRoot())
        assertEquals("only the badge is composed again", mapOf("a" to 1, "b" to 1), drawn)
        measured("b", 720, 576)
        for (text in listOf("HD", "SD", "4K")) badges(text, 0)
        measured("a", 1280, 720)
        badges("FHD", 0)
        badges("HD", 1)
    }
}
