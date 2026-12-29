package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performTextInput
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.live.ProbeProgress
import tv.own.owntv.core.repository.SourceTestResult
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

/** The windows of Settings that stand at the side keep their buttons, their focus and what they answer. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsSidePanelsTest {
    @get:Rule val rule = createComposeRule()
    private val done = mutableListOf<String>()

    @Test
    fun `playlist info measures again and closes, and OK takes the focus from Skip`() {
        var state by mutableStateOf<SourceTestUi>(SourceTestUi.Measuring("One", ProbeProgress(1, 1, 3)))
        show { SourceTestDialog(state, onDismiss = { done += "ok" }, onRetest = { done += "again" }, onSkip = { done += "skip" }) }
        button("Skip").assertIsFocused()
        press("Skip")
        rule.runOnIdle { state = SourceTestUi.Done("One", SourceTestResult.Ok()) }
        rule.waitForIdle()
        button("OK").assertIsFocused()
        press("Re-test")
        press("OK")
        assertEquals(listOf("skip", "again", "ok"), done)
    }

    @Test
    fun `the backup password reaches its answer once, and an empty one never`() {
        show {
            BackupPasswordDialog(
                title = "Backup", message = "", confirmLabel = "Encrypt", skipLabel = "Without",
                onConfirm = { done += it }, onSkip = { done += "skip" }, onDismiss = { done += "closed" },
            )
        }
        press("Encrypt")
        assertEquals(emptyList<String>(), done)
        press("Backup password")
        val field = rule.onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetText))
        field.performTextInput("a word")
        // The buttons come back when the word is written.
        field.performImeAction()
        press("Encrypt")
        assertEquals(listOf("a word"), done)
        press("Without")
        press("Cancel")
        assertEquals(listOf("a word", "skip", "closed"), done)
    }

    private fun button(name: String): SemanticsNodeInteraction = rule.onNode(hasText(name, substring = true) and hasClickAction())

    private fun press(name: String) {
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        button(name).performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) { content() }
            }
        }
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
