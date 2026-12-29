package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.settings.page.SettingsActions
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The actions of a playlist or a guide: a page with the rows at the start side and the words at the end side. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsActionsTest {
    @get:Rule val rule = createComposeRule()

    @Test
    fun `the focused action is explained at the end side, and no row changes its height`() {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(
                    LocalInputModeManager provides Keyboard,
                    LocalSettledPanel provides true,
                    LocalLayoutDirection provides LayoutDirection.Rtl,
                ) {
                    SettingsActions(
                        OwnTVIcon.EPG, "Guide", null,
                        listOf(
                            StageAction(OwnTVIcon.PENCIL, "Change", {}, about = "Name and address"),
                            StageAction(OwnTVIcon.TRASH, "Remove", {}, about = "The guide goes"),
                        ),
                    ) {}
                }
            }
        }
        rule.waitForIdle()
        val before = heights()
        words("Name and address").assertExists()
        words("The guide goes").assertDoesNotExist()
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(Key.DirectionDown) }
        rule.waitForIdle()
        words("The guide goes").assertExists()
        words("Name and address").assertDoesNotExist()
        assertEquals(before, heights())
        // Right to left: the rows are on the right, the words on the left.
        val row = rule.onNode(hasText("Remove", substring = true) and hasClickAction()).getUnclippedBoundsInRoot()
        assertTrue(words("The guide goes").getUnclippedBoundsInRoot().right < row.left)
    }

    private fun words(text: String) = rule.onNode(hasText(text, substring = true) and !hasClickAction())

    private fun heights() = listOf("Change", "Remove").map { name ->
        rule.onNode(hasText(name, substring = true) and hasClickAction()).getUnclippedBoundsInRoot().let { it.bottom - it.top }
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
