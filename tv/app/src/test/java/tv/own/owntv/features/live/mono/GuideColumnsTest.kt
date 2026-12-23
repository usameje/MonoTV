package tv.own.owntv.features.live.mono

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.text.TextLayoutResult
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
import org.robolectric.annotation.GraphicsMode
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId

/** The guide's columns as drawn on a 1080p TV: categories, channels as wide as those, and the programmes in the rest. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w960dp-h540dp-xhdpi", application = Application::class)
class GuideColumnsTest {
    @get:Rule val rule = createComposeRule()

    /** The programme on now began [ago] minutes ago and goes on for [left]. */
    private data class Case(val zoom: Int, val ago: Int, val left: Int)

    private val minute = 60_000L
    private val now = 1_000_000L * 30 * minute + 12 * minute
    private val edge = MonoSpacing().tvSafeHorizontal
    private var case by mutableStateOf(Case(100, 5, 20))

    private fun channel(name: String) = ChannelEntity(id = 1, sourceId = 1, categoryId = 1, remoteId = "r", name = name, streamUrl = "")
    private fun row(case: Case) = TimetableRow(1).apply {
        val programme = EpgProgrammeEntity(sourceId = 1, epgChannelId = "g", startMs = now - case.ago * minute, stopMs = now + case.left * minute, title = "Show")
        cells = timetableCells(listOf(programme), TimeWindow.around(now))
    }

    private fun show(direction: LayoutDirection, name: String) = rule.setContent {
        MonoTheme(MonoFormFactor.TV, MonoThemeId.EMERALD) {
            CompositionLocalProvider(LocalLayoutDirection provides direction, LocalDensity provides Density(2f * TvPage.scale(case.zoom), 1f)) {
                key(case) {
                    val style = rememberStripStyle()
                    val time = TimetableTime(now)
                    val list = rememberLazyListState()
                    val stripFrom = LiveGuideMetrics.ChannelWidth + LiveGuideMetrics.CellGap
                    val rowHeight = LiveGuideMetrics.rowHeight()
                    val row = row(case)
                    Row(
                        Modifier.fillMaxSize().testTag("page").background(MonoPalettes.of(MonoThemeId.EMERALD).background).padding(horizontal = edge),
                        Arrangement.spacedBy(LiveGuideMetrics.ListGap),
                    ) {
                        Box(Modifier.testTag("list").width(LiveGuideMetrics.ListWidth).fillMaxHeight())
                        Box(Modifier.weight(1f).height(LiveGuideMetrics.rulerHeight() + LiveGuideMetrics.RowGap + rowHeight * 2 + 60.dp)) {
                            TimetableFrame(2, null, ruler = { TimetableRuler(time, { now }, style, it.padding(start = stripFrom).testTag("ruler")) }) { whole ->
                                TimetableRows(list, whole, Modifier.nowLine(time, { now }, list, 2, stripFrom, style.accent, style.rtl)) {
                                    items(2) { at ->
                                        Row(Modifier.fillMaxWidth().height(rowHeight), Arrangement.spacedBy(LiveGuideMetrics.CellGap)) {
                                            Box(Modifier.testTag("channel$at")) { ChannelCell(channel(name), focused = false) }
                                            Box(Modifier.testTag("strip$at").weight(1f).fillMaxHeight()) {
                                                TimetableStrip(row, time, { now }, CellMarks(), style)
                                                if (at == 0) TimetableOutline(row, time, style)
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun box(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** The first and last pixel of the accent colour in line [y]. */
    private fun Bitmap.accent(y: Int): Pair<Int, Int> {
        val accent = MonoPalettes.of(MonoThemeId.EMERALD).accent.toArgb()
        val at = (0 until width).filter { getPixel(it, y) == accent }
        assertTrue("$case: accent in line $y", at.isNotEmpty())
        return at.first() to at.last() + 1
    }

    private fun checkAll(direction: LayoutDirection, name: String) {
        show(direction, name)
        val rtl = direction == LayoutDirection.Rtl
        for (zoom in listOf(75, 100, 125, 150)) for ((ago, left) in listOf(5 to 20, 2 to 5)) {
            case = Case(zoom, ago, left)
            rule.waitForIdle()
            val strip = box("strip0")
            assertEquals("$case: as wide as the list", box("list").width, box("channel0").width, 1f)
            assertEquals("$case: the ruler over the strips", strip.left, box("ruler").left, 1f)
            assertEquals("$case", strip.right, box("ruler").right, 1f)
            val picture = rule.onNodeWithTag("page").captureToImage().asAndroidBitmap().copy(Bitmap.Config.ARGB_8888, false)
            fun fromStart(x: Float) = if (rtl) picture.width - x else x
            val pane = TvPage.width(zoom).dp - edge * 2
            fun x(minutes: Float) = LiveGuideMetrics.stripShare(minutes / 90, pane) * picture.width

            val (a, b) = picture.accent(strip.center.y.toInt())
            assertEquals("$case: the way up starts over the outlined programme", x(10f + (left - ago) / 2f), fromStart((a + b) / 2f), 2f)
            val (c, d) = picture.accent((strip.bottom + box("strip1").top).toInt() / 2)
            assertEquals("$case: the line of now", x(10f), fromStart((c + d) / 2f), 2f)
            val (e, f) = picture.accent(box("ruler").center.y.toInt())
            assertTrue("$case: the pill of now stands over the strips", e >= strip.left - 1 && f <= strip.right + 1)
        }
    }

    @Test
    fun english() = checkAll(LayoutDirection.Ltr, "North")

    @Test
    @Config(qualifiers = "ar-rEG-ldrtl-w960dp-h540dp-xhdpi")
    fun arabic() = checkAll(LayoutDirection.Rtl, "الشمال")

    private fun lines(name: String): Int {
        val node = rule.onAllNodes(hasText(name, substring = true), useUnmergedTree = true).fetchSemanticsNodes().first()
        val found = ArrayList<TextLayoutResult>()
        node.config.getOrNull(SemanticsActions.GetTextLayoutResult)?.action?.invoke(found)
        return found.single().lineCount
    }

    @Test
    fun `a name that has room stays in one line`() {
        show(LayoutDirection.Ltr, "North Sports Premium 1")
        assertEquals(1, lines("North Sports Premium 1"))
    }

    @Test
    fun `a longer one takes two`() {
        val name = "North Sports Premium with a much longer name than that"
        show(LayoutDirection.Ltr, name)
        assertEquals(2, lines(name))
    }

    @Test
    fun `at every zoom the programmes have more dp than before the scale of 100 changed`() {
        fun strip(page: Float, channels: Float) = page - edge.value * 2 - LiveGuideMetrics.ListWidth.value - LiveGuideMetrics.ListGap.value - channels - LiveGuideMetrics.CellGap.value
        assertEquals(LiveGuideMetrics.ListWidth, LiveGuideMetrics.ChannelWidth)
        assertEquals(509f, strip(TvPage.width(100), LiveGuideMetrics.ChannelWidth.value), 1f)
        for (zoom in UiZoom.MIN..UiZoom.MAX step UiZoom.STEP) {
            val before = strip(960f / (UiZoom.factor(zoom) * 0.90f), 208f)
            assertTrue("$zoom", strip(TvPage.width(zoom), LiveGuideMetrics.ChannelWidth.value) >= before)
        }
    }
}
