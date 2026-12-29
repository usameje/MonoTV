package tv.own.owntv.features.settings

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.LiveLatency
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SourceProblemsPanelTest {
    @get:Rule val rule = createComposeRule()

    private val plain = SourceEntity(id = 1, name = "One", type = SourceType.M3U, url = "")

    @Test
    fun `values of rows that are gone show as the toggle, so it can clear them`() {
        assertFalse(plain.problems().stutters)
        assertTrue(plain.copy(liveLatencyMode = LiveLatency.STABLE.name).problems().stutters)
        assertTrue(plain.copy(livePrerollSecs = 5).problems().stutters)
        assertTrue(plain.copy(liveTuneTimeoutSecs = 40).problems().stutters)
    }

    @Test
    fun `an offset counts only when it was set by hand`() {
        assertEquals(CatchupClock(null, null), plain.copy(catchupOffsetMin = 60).problems().clock)
        assertEquals(CatchupClock("DEVICE", null), plain.copy(catchupTimezone = "DEVICE", catchupOffsetMin = 60).problems().clock)
        assertEquals(CatchupClock("MANUAL", 60), plain.copy(catchupTimezone = "MANUAL", catchupOffsetMin = 60).problems().clock)
    }

    @Test
    fun `an offset is written the usual way`() {
        assertEquals(listOf("UTC", "UTC+05:00", "UTC-03:30"), listOf(0, 300, -210).map(::utcOffsetLabel))
    }

    @Test
    fun `the clock is chosen with the remote and the focus comes back to its row`() {
        var problems by mutableStateOf(SourceProblems(stutters = false, clock = CatchupClock(null, null)))
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) {
                    SourceProblemsPanel("One", problems, listOf(-60, 0, 60), { problems = problems.copy(stutters = it) }, { problems = problems.copy(clock = it) }, {})
                }
            }
        }
        settle()
        assertFocusOn("This playlist stutters")
        press(Key.DirectionCenter)
        assertTrue(problems.stutters)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFocusOn("Automatic")
        repeat(4) { press(Key.DirectionDown) }
        press(Key.DirectionCenter)
        assertEquals(CatchupClock("MANUAL", 60), problems.clock)
        assertFocusOn("Catch-up plays the wrong time")
    }

    @Test
    fun `a panel opens on the value in use`() {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                CompositionLocalProvider(LocalInputModeManager provides Keyboard) {
                    SourceProblemsPanel("One", SourceProblems(false, CatchupClock("MANUAL", 60)), listOf(-60, 0, 60), {}, {}, {})
                }
            }
        }
        settle()
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertFocusOn("UTC+01:00")
    }

    private fun press(key: Key) {
        rule.onNode(isFocused()).performKeyInput { pressKey(key) }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun assertFocusOn(text: String) {
        rule.onNode(isFocused() and (hasText(text, substring = true) or hasAnyDescendant(hasText(text, substring = true))), useUnmergedTree = true).assertExists()
    }

    private object Keyboard : InputModeManager {
        override val inputMode = InputMode.Keyboard
        override fun requestInputMode(inputMode: InputMode) = true
    }
}
