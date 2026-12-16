package tv.own.owntv.ui.components.mono

import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoType

/** The home page's heights at every UI Zoom and font size, on a 960 x 540 dp TV. */
class HeroLayoutTest {
    private val zooms = UiZoom.MIN..UiZoom.MAX step UiZoom.STEP
    private val fonts = UiFontScale.MIN..UiFontScale.MAX step UiFontScale.STEP
    private val spacing = MonoSpacing()

    private fun screen(zoom: Int) = 540f / UiZoom.factor(zoom)

    private fun lines(zoom: Int, font: Int): HeroLines {
        val density = 2f * UiZoom.factor(zoom)
        fun line(sp: Float) = ceil(sp * UiFontScale.factor(font) * density) / density
        return HeroLines(
            heading = line(MonoType.Tv.heading.lineHeight.value),
            title = line(MonoType.Tv.title.lineHeight.value),
            body = line(MonoType.Tv.body.lineHeight.value),
            label = line(MonoType.Tv.label.lineHeight.value),
        )
    }

    @Test
    fun focusedRowAndPanelTextFitAtEverySetting() {
        for (zoom in zooms) {
            for (font in fonts) {
                val at = "zoom $zoom, font $font"
                val screen = screen(zoom)
                val lines = lines(zoom, font)
                val layout = heroLayout(screen, lines)
                val text = heroTextHeight(lines, layout.titleLines, layout.descriptionLines)

                assertTrue("$at: focused card", layout.panel + focusedRowHeight(lines) <= screen + 0.01f)
                assertTrue("$at: panel text top", layout.panel - layout.browseTextBottom - text >= spacing.sm.value - 0.01f)
                // The progress bar sits under the text.
                assertTrue(
                    "$at: progress bar",
                    layout.browseTextBottom >= spacing.md.value + HERO_PROGRESS_HEIGHT.value,
                )
                val bar = spacing.tvSafeVertical.value + lines.label + spacing.sm.value * 2
                assertTrue("$at: featured text under the bar", layout.featured - layout.featuredTextBottom - text >= bar)
                assertTrue("$at: featured height", layout.featured <= screen)
                if (layout.nextRowPeeks) {
                    val next = spacing.rowGap.value + lines.heading + spacing.md.value + NEXT_ROW_PEEK.value
                    assertTrue("$at: next row", layout.panel + focusedRowHeight(lines) + next <= screen + 0.01f)
                }
            }
        }
    }

    @Test
    fun theDefaultKeepsEverything() {
        val layout = layout(UiZoom.DEFAULT, UiFontScale.DEFAULT)
        // Half the screen, less what rounding lines to pixels takes from the next row's peek.
        assertEquals(300f, layout.panel, 2f)
        assertEquals(2, layout.titleLines)
        assertEquals(2, layout.descriptionLines)
        assertTrue(layout.nextRowPeeks)
        assertEquals(layout.featuredTextBottom, layout.browseTextBottom, 0.01f)
    }

    /** Smallest, default and largest of both. */
    @Test
    fun theCornersGiveUpInOrder() {
        val zooms = listOf(UiZoom.MIN, UiZoom.DEFAULT, UiZoom.MAX)
        val fonts = listOf(UiFontScale.MIN, UiFontScale.DEFAULT, UiFontScale.MAX)
        val got = zooms.flatMap { zoom -> fonts.map { "$zoom/$it ${step(layout(zoom, it))}" } }
        assertEquals(
            // 4 is everything; see step(). At 150% zoom the screen is only 360 dp tall.
            listOf(
                "50/60 4", "50/100 4", "50/140 4",
                "90/60 4", "90/100 4", "90/140 3",
                "150/60 1", "150/100 1", "150/140 0",
            ),
            got,
        )
    }

    @Test
    fun lessSpaceNeverGivesMore() {
        for (zoom in zooms) assertDescending(fonts.map { step(layout(zoom, it)) }, "zoom $zoom")
        for (font in fonts) assertDescending(zooms.map { step(layout(it, font)) }, "font $font")
    }

    private fun layout(zoom: Int, font: Int) = heroLayout(screen(zoom), lines(zoom, font))

    /** 4: everything. 3 and 2: a shorter description. 1: no next row. 0: a one-line title too. */
    private fun step(layout: HeroLayout) = when {
        layout.titleLines == 1 -> 0
        !layout.nextRowPeeks -> 1
        else -> 2 + layout.descriptionLines
    }

    private fun assertDescending(steps: List<Int>, at: String) =
        assertEquals(at, steps.sortedDescending(), steps)
}
