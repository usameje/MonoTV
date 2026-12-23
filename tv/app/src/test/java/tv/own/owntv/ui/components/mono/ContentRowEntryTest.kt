package tv.own.owntv.ui.components.mono

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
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

/** Up and Down into a row of a page take its first card; focus that is sent back takes the card that was left. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class ContentRowEntryTest {
    @get:Rule val rule = createComposeRule()

    private val state = HeroPageState()
    private val lists = List(ROWS) { LazyListState() }
    private val last = List(ROWS) { FocusRequester() }
    private val button = FocusRequester()
    private lateinit var input: InputModeManager

    /** Row to card, [HERO] on the hero's button, null while nothing has the focus. */
    private var at: Pair<Int, Int>? = null
    private var ends = 0
    private var restore by mutableStateOf<RowRestore?>(null)
    private var shown by mutableStateOf(true)

    private var ltr = true

    private fun show(direction: LayoutDirection) {
        ltr = direction == LayoutDirection.Ltr
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalDensity provides Density(2f * TvPage.scale(100), 1f), LocalLayoutDirection provides direction) {
                    Box(Modifier.fillMaxSize().onFocusChanged { if (!it.hasFocus) ends++ }) { if (shown) Page() }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
    }

    @Composable
    private fun Page() = HeroPage(
        state, topBar = {},
        hero = {
            Box(
                Modifier.size(600.dp, 40.dp).focusRequester(state.play).focusRequester(button)
                    .focusProperties { down = state.firstRow }.onFocusChanged { if (it.isFocused) at = HERO }.focusable(),
            )
        },
        restore = restore,
    ) {
        repeat(ROWS) { row ->
            row(row) {
                // A row that is still loading: its place, nothing to focus.
                if (row == LOADING) Box(Modifier.fillMaxWidth().height(200.dp))
                else ContentRow("Row $row", List(CARDS) { it }, key = { it }, listState = lists[row], focusedCardRequester = last[row]) { card ->
                    FocusableCard({}, 224.dp, 126.dp, Modifier.onFocusChanged { if (it.hasFocus) at = row to card }) {}
                }
            }
        }
    }

    private fun press(key: Key, times: Int = 1) {
        repeat(times) {
            rule.onRoot().performKeyInput { pressKey(key) }
            rule.waitForIdle()
        }
    }

    private fun along(times: Int) = press(if (ltr) Key.DirectionRight else Key.DirectionLeft, times)

    private fun assertFirst(row: Int) {
        assertEquals(row to 0, at)
        assertEquals("row $row stands at its start", 0 to 0, lists[row].run { firstVisibleItemIndex to firstVisibleItemScrollOffset })
    }

    private fun fromHero() {
        rule.runOnIdle { button.requestFocus() }
        rule.waitForIdle()
        press(Key.DirectionDown)
    }

    private fun entries(direction: LayoutDirection) {
        show(direction)
        fromHero()
        assertFirst(0)
        along(3)
        assertEquals("along the row as before", 0 to 3, at)
        press(Key.DirectionDown)
        assertFirst(1)
        along(12)
        assertEquals(1 to 12, at)
        press(Key.DirectionUp)
        assertFirst(0)
        press(Key.DirectionDown)
        assertFirst(1)
        press(Key.DirectionUp, 2)
        assertEquals("up from the first row", HERO, at)
    }

    @Test fun everyEntryTakesTheFirstCardInEnglish() = entries(LayoutDirection.Ltr)
    @Test fun everyEntryTakesTheFirstCardInArabic() = entries(LayoutDirection.Rtl)

    private fun returns(direction: LayoutDirection) {
        show(direction)
        fromHero()
        press(Key.DirectionDown)
        along(9)
        // A panel over the page closed.
        rule.runOnIdle { button.requestFocus() }
        rule.runOnIdle { last[1].requestFocus() }
        rule.waitForIdle()
        assertEquals("closing a panel", 1 to 9, at)
        // Details in the page's place, and back.
        rule.runOnIdle { shown = false }
        rule.waitForIdle()
        at = null
        rule.runOnIdle {
            restore = RowRestore(1, 1, 9, onRestored = { restore = null }, onGiveUp = { restore = null })
            shown = true
        }
        rule.waitForIdle()
        assertEquals("back from Details", 1 to 9, at)
        press(Key.DirectionUp)
        assertFirst(0)
    }

    @Test fun focusSentBackTakesTheCardThatWasLeftInEnglish() = returns(LayoutDirection.Ltr)
    @Test fun focusSentBackTakesTheCardThatWasLeftInArabic() = returns(LayoutDirection.Rtl)

    private fun held(direction: LayoutDirection) {
        show(direction)
        fromHero()
        for (row in listOf(1, 3, 4)) {
            along(8)
            press(Key.DirectionDown)
            assertFirst(row)
        }
        // Keys faster than any scroll ends.
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { ends = 0 }
        for ((key, end) in listOf(Key.DirectionUp to 0, Key.DirectionDown to ROWS - 1)) {
            repeat(ROWS - 2) {
                rule.onRoot().performKeyInput { keyDown(key) }
                rule.mainClock.advanceTimeBy(48)
                rule.onRoot().performKeyInput { keyUp(key) }
            }
            rule.mainClock.advanceTimeBy(2_000)
            assertEquals("held to the end", end to 0, at)
        }
        assertEquals("focus was never lost", 0, ends)
    }

    @Test fun aHeldKeyNeverLosesFocusInEnglish() = held(LayoutDirection.Ltr)
    @Test fun aHeldKeyNeverLosesFocusInArabic() = held(LayoutDirection.Rtl)

    private companion object {
        const val ROWS = 5
        const val LOADING = 2
        const val CARDS = 20
        val HERO = -1 to 0
    }
}
