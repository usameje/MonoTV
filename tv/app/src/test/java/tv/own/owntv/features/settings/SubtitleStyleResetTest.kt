package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SubtitleStyleResetTest {
    @get:Rule
    val rule = createComposeRule()

    @Test
    fun `reset all asks before resetting and cancel leaves style unchanged`() {
        var resets = 0
        show { SubtitleStyleResetRow(onReset = { resets++ }) }

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Reset all", substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertEquals(0, resets)
        rule.onNode(hasText("Reset subtitle style?", substring = true)).assertExists()

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Cancel", substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertEquals(0, resets)
        rule.onNode(hasText("Reset subtitle style?", substring = true)).assertDoesNotExist()
    }

    @Test
    fun `confirming reset all runs reset once`() {
        var resets = 0
        show { SubtitleStyleResetRow(onReset = { resets++ }) }

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Reset all", substring = true) and hasClickAction())
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(0, resets)

        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onAllNodes(hasText("Reset", substring = true) and hasClickAction())
            .onLast()
            .performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()

        assertEquals(1, resets)
        rule.onNode(hasText("Reset subtitle style?", substring = true)).assertDoesNotExist()
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) {
                    content()
                }
            }
        }
        rule.waitForIdle()
    }

    private companion object {
        val Keyboard = object : InputModeManager {
            override val inputMode = InputMode.Keyboard
            override fun requestInputMode(inputMode: InputMode) = true
        }
    }
}
