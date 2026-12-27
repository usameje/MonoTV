package tv.own.owntv.features.live.mono

import android.app.Application
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LiveExit
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.features.vod.mono.MonoPickerEntry
import tv.own.owntv.features.vod.mono.categoryRows
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The pills and the category list of the guide with real focus: it always has a place, though the category pill is gone. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class GuideFocusTest {
    @get:Rule val rule = createComposeRule()

    private val pills = LivePillFocus()
    private val categories = LiveCategoryFocus()
    private val timetable = FocusRequester()
    private val keys = List(40) { LiveKey.Folder(it.toLong()) }
    private var rows by mutableStateOf<List<LiveKey>>(keys)
    private var lists by mutableStateOf(listOf(LiveKey.Favorites, LiveKey.History))
    private var guide by mutableStateOf(true)
    private var key by mutableStateOf<LiveKey>(LiveKey.Folder(30))
    private lateinit var input: InputModeManager

    private fun show(direction: LayoutDirection = LayoutDirection.Ltr) {
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                CompositionLocalProvider(LocalLayoutDirection provides direction) {
                    Column(Modifier.size(900.dp, 500.dp)) {
                        val shown = LivePills.shown(lists, guide)
                        ShownPillsEffect(pills, shown)
                        Row(Modifier.onFocusChanged { pills.hasFocus = it.hasFocus }) {
                            for (pill in LivePill.entries) if (pill in shown) Box(Modifier.testTag(pill.name).size(90.dp, 40.dp).pillFocus(pills, pill).focusable())
                        }
                        Row(Modifier.weight(1f)) {
                            if (guide) {
                                SideEffect { categories.shown = rows }
                                AskedCategoryEffect(categories, rows, key)
                                val height = LiveGuideMetrics.rowHeight()
                                GuideCategoryRows(categories, Modifier.width(280.dp).fillMaxHeight().onFocusChanged { categories.hasFocus = it.hasFocus }) {
                                    categoryRows(rows.map { MonoPickerEntry(LiveRailItem(it), "News", count = 12) }, key, { true }, {}, {}, wrapText = false) { at ->
                                        Modifier.testTag("row $at").height(height).guideCategory(categories, rows[at], at)
                                    }
                                }
                            }
                            Box(Modifier.testTag("timetable").size(400.dp, 300.dp).focusRequester(timetable).focusable())
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
    }

    /** Back at the present time, as the page does it. */
    private fun back(): LiveExit = rule.runOnIdle {
        LiveSteps.onBack(pills.hasFocus, CursorPlace.NOW, inCategories = categories.hasFocus, ownRow = LivePills.ownRow(key, categories.shown)).also {
            if (it == LiveExit.CATEGORIES) categories.request() else if (it == LiveExit.PILLS) pills.request(LivePills.inGuide(key))
        }
    }.also { rule.waitForIdle() }

    private fun backPath(direction: LayoutDirection) {
        show(direction)
        rule.runOnIdle { categories.show(0); timetable.requestFocus() }
        rule.waitForIdle()
        rule.onAllNodesWithTag("row 30").assertCountEquals(0)
        assertEquals(LiveExit.CATEGORIES, back())
        rule.onNodeWithTag("row 30").assertIsFocused().assertIsSelected()
        assertEquals(LiveExit.TABS, back())
        // Lists without a row there: their pill, and no row is lit.
        for ((list, pill) in listOf(LiveKey.Favorites to LivePill.FAVORITES, LiveKey.History to LivePill.RECENT)) {
            rule.runOnIdle { key = list; timetable.requestFocus() }
            rule.waitForIdle()
            rule.onAllNodes(isSelected()).assertCountEquals(0)
            assertEquals(LiveExit.PILLS, back())
            rule.onNodeWithTag(pill.name).assertIsFocused()
            assertEquals(LiveExit.TABS, back())
        }
    }

    @Test fun `Back in English`() = backPath(LayoutDirection.Ltr)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun `Back in Arabic`() = backPath(LayoutDirection.Rtl)

    @Test
    fun `the chosen category stays lit while focus is elsewhere`() {
        show()
        rule.runOnIdle { categories.request(LiveKey.Folder(28)) }
        rule.waitForIdle()
        rule.onNodeWithTag("row 28").assertIsFocused()
        rule.onNodeWithTag("row 30").assertIsSelected().assertIsNotFocused()
        rule.runOnIdle { timetable.requestFocus() }
        rule.onNodeWithTag("row 30").assertIsSelected()
        rule.onAllNodes(isSelected()).assertCountEquals(1)
    }

    private fun switching(direction: LayoutDirection) {
        guide = false
        show(direction)
        rule.runOnIdle { assertTrue(pills.request(LivePill.CATEGORY)); assertTrue(pills.settled) }
        rule.runOnIdle { guide = true }
        rule.waitForIdle()
        rule.onAllNodesWithTag(LivePill.CATEGORY.name).assertCountEquals(0)
        rule.onNodeWithTag(LivePill.HOME.name).assertIsFocused()
        rule.runOnIdle { assertFalse("only until the guide has a place", pills.settled) }
        rule.runOnIdle { categories.request() }
        rule.waitForIdle()
        rule.onNodeWithTag("row 30").assertIsFocused()
        rule.runOnIdle { pills.request(LivePill.GUIDE); assertTrue(pills.settled); guide = false }
        rule.waitForIdle()
        rule.onNodeWithTag(LivePill.GUIDE.name).assertIsFocused()
        rule.onAllNodesWithTag(LivePill.CATEGORY.name).assertCountEquals(1)
        rule.runOnIdle { assertTrue(pills.request(LivePill.CATEGORY)) }
        rule.onNodeWithTag(LivePill.CATEGORY.name).assertIsFocused()
    }

    @Test fun `switching the views in English`() = switching(LayoutDirection.Ltr)

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun `switching the views in Arabic`() = switching(LayoutDirection.Rtl)

    @Test
    fun `whatever asks for a pill that is not there gets Home`() {
        rows = emptyList()
        show()
        rule.runOnIdle { lists = emptyList() }
        rule.waitForIdle()
        for (pill in listOf(LivePill.CATEGORY, LivePill.FAVORITES, LivePill.RECENT)) {
            rule.runOnIdle { timetable.requestFocus(); assertTrue("$pill", pills.request(pill)) }
            rule.onNodeWithTag(LivePill.HOME.name).assertIsFocused()
        }
        rule.runOnIdle { timetable.requestFocus() }
        assertEquals("without a category", LiveExit.PILLS, back())
        rule.onNodeWithTag(LivePill.HOME.name).assertIsFocused()
        // Up from the start of the page: a pill that stands there.
        rule.runOnIdle { assertEquals(LivePill.HOME, pills.nearest(0f)) }
    }

    @Test
    fun `the list changes to the favourites and back, and the focus goes into it`() {
        show()
        val favourites = listOf(LiveKey.Favorites, LiveKey.Folder(7), LiveKey.Folder(20))
        rule.runOnIdle { categories.show(25); pills.request(LivePill.FAVORITES) }
        rule.waitForIdle()
        rule.runOnIdle { rows = favourites; key = LiveKey.Favorites; categories.request(LiveKey.Favorites) }
        rule.waitForIdle()
        rule.onNodeWithTag("row 0").assertIsFocused().assertIsSelected()
        rule.onAllNodesWithTag("row 3").assertCountEquals(0)
        rule.runOnIdle { rows = keys; categories.request(LivePills.guideRow(key, keys)) }
        rule.waitForIdle()
        rule.onNodeWithTag("row 0").assertIsFocused()
        rule.onAllNodes(isSelected()).assertCountEquals(0)
    }
}
