package tv.own.owntv.features.search

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.features.library.CardRows
import tv.own.owntv.features.library.CardRowsState
import tv.own.owntv.features.library.LibraryRow
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** From Search's keyboard into the results and back on the key that was used last. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class SearchWaysTest {
    @get:Rule val rule = createComposeRule()

    private val focus = SearchFocus(null)
    private var inKeyboard = false

    private fun press(key: Key) {
        rule.onNode(isRoot()).performKeyInput { pressKey(key) }
        rule.waitForIdle()
    }

    private fun check(direction: LayoutDirection, language: String, into: Key, back: Key) {
        lateinit var input: InputModeManager
        val rows = listOf("film", "show").map { kind -> LibraryRow(kind, kind, List(12) { "$kind $it" }) }
        rule.setContent {
            input = LocalInputModeManager.current
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV) {
                    Row {
                        Box(Modifier.width(320.dp).onFocusChanged { inKeyboard = it.hasFocus }) {
                            SearchOnScreenKeyboard(
                                SearchKeyboardLayouts.defaultForLanguage(language), {}, {}, focus.keyboard,
                                focus.results, focus.results, uiIsRtl = direction == LayoutDirection.Rtl,
                            )
                        }
                        CardRows(
                            remember { CardRowsState() }, rows, { it }, restore = null, moving = false, onUp = null, height = 600.dp,
                            modifier = Modifier.focusRequester(focus.results), toStart = { focus.take(focus.keyboard.keyboardGroupFocus) },
                        ) { PosterCard(title = it, image = null, onClick = {}, modifier = Modifier.testTag(it), showCaption = false) }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle { input.requestInputMode(InputMode.Keyboard) }
        rule.runOnIdle { focus.toKeyboard() }
        press(Key.DirectionDown)
        var steps = 0
        while (inKeyboard && steps++ < 12) press(into)
        rule.onNodeWithTag("film 0").assertIsFocused()
        val key = focus.keyboard.lastKeyboardFocus
        assertTrue("not the first key", key !== focus.keyboard.firstKeyFocus)
        press(Key.DirectionDown)
        rule.onNodeWithTag("show 0").assertIsFocused()
        press(into)
        press(back)
        rule.onNodeWithTag("show 0").assertIsFocused()
        press(back)
        assertTrue("back on the keyboard", inKeyboard)
        assertEquals("on the key used last", key, focus.keyboard.lastKeyboardFocus)
        press(into)
        rule.onNodeWithTag("film 0").assertIsFocused()
    }

    @Test fun english() = check(LayoutDirection.Ltr, "en", into = Key.DirectionRight, back = Key.DirectionLeft)
    @Test fun arabic() = check(LayoutDirection.Rtl, "ar", into = Key.DirectionLeft, back = Key.DirectionRight)
}
