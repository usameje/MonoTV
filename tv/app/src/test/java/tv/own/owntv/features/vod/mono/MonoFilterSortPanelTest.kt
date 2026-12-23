package tv.own.owntv.features.vod.mono

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.LayoutDirection
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Filter & sort as the remote walks it: the orders one under another, the ratings side by side. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class MonoFilterSortPanelTest {
    @get:Rule val rule = createComposeRule()

    private var picked: RatingFilterOption? = null
    private val chosen = RatingFilterOption.entries.first { it.minimumRatingX10 == 75 }

    private fun open(direction: LayoutDirection = LayoutDirection.Ltr) {
        // A remote, not a finger: rows take the focus only outside touch mode.
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                MonoTheme(MonoFormFactor.TV) {
                    MonoFilterSortPanel(false, SortMode.PLAYLIST, chosen, false, {}, { picked = it }, {})
                }
            }
        }
        rule.waitForIdle()
    }

    private fun press(key: Key) = rule.onNode(isFocused()).performKeyInput { pressKey(key) }
    private fun bounds(name: String) = rule.onNode(hasContentDescription(name, substring = true)).fetchSemanticsNode().boundsInRoot

    @Test
    fun `down from the last order lands on the chosen rating`() {
        open()
        rule.onNode(hasText("Provider order", substring = true)).assertIsFocused()
        press(Key.DirectionDown)
        rule.onNode(hasContentDescription("7.5 and up")).assertIsFocused()
        press(Key.DirectionLeft)
        press(Key.DirectionCenter)
        rule.runOnIdle { assertEquals(70, picked?.minimumRatingX10) }
    }

    @Test
    fun `the ratings share one line, from the right in Arabic`() {
        open(LayoutDirection.Rtl)
        val all = bounds("All ratings")
        val last = bounds("8.0 and up")
        assertEquals(all.top, last.top, 1f)
        assertTrue(all.left > last.right)
    }
}
