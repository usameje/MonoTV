package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSystemClock
import tv.own.owntv.core.epg.EpgSource
import tv.own.owntv.core.settings.EpgRefresh
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class HiddenFieldsTest {
    @get:Rule val rule = createComposeRule()

    private val address = "http://example.com/guide.xml?username=a&password=b"

    @Test
    fun `a guide saved without touching its hidden address keeps it`() {
        var saved: String? = null
        show {
            EpgSourceForm(
                EpgSource(id = 1, name = "One", url = address), EpgRefresh(), false, { emptyList() },
                { _, url, _, _, _ -> saved = url }, {},
            )
        }
        assertEquals(false, address in shownFields())
        // A row ignores OK for a moment after a long press; the test clock starts inside that moment.
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Save & sync", substring = true) and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(address, saved)
    }

    @Test
    fun `a new guide without an address saves nothing and goes to the address`() {
        var saves = 0
        show { EpgSourceForm(null, EpgRefresh(), false, { emptyList() }, { _, _, _, _, _ -> saves++ }, {}) }
        ShadowSystemClock.advanceBy(Duration.ofSeconds(5))
        rule.onNode(hasText("Still missing", substring = true) and hasClickAction()).performScrollTo().performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(0, saves)
        rule.onNode(hasText("XMLTV URL", substring = true) and !hasText("Still missing", substring = true) and hasClickAction()).assertIsFocused()
    }

    @Test
    fun `right shows and hides the value and never changes it`() {
        var value by mutableStateOf("secret")
        show { StageFieldRow(OwnTVIcon.PENCIL, "Server", value, { value = it }, secret = true) }
        rule.onNode(hasText("Server", substring = true) and hasClickAction()).performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("secret"), shownFields())
        press(Key.Back)
        assertEquals(listOf("••••••"), shownFields())
        press(Key.DirectionRight)
        assertEquals(listOf("secret"), shownFields())
        press(Key.DirectionRight)
        assertEquals(listOf("••••••"), shownFields())
        assertEquals("secret", value)
    }

    private fun show(content: @Composable () -> Unit) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) { CompositionLocalProvider(LocalInputModeManager provides Keyboard) { content() } }
        }
        // The page puts the focus on its first row a moment after it opens.
        rule.mainClock.advanceTimeBy(200)
        rule.waitForIdle()
    }

    /** What the eye sees in the text fields. */
    private fun shownFields(): List<String> {
        rule.waitForIdle()
        return rule.onAllNodes(androidx.compose.ui.test.SemanticsMatcher.keyIsDefined(SemanticsProperties.EditableText), useUnmergedTree = true)
            .fetchSemanticsNodes().mapNotNull { it.config.getOrNull(SemanticsProperties.EditableText)?.text }
    }

    private fun press(key: Key) {
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
