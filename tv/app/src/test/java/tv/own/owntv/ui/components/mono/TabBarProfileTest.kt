package tv.own.owntv.ui.components.mono

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.ui.components.ProfilePortrait
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class TabBarProfileTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `the top bar shows the portrait and OK calls onProfile once`() {
        var clicks = 0
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                TabBar(
                    tabs = listOf("For You", "Live", "Movies"),
                    selected = 0,
                    onSelect = {},
                    searchLabel = "Search",
                    onSearch = {},
                    profileLabel = "Alex",
                    onProfile = { clicks++ },
                    clock = { "12:34" },
                    profileArt = { ProfilePortrait(avatarId = -1, name = "Alex", modifier = it.testTag("portrait")) },
                )
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("portrait", useUnmergedTree = true).assertExists()
        rule.onNode(hasText("A", substring = true), useUnmergedTree = true).assertExists()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasContentDescription("Alex") and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, clicks)
    }

    @Test
    fun `search and clock keep their bounds with and without the portrait`() {
        var withPortrait by mutableStateOf(false)
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                Box(Modifier.size(1185.dp, 120.dp)) {
                    TabBar(
                        tabs = listOf("For You", "Live", "Movies"),
                        selected = 0,
                        onSelect = {},
                        searchLabel = "Search",
                        onSearch = {},
                        profileLabel = "Profile",
                        onProfile = {},
                        clock = { "12:34" },
                        profileArt = if (withPortrait) {
                            { ProfilePortrait(avatarId = 12, name = "Alex", modifier = it) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        rule.waitForIdle()
        val searchWithout = rule.onNode(hasContentDescription("Search")).getUnclippedBoundsInRoot()
        val clockWithout = rule.onNode(hasText("12:34", substring = true)).getUnclippedBoundsInRoot()
        val profileWithout = rule.onNode(hasContentDescription("Profile")).getUnclippedBoundsInRoot()

        withPortrait = true
        rule.waitForIdle()
        assertEquals(searchWithout, rule.onNode(hasContentDescription("Search")).getUnclippedBoundsInRoot())
        assertEquals(clockWithout, rule.onNode(hasText("12:34", substring = true)).getUnclippedBoundsInRoot())
        assertEquals(profileWithout, rule.onNode(hasContentDescription("Profile")).getUnclippedBoundsInRoot())
    }

    @Test
    fun `without the slot the bar shows the person icon as before`() {
        var clicks = 0
        val bg = MonoPalettes.of(MonoThemeId.MIDNIGHT).background
        rule.setContent {
            MonoTheme(MonoFormFactor.TV, MonoThemeId.MIDNIGHT) {
                Box(Modifier.size(1185.dp, 120.dp).background(bg)) {
                    TabBar(
                        tabs = listOf("For You", "Live"),
                        selected = 0,
                        onSelect = {},
                        searchLabel = "Search",
                        onSearch = {},
                        profileLabel = "Profile",
                        onProfile = { clicks++ },
                        clock = { "12:34" },
                    )
                }
            }
        }
        rule.waitForIdle()
        rule.onNodeWithTag("portrait", useUnmergedTree = true).assertDoesNotExist()
        val node = rule.onNode(hasContentDescription("Profile") and hasClickAction())
        val bmp = node.captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
        val bgArgb = bg.toArgb()
        val drewIcon = (0 until bmp.height).any { y -> (0 until bmp.width).any { x -> bmp.getPixel(x, y) != bgArgb } }
        assertTrue("person icon draws on the bar", drewIcon)
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        node.performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(1, clicks)
    }
}
