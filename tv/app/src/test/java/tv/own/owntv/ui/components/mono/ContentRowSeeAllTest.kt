package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The See all card stands only after a full row whose list has more, and focus never waits for one that is gone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class ContentRowSeeAllTest {
    @get:Rule val rule = createComposeRule()

    private var count by mutableStateOf(0)
    private var restore by mutableStateOf<Any?>(null)
    private val button = FocusRequester()
    private val last = FocusRequester()
    private lateinit var input: InputModeManager

    /** The key of the card with the focus. */
    private var at: Any? = null

    private fun show(items: Int, restoring: Any? = null) {
        count = items
        restore = restoring
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.size(100.dp, 40.dp).focusRequester(button).onFocusChanged { if (it.isFocused) at = BUTTON }.focusable())
                    ContentRow(
                        "Row", List(count) { it }, key = { it }, seeAll = SeeAll("See all", 128.dp, 192.dp, {}),
                        focusedCardRequester = last, onItemFocused = { at = it }, restoreKey = restore, onRestored = { restore = null },
                    ) { FocusableCard({}, 128.dp, 192.dp) {} }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        rule.waitForIdle()
    }

    private fun toTheEnd() {
        rule.runOnIdle { button.requestFocus() }
        for (key in listOf(Key.DirectionDown) + List(25) { Key.DirectionRight }) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
    }

    @Test
    fun aListTheRowHoldsWholeHasNoSeeAll() {
        show(20)
        toTheEnd()
        assertEquals(19, at)
    }

    @Test
    fun aLongerListEndsWithSeeAll() {
        show(21)
        toTheEnd()
        assertEquals(SEE_ALL_FOCUS_KEY, at)
        rule.onRoot().performKeyInput { pressKey(Key.DirectionLeft) }
        rule.waitForIdle()
        assertEquals("twenty cards before it", 19, at)
    }

    @Test
    fun seeAllThatGoesUnderTheFocusLeavesItOnTheLastCard() {
        show(21)
        toTheEnd()
        rule.runOnIdle { count = 20 }
        rule.waitForIdle()
        assertEquals(19, at)
    }

    @Test
    fun aPanelClosedAfterSeeAllWentLeadsToTheLastCard() {
        show(21)
        toTheEnd()
        rule.runOnIdle { button.requestFocus() }
        rule.runOnIdle { count = 20 }
        rule.waitForIdle()
        assertEquals("nothing takes the focus by itself", BUTTON, at)
        rule.runOnIdle { last.requestFocus() }
        rule.waitForIdle()
        assertEquals(19, at)
    }

    @Test
    fun backFromTheWholeListToSeeAll() {
        show(21, restoring = SEE_ALL_FOCUS_KEY)
        assertEquals(SEE_ALL_FOCUS_KEY, at)
    }

    @Test
    fun backFromAListThatGotShortToTheLastCard() {
        show(12, restoring = SEE_ALL_FOCUS_KEY)
        assertEquals(11, at)
    }

    private companion object {
        const val BUTTON = "button"
    }
}
