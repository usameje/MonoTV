package tv.own.owntv.features.customize

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** "Categories and hidden" with real focus and made-up categories. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w1185dp-h667dp-xhdpi", application = Application::class)
class CategoriesPageTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var input: InputModeManager
    private val state = CategoriesState(CategoriesPlace.LIVE)
    private var rows by mutableStateOf(List(200) { CustomizeCatRow("c$it", it + 1L, "Cat $it.", "Cat $it.", hidden = false, renamed = false) })
    private var hidden by mutableStateOf<List<HiddenRow>?>(
        listOf(
            HiddenRow(MediaType.LIVE, "a", "News", category = true),
            HiddenRow(MediaType.MOVIE, "a", "Old films", category = true),
            HiddenRow(MediaType.LIVE, "a", "A channel", category = false),
        ),
    )
    private var anchor by mutableStateOf<String?>(null)
    private var toBar = 0

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    val cards = if (state.place == CategoriesPlace.HIDDEN) {
                        hidden?.let { hiddenCards(it, "Categories", HIDDEN_SECTIONS.associateWith { type -> "Hidden ${type.name}" }) }
                    } else sectionCards(rows, "Categories")
                    val actions = CategoriesActions(
                        SortMode.PLAYLIST, hideNew = false, onTool = { state.open(CategoriesPanel.More) },
                        onCategory = { state.open(CategoriesPanel.Actions(it.key)) },
                        onShowAgain = { row -> hidden = hidden?.minus(row) },
                    )
                    CategoriesView(state, cards, anchor, actions, CategoriesPaging(false, 5, 5), onPlace = {}, onFocusBar = { toBar++ })
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
        settle()
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(1_000)
        rule.waitForIdle()
    }

    private fun press(key: Key, times: Int = 1) = repeat(times) {
        rule.onRoot().performKeyInput { pressKey(key) }
        settle()
    }

    private fun line(text: String) = rule.onNode(hasClickAction() and hasAnyDescendant(hasText(text, substring = true)), useUnmergedTree = true)

    private fun menuAndLines(direction: LayoutDirection, into: Key, out: Key) {
        show(direction)
        assertEquals("NEW", rule.runOnIdle { state.row })
        press(Key.DirectionUp)
        assertEquals(1, toBar)
        press(Key.DirectionDown, 5)
        line("Cat 1.").assertIsFocused()
        press(into)
        line("Cat 1.").assertIsFocused()
        // To the menu and back in: the same line.
        press(out)
        assertEquals(false, rule.runOnIdle { state.inRows })
        press(into)
        line("Cat 1.").assertIsFocused()
        press(out)
        press(Key.DirectionDown, 3)
        assertEquals(CategoriesPlace.HIDDEN, rule.runOnIdle { state.place })
        press(into)
        line("News").assertIsFocused()
    }

    @Test fun `menu and lines in English`() = menuAndLines(LayoutDirection.Ltr, Key.DirectionRight, Key.DirectionLeft)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w1185dp-h667dp-xhdpi")
    fun `menu and lines in Arabic`() = menuAndLines(LayoutDirection.Rtl, Key.DirectionLeft, Key.DirectionRight)

    /** The last one takes its line with it, and nothing is left to focus but the menu. */
    @Test
    fun `one press shows a hidden one again, and the focus goes to its neighbour`() {
        show()
        rule.runOnIdle { state.enter(CategoriesPlace.HIDDEN) }
        settle()
        press(Key.DirectionCenter)
        line("Old films").assertIsFocused()
        press(Key.DirectionCenter)
        line("A channel").assertIsFocused()
        press(Key.DirectionCenter)
        rule.onNodeWithText("Nothing is hidden.", substring = true).assertExists()
        line("Hidden").assertIsFocused()
    }

    /** A category far down can be moved out of sight from its panel. */
    @Test
    fun `after its panel the focus is on the category, wherever it was moved`() {
        show()
        press(Key.DirectionDown, 6)
        line("Cat 2.").assertIsFocused()
        press(Key.DirectionCenter)
        assertEquals(CategoriesPanel.Actions("c2"), rule.runOnIdle { state.panel })
        rule.runOnIdle { rows = rows.filter { it.key != "c2" } + rows.first { it.key == "c2" } }
        settle()
        rule.runOnIdle { state.close() }
        settle()
        line("Cat 2.").assertIsFocused()
    }

    @Test
    fun `a choice of several goes from the first one to the focus, both ways, and leaves the tools out`() {
        val keys = sectionCards(rows.take(5), "Categories").flatMap { card -> card.items.map { it.key } }
        fun chosen(anchor: String?, focused: String) = chosenLines(keys, anchor, focused).map { it.removePrefix(categoryLine("")) }
        assertEquals(listOf("c1", "c2", "c3"), chosen("c1", categoryLine("c3")))
        assertEquals(listOf("c0", "c1", "c2"), chosen("c2", categoryLine("c0")))
        assertEquals(listOf("c2"), chosen("c2", CategoriesLine.Tool.MORE.key))
        assertEquals(emptyList<String>(), chosen(null, categoryLine("c3")))
        assertEquals(emptyList<String>(), chosen("gone", categoryLine("c3")))
    }

    @Test
    fun `everything hidden is listed, categories first, and nothing shares a key`() {
        val categories = rows.take(3).mapIndexed { i, row -> row.copy(hidden = i != 1) }
        val live = hiddenRows(MediaType.LIVE, categories, mapOf("c0" to "b", "1:9" to "", "1:8" to "a"))
        assertEquals(listOf("Cat 0.", "Cat 2.", "1:9", "a", "b"), live.map { it.name })
        assertEquals(live.size, live.map { it.line }.toSet().size)
    }

    @Test
    fun `older texts lose their coloured sign`() {
        assertEquals("Set the PIN", plain("🔒 Set the PIN"))
        assertEquals("تنظيف", plain("✨ تنظيف"))
        assertEquals("Rename", plain("Rename"))
    }
}
