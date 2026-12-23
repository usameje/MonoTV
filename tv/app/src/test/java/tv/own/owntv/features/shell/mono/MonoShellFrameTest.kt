package tv.own.owntv.features.shell.mono

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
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
import tv.own.owntv.ui.components.mono.TabBar
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The bar over pages that come and go: focus stays on the tab it is on, and no page is drawn on the way. */
@OptIn(ExperimentalTestApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class MonoShellFrameTest {
    @get:Rule val rule = createComposeRule()

    private lateinit var input: InputModeManager
    private val bar = FocusRequester()
    private var tab by mutableIntStateOf(0)
    private var direction by mutableStateOf(LayoutDirection.Ltr)

    /** Every page that was chosen, and every time the bar had focus or lost it. */
    private val chosen = mutableListOf<Int>()
    private val barFocus = mutableListOf<Boolean>()

    private fun show() {
        rule.mainClock.autoAdvance = false
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    MonoShellFrame(
                        barOver = tab in OVER,
                        barShown = true,
                        fade = MonoBarFade(),
                        bar = {
                            TabBar(
                                TABS, tab, { chosen += it; tab = it }, "Search", {}, "Profile", {}, { "12:00" },
                                Modifier.onFocusChanged { if (barFocus.lastOrNull() != it.hasFocus) barFocus += it.hasFocus },
                                selectedTab = bar,
                            )
                        },
                        audioBar = {},
                    ) {
                        // A page of its own for every tab, with something to focus at both its edges.
                        key(tab) {
                            Box(Modifier.fillMaxSize().testTag("page")) {
                                Box(Modifier.size(20.dp).align(Alignment.CenterStart).focusable())
                                Box(Modifier.size(20.dp).align(Alignment.CenterEnd).focusable())
                            }
                        }
                    }
                }
            }
        }
        pass(100)
        rule.runOnUiThread {
            assertTrue(input.requestInputMode(InputMode.Keyboard))
            bar.requestFocus()
        }
        pass(1_000)
        barFocus.clear()
        barFocus += true
    }

    private fun pass(ms: Long) = rule.mainClock.advanceTimeBy(ms)

    private fun change(what: () -> Unit) = rule.runOnUiThread {
        what()
        Snapshot.sendApplyNotifications()
    }

    private fun press(key: Key, thenMs: Long) {
        rule.onRoot().performKeyInput { pressKey(key) }
        pass(thenMs)
    }

    @Test
    fun focusStaysOnTheTabWhileItsPageReplacesTheOther() {
        show()
        for (at in 1..TABS.lastIndex) {
            press(Key.DirectionRight, 1_000)
            assertEquals("the page of ${TABS[at]}", at, tab)
            rule.onNodeWithText(TABS[at], substring = true).assertIsFocused()
        }
        assertEquals("the bar never lost focus", listOf(true), barFocus)
        assertEquals((1..TABS.lastIndex).toList(), chosen)
    }

    @Test
    fun noPageOnTheWay() {
        show()
        repeat(3) { press(Key.DirectionRight, 400) }
        assertEquals("nothing while keys still come", emptyList<Int>(), chosen)
        pass(300)
        assertEquals("the tab focus rests on", listOf(3), chosen)
    }

    @Test
    fun okOpensAtOnce() {
        show()
        press(Key.DirectionRight, 50)
        press(Key.DirectionCenter, 50)
        assertEquals(listOf(1), chosen)
    }

    @Test
    fun theEndsOfTheBarHoldFocus() {
        show()
        press(Key.DirectionLeft, 100)
        rule.onNodeWithText(TABS[0], substring = true).assertIsFocused()
        change { direction = LayoutDirection.Rtl }
        pass(100)
        press(Key.DirectionRight, 100)
        rule.onNodeWithText(TABS[0], substring = true).assertIsFocused()
        assertEquals(listOf(true), barFocus)
    }

    @Test
    fun thePageStartsUnderTheBarOrBelowIt() {
        show()
        fun top() = rule.onNodeWithTag("page").fetchSemanticsNode().boundsInRoot.top
        assertEquals(0f, top())
        change { tab = 2 }
        pass(100)
        assertTrue(top() > 0f)
    }

    private companion object {
        val TABS = listOf("For you", "Live", "Sports", "Movies", "Library")

        /** The tabs whose page has the whole screen. */
        val OVER = setOf(0, 1, 3)
    }
}
