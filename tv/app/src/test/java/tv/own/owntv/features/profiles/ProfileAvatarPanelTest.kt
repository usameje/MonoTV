package tv.own.owntv.features.profiles

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.ui.shared.profile.ProfileFaceIds
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

class ProfileAvatarPanelTest {

    @Test
    fun `avatarChoices(-1) is -1 and the 20 faces`() {
        assertEquals(listOf(-1) + ProfileFaceIds.all, avatarChoices(-1))
    }

    @Test
    fun `avatarChoices(4) holds 4 once, right after -1`() {
        val choices = avatarChoices(4)
        assertEquals(1, choices.count { it == 4 })
        assertEquals(-1, choices[0])
        assertEquals(4, choices[1])
    }

    @Test
    fun `avatarChoices(12) has no older tile`() {
        assertTrue(avatarChoices(12).none { it in 0..9 })
    }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class ProfileAvatarPanelComposeTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `choosing a tile calls onSelect with its id once and the chosen tile is selected`() {
        val picked = mutableListOf<Int>()
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                ProfileAvatarPanel(
                    selectedId = -1,
                    name = "Alex",
                    picturePath = "",
                    onSelect = { picked += it },
                    onOwnPicture = {},
                    onDismiss = {},
                )
            }
        }
        rule.waitForIdle()
        rule.onNode(hasContentDescription("Choose your avatar 1")).assertIsSelected()
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasContentDescription("Choose your avatar 4")).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(listOf(12), picked)
    }

    @Test
    fun `the avatars never touch and the page starts at the start side in both directions`() {
        var direction by mutableStateOf(LayoutDirection.Ltr)
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    ProfileAvatarPanel(selectedId = -1, name = "Alex", picturePath = "", onSelect = {}, onOwnPicture = {}, onDismiss = {})
                }
            }
        }
        for (d in LayoutDirection.entries) {
            direction = d
            rule.waitForIdle()
            val tiles = (1..7).map { rule.onNode(hasContentDescription("Choose your avatar $it")).getUnclippedBoundsInRoot() }
            val across = if (d == LayoutDirection.Ltr) tiles[1].left - tiles[0].right else tiles[0].left - tiles[1].right
            assertTrue("across $across", across >= 12.dp)
            assertTrue("down", tiles[6].top - tiles[0].bottom >= 12.dp)
            assertEquals("the seventh starts the next line", tiles[0].left, tiles[6].left)
            val panel = rule.onNode(hasTestTag("mono_side_panel")).getUnclippedBoundsInRoot()
            assertEquals(0f, panel.top.value, 1f)
            assertEquals(667f, panel.bottom.value, 1f)
            if (d == LayoutDirection.Ltr) assertEquals(0f, panel.left.value, 1f) else assertEquals(1185f, panel.right.value, 1f)
        }
    }
}
