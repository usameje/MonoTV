package tv.own.owntv.features.settings.page

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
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
import tv.own.owntv.features.settings.PickerDialog
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.StageSettingsHeading
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** A page inside Settings, built from the parts every one of them uses: the menu beside it, a row's panel and back. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SettingsInnerPageTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var state: SettingsPageState
    private lateinit var input: InputModeManager
    private var chosen by mutableIntStateOf(0)
    private val first = FocusRequester()
    private var moved = 0
    private var deleted = 0
    private var window by mutableStateOf(false)
    private var picked = ""

    private fun show(direction: LayoutDirection) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize()) {
                        state = rememberSettingsPageState(SettingsPlace.PLAYLISTS)
                        val inner = remember { SettingsInner(state, SettingsPlace.entries, null, {}, {}) }
                        CompositionLocalProvider(LocalSettingsInner provides inner) {
                            StageFullPage(emptyList(), "the page", "", onBack = {}, rowsFocus = first) {
                                StageSettingRow(OwnTVIcon.ADD, "plain", "a line", null, {})
                                StageSettingRow(OwnTVIcon.DNS, "values", null, SettingValue.Segmented(listOf("one", "two", "three"), chosen), {}, onStep = { chosen += it })
                                StageSettingsHeading("more", null)
                                SettingsInnerRow(
                                    OwnTVIcon.PLAYLIST, "subject", null, null, {},
                                    actions = listOf(StageAction(OwnTVIcon.CHEVRON_UP, "move", { moved++ }, repeats = true), StageAction(OwnTVIcon.TRASH, "delete", { deleted++ }), StageAction(OwnTVIcon.CLOCK, "window", { window = true })),
                                )
                            }
                            if (window) PickerDialog("window", listOf("a" to "first", "b" to "second"), "a", { picked = it; window = false }, { window = false })
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.runOnIdle { first.requestFocus() }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    /** To the window in front: a panel is one of its own. */
    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onAllNodes(isRoot()).onLast().performKeyInput { pressKey(key) }
        settle()
    }

    private fun row(name: String): SemanticsNodeInteraction = rule.onNode(hasClickAction() and hasAnyDescendant(hasText(name, substring = true)), useUnmergedTree = true)

    private fun menuAndBack(direction: LayoutDirection) {
        val (into, out) = if (direction == LayoutDirection.Ltr) Key.DirectionRight to Key.DirectionLeft else Key.DirectionLeft to Key.DirectionRight
        show(direction)
        row("plain").assertIsFocused()
        // Nothing at the end side takes the focus.
        press(into)
        row("plain").assertIsFocused()
        press(Key.DirectionDown, 2)
        row("subject").assertIsFocused()
        // To the menu and back: on the row that was left.
        press(out)
        assertEquals(false, rule.runOnIdle { state.inRows })
        press(into)
        row("subject").assertIsFocused()
    }

    @Test fun `the menu and back to the row in English`() = menuAndBack(LayoutDirection.Ltr)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1185dp-h667dp-xhdpi")
    fun `the menu and back to the row in Arabic`() = menuAndBack(LayoutDirection.Rtl)

    @Test fun `what can be done with a row is in a panel, and a move keeps it open`() {
        show(LayoutDirection.Ltr)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        press(Key.DirectionCenter, 2)
        assertEquals(2, moved)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals(1, deleted)
        rule.onAllNodes(hasText("delete", substring = true)).assertCountEquals(0)
        row("subject").assertIsFocused()
    }

    @Test fun `a window opened from the panel keeps the focus`() {
        show(LayoutDirection.Ltr)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        assertEquals("b", picked)
    }

    @Test fun `values that were beside each other are a list in the panel`() {
        show(LayoutDirection.Ltr)
        press(Key.DirectionDown)
        press(Key.DirectionCenter)
        press(Key.DirectionDown, 2)
        press(Key.DirectionCenter)
        assertEquals(2, chosen)
        row("values").assertIsFocused()
    }

    @Test fun `rows that touch are one card`() {
        val rows = listOf(Rect(0f, 100f, 10f, 150f), Rect(0f, 0f, 10f, 50f), Rect(0f, 50.5f, 10f, 90f))
        assertEquals(listOf(Rect(0f, 0f, 10f, 90f), Rect(0f, 100f, 10f, 150f)), cardRuns(rows))
    }
}
