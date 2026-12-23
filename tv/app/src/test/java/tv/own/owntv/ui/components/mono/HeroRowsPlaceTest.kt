package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** A page of rows on a 1080p TV: whichever row has the focus stands at the same height, also a low one at the end. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class HeroRowsPlaceTest {
    @get:Rule val rule = createComposeRule()

    private val state = HeroPageState()
    private lateinit var input: InputModeManager

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun everyRowStandsAtTheSameHeight() {
        val density = Density(2f * TvPage.scale(100), 1f)
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalDensity provides density) {
                    Box(Modifier.fillMaxSize()) {
                        HeroPage(state, topBar = {}, hero = {}) {
                            for ((name, height) in ROWS) row(name) {
                                ContentRow(name, List(3) { it }, key = { it }) { FocusableCard({}, 104.dp, height.dp) {} }
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle {
            assertTrue(input.requestInputMode(InputMode.Keyboard))
            state.firstRow.requestFocus()
        }
        val tops = ROWS.map { (name, _) ->
            rule.waitForIdle()
            val top = rule.onNodeWithText(name, substring = true).fetchSemanticsNode().boundsInRoot.top
            rule.onRoot().performKeyInput { pressKey(Key.DirectionDown) }
            top
        }
        tops.forEachIndexed { at, top -> assertEquals("${ROWS[at].first}: $tops", tops.first(), top, 1.5f) }
    }

    private companion object {
        val ROWS = listOf("Wide" to 126, "Posters" to 156, "Channels" to 156, "Low" to 44)
    }
}
