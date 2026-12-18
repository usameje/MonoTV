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
            meta = line(MonoType.Tv.meta.lineHeight.value),
            cardTitle = line(MonoType.Tv.cardTitle.lineHeight.value),
            button = line(MonoType.Tv.button.lineHeight.value),
            tab = line(MonoType.Tv.label.lineHeight.value),
        )
    }

    @Test
    fun rowAndTextFitAtEverySetting() {
        for (zoom in zooms) {
            for (font in fonts) {
                val at = "zoom $zoom, font $font"
                val screen = screen(zoom)
                val lines = lines(zoom, font)
                val layout = heroLayout(screen, lines)
                val text = heroTextHeight(lines, layout.titleLines, layout.descriptionLines)
                val button = lines.button + spacing.sm.value * 2
                val e = 0.01f

                assertTrue(
                    "$at: focused card and space under it",
                    layout.rowTop + focusedRowHeight(lines) + spacing.xl.value <= screen + e,
                )
                // Featured: bar, text, buttons, in that order, without touching.
                assertTrue(
                    "$at: text under the bar",
                    screen - layout.textBottomFeatured - text >= heroBarHeight(lines) + spacing.sm.value - e,
                )
                assertEquals(
                    at,
                    spacing.ml.value,
                    layout.textBottomFeatured - layout.buttonsBottom - button,
                    e,
                )
                if (!layout.rowHiddenWhenFeatured) {
                    assertTrue(
                        "$at: buttons to row title",
                        screen - layout.buttonsBottom <= layout.rowTop - spacing.xxl.value + e,
                    )
                    assertEquals(at, layout.textBottomFeatured, layout.textBottomBrowse, e)
                }
                // Browse: text and progress bar above the row.
                assertTrue("$at: browse text top", screen - layout.textBottomBrowse - text >= spacing.sm.value - e)
                assertTrue(
                    "$at: progress above the row",
                    screen - layout.textBottomBrowse + spacing.sm.value + HERO_PROGRESS_HEIGHT.value <= layout.rowTop + e,
                )
            }
        }
    }

    @Test
    fun theDefaultKeepsEverything() {
        val layout = layout(UiZoom.DEFAULT, UiFontScale.DEFAULT)
        assertEquals(2, layout.titleLines)
        assertEquals(2, layout.descriptionLines)
        assertTrue(!layout.rowHiddenWhenFeatured)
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
                "150/60 0", "150/100 0", "150/140 0",
            ),
            got,
        )
    }

    @Test
    fun lessSpaceNeverGivesMore() {
        for (zoom in zooms) assertDescending(fonts.map { step(layout(zoom, it)) }, "zoom $zoom")
        for (font in fonts) assertDescending(zooms.map { step(layout(it, font)) }, "font $font")
    }

    @Test
    fun focusedHomePosterFitsWithBottomMarginAtEverySetting() {
        assertEquals(CardSizes.homePosterHeight * 2, CardSizes.homePosterWidth * 3)
        val posterWithFocus = CardSizes.homePosterHeight.value * (1 + (CardSizes.FOCUS_SCALE - 1) / 2)
        for (zoom in zooms) {
            for (font in fonts) {
                val screen = screen(zoom)
                val lines = lines(zoom, font)
                val layout = heroLayout(screen, lines)
                assertTrue(
                    "zoom $zoom, font $font: home poster row fits with bottom margin",
                    layout.rowTop + lines.heading + spacing.md.value + posterWithFocus + spacing.xl.value <= screen + 0.01f,
                )
            }
        }
    }

    private fun layout(zoom: Int, font: Int) = heroLayout(screen(zoom), lines(zoom, font))

    /** 4: everything. 3 and 2: a shorter description. 1: a one-line title. 0: no row when featured. */
    private fun step(layout: HeroLayout) = when {
        layout.rowHiddenWhenFeatured -> 0
        layout.titleLines == 1 -> 1
        else -> 2 + layout.descriptionLines
    }

    private fun assertDescending(steps: List<Int>, at: String) =
        assertEquals(at, steps.sortedDescending(), steps)

}
