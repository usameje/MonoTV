package tv.own.owntv.features.live.mono

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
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
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.features.vod.mono.MonoPickerEntry
import tv.own.owntv.features.vod.mono.categoryRows
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme

/** The category list and the timetable beside it, laid out for real on a 1080p TV: their rows stand on the same lines. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class GuideRowsOnOneLineTest {
    @get:Rule val rule = createComposeRule()

    private data class Case(val zoom: Int, val font: Float, val withoutGuide: Boolean = false)

    private var case by mutableStateOf(Case(100, 1f))
    private val categories = LiveCategoryFocus()
    private val table = LazyListState()
    private var whole: WholeRows? = null
    private lateinit var input: InputModeManager
    private val keys = List(CATEGORIES) { LiveKey.Folder(it.toLong()) }

    private fun show(direction: LayoutDirection, name: String, atFirst: @Composable () -> Unit = {}) {
        val entries = keys.mapIndexed { i, key -> MonoPickerEntry(LiveRailItem(key, locked = i % 3 == 0), "$name $i", detail = "4K".takeIf { i % 2 == 0 }, count = 1000 + i) }
        categories.shown = keys
        rule.setContent {
            MonoTheme(MonoFormFactor.TV) {
                input = LocalInputModeManager.current
                atFirst()
                CompositionLocalProvider(LocalLayoutDirection provides direction, LocalDensity provides Density(2f * TvPage.scale(case.zoom), case.font)) {
                    val height = TvPage.height(case.zoom) * (1 - TOP_PILLS) - ABOVE
                    Row(Modifier.size(TvPage.width(case.zoom).dp, height.dp).testTag("pane"), horizontalArrangement = Arrangement.spacedBy(LiveGuideMetrics.ListGap)) {
                        val rowHeight = LiveGuideMetrics.rowHeight()
                        GuideCategoryRows(categories, Modifier.width(LiveGuideMetrics.ListWidth).fillMaxHeight()) {
                            categoryRows(entries, keys[4], { true }, {}, {}, wrapText = false) { at ->
                                Modifier.testTag("category").height(rowHeight).guideCategory(categories, keys[at], at)
                            }
                        }
                        Box(Modifier.weight(1f).fillMaxHeight().padding(bottom = rememberHintRoom())) {
                            val last = LiveGuideMetrics.noGuideHeight().takeIf { case.withoutGuide }
                            TimetableFrame(CHANNELS, last, ruler = { Box(it.testTag("ruler")) }) { rows ->
                                SideEffect { whole = rows }
                                TimetableRows(table, rows, Modifier) {
                                    items(CHANNELS) { Box(Modifier.testTag("channel").fillMaxWidth().height(rowHeight)) }
                                    if (last != null) item { Box(Modifier.fillMaxWidth().height(last)) }
                                }
                            }
                        }
                    }
                }
            }
        }
        rule.runOnIdle { assertTrue(input.requestInputMode(InputMode.Keyboard)) }
    }

    private fun boxes(tag: String): List<Rect> = rule.onAllNodesWithTag(tag).fetchSemanticsNodes()
        .map { Rect(it.positionInRoot.x, it.positionInRoot.y, it.positionInRoot.x + it.size.width, it.positionInRoot.y + it.size.height) }.sortedBy { it.top }

    private fun assertOnOneLine(at: String) {
        val rows = boxes("category")
        val channels = boxes("channel")
        val fit = whole!!.fit
        assertEquals("$at: as many as the timetable, or one more", categories.fit, rows.size)
        assertTrue("$at: ${rows.size} for $fit", rows.size - fit in 0..1)
        val lines = minOf(rows.size, channels.size)
        assertTrue(at, lines > 0)
        for (i in 0 until lines) {
            assertEquals("$at: top of row $i", channels[i].top, rows[i].top, 0f)
            if (i < fit) assertEquals("$at: height of row $i", channels[i].height, rows[i].height, 0f)
        }
        val ruler = boxes("ruler").single()
        assertEquals("$at: the first row is under the ruler", ruler.bottom + whole!!.gap, rows.first().top, 0f)
        val density = 2f * TvPage.scale(case.zoom)
        assertTrue("$at: clear of the TV's edge", rows.last().bottom <= boxes("pane").single().bottom - SAFE * density + 1f || rows.size == 1)
    }

    private fun checkAll() {
        for (zoom in listOf(50, 75, 90, 95, 100, 105, 110, 125, 150)) for (font in listOf(1f, 1.2f, 1.4f)) for (without in listOf(false, true)) {
            case = Case(zoom, font, without)
            rule.waitForIdle()
            for (at in listOf(0, 1, 5, 6, 7, 20, CATEGORIES - 1, CATEGORIES - 2, 3, 0)) {
                rule.runOnIdle { categories.show(at) }
                rule.waitForIdle()
                assertOnOneLine("$case, category $at")
            }
            // To the timetable's end, the row "Without a guide" included.
            val end = rule.runOnIdle { whole!!.firstFor(if (without) CHANNELS else CHANNELS - 1, 0) }
            rule.runOnIdle { table.requestScrollToItem(end) }
            rule.waitForIdle()
            if (boxes("channel").isNotEmpty()) assertOnOneLine("$case, at the end of the timetable")
            rule.runOnIdle { table.requestScrollToItem(0) }
        }
    }

    @Test
    fun english() {
        show(LayoutDirection.Ltr, "News and weather")
        checkAll()
    }

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabic() {
        show(LayoutDirection.Rtl, "الأخبار والطقس")
        checkAll()
    }

    @Test
    fun `focus walks the whole list and stays in the middle, by whole rows`() {
        show(LayoutDirection.Ltr, "News")
        rule.runOnIdle { categories.show(0) }
        for (at in (0 until CATEGORIES) + (CATEGORIES - 1 downTo 0)) {
            rule.runOnIdle { assertTrue("$at takes focus", categories.row(keys[at]).requestFocus()) }
            rule.waitForIdle()
            assertOnOneLine("focus on $at")
            rule.runOnIdle {
                assertEquals(keys[at], categories.last)
                assertEquals("$at", firstCategoryFor(at, categories.fit, CATEGORIES), categories.list.firstVisibleItemIndex)
                assertEquals(0, categories.list.firstVisibleItemScrollOffset)
            }
        }
    }

    @Test
    fun `focus sent to a category far down while the list is only being built gets there`() {
        var took: Boolean? = null
        show(LayoutDirection.Ltr, "News") {
            LaunchedEffect(Unit) {
                input.requestInputMode(InputMode.Keyboard)
                categories.arriveAt(30)
                took = runCatching { categories.row(keys[30]).requestFocus() }.getOrDefault(false)
            }
        }
        rule.runOnIdle {
            assertEquals(true, took)
            assertEquals(keys[30], categories.last)
        }
    }

    private companion object {
        const val CATEGORIES = 40
        const val CHANNELS = 30

        /** The pills and the room under them. */
        const val ABOVE = 52f
        const val SAFE = 27f
    }
}
