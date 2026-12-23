package tv.own.owntv.features.live.mono

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoTheme

/** Home's rows under the pills: the one with the focus always stands at the same height, clear of the pills. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class LiveHomeRowPlaceTest {
    @get:Rule val rule = createComposeRule()

    private val focus = List(ROWS) { FocusRequester() }
    private lateinit var input: InputModeManager

    @Test
    fun everyFocusedRowStandsAtTheSameHeightWithItsTitle() {
        val list = LazyListState()
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                val measures = rememberHomeMeasures()
                Box(Modifier.size(600.dp, ROOM.dp)) {
                    HomeRowList(list, measures, ROOM.dp) {
                        items(ROWS) { row ->
                            Column(Modifier.fillMaxWidth().height(measures.row)) {
                                Box(Modifier.testTag("title$row").height(measures.title).fillMaxWidth())
                                FocusableCard({}, 160.dp, CardSizes.liveChannelHeight, Modifier.padding(top = MonoSpacing().md).focusRequester(focus[row]).testTag("card$row")) {}
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        val pills = MonoSpacing().sm.value
        for (row in listOf(0, 1, 2, 1, 0)) {
            rule.runOnIdle { focus[row].requestFocus() }
            rule.waitForIdle()
            val title = rule.onNodeWithTag("title$row").getUnclippedBoundsInRoot()
            assertEquals("row $row", HOME_TOP.value, title.top.value, 0.6f)
            val toCards = MonoSpacing().md.value
            assertTrue("as clear of the pills as of its cards", title.top.value + pills >= toCards)
        }
    }

    private companion object {
        const val ROWS = 3

        /** What Home has under the pills at the normal zoom. */
        const val ROOM = 283
    }
}
