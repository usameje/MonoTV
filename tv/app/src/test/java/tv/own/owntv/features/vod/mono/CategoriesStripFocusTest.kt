package tv.own.owntv.features.vod.mono

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.home.ContinueRowFocus
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.mono.LocalRowRestore
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The category strip of Movies and Series with real focus: back from a category, and when its chip was moved or left. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class CategoriesStripFocusTest {
    @get:Rule val rule = createComposeRule()

    private val focus = ContinueRowFocus(toNeighbour = true)
    private var rail by mutableStateOf(List(12) { chip(it + 1L) })
    private var restore by mutableStateOf<RowRestore?>(null)
    private lateinit var input: InputModeManager

    private fun chip(id: Long) = LiveRailItem(LiveKey.Folder(id), label = CategoryLabel("Chip $id"))

    private fun show() {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalRowRestore provides restore) {
                    Column {
                        MonoVodCategoriesStrip(
                            MonoCategoriesUi(rail, R.string.content_category_all_movies, 0, emptyMap()), focus,
                            onOpenAllCategories = {}, onOpenCategory = { _, _ -> }, onLongPressCategory = {},
                        )
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
    }

    private fun focusOn(name: String) {
        rule.onNodeWithText(name).performSemanticsAction(SemanticsActions.RequestFocus)
        rule.onNodeWithText(name).assertIsFocused()
    }

    @Test
    fun `back from a category, focus is on its chip again, also far along the row`() {
        var restored = 0
        show()
        rule.runOnIdle { restore = RowRestore(HUB_ROW_CATEGORIES, 0, LiveKey.Folder(11).toString(), { restored++; restore = null }, {}) }
        rule.waitForIdle()
        rule.onNodeWithText("Chip 11").assertIsFocused()
        assertEquals(1, restored)
    }

    @Test
    fun `a chip that left gives the focus to the one now in its place`() {
        show()
        focusOn("Chip 3")
        rule.runOnIdle { rail = rail.filterNot { it.key == LiveKey.Folder(3) } }
        rule.waitForIdle()
        rule.onNodeWithText("Chip 4").assertIsFocused()
    }

    @Test
    fun `a chip that moved keeps the focus`() {
        show()
        focusOn("Chip 2")
        rule.runOnIdle { rail = (rail - rail[1]).toMutableList().apply { add(9, chip(2)) } }
        rule.waitForIdle()
        rule.onNodeWithText("Chip 2").assertIsFocused()
    }
}
