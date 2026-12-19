package tv.own.owntv.ui.components.mono

import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoType

/**
 * The home page's heights at every UI Zoom and font size, on a 960 x 540 dp TV: the idle (compact)
 * hero, the expanded hero and the browse panel, none of them allowed to overlap the row or cut text.
 */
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
                val e = 0.01f

                // The row's focused card and the free space under it always fit, at both row tops.
                assertTrue(
                    "$at: focused card fits at the expanded row top",
                    layout.rowTopExpanded + layout.rowBlockHeight <= screen + e,
                )
                assertTrue(
                    "$at: focused card fits at the compact row top",
                    layout.rowTopCompact + layout.rowBlockHeight <= screen + e,
                )

                if (!layout.rowHiddenWhenCompact) {
                    // Compact: bar, title and metadata, the single button, no overlap.
                    val compactText = heroTextHeight(lines, layout.compactTitleLines, layout.compactDescriptionLines)
                    val compactButton = lines.button + spacing.sm.value * 2
                    assertTrue(
                        "$at: compact text under the bar",
                        screen - layout.textBottomCompact - compactText >= heroBarHeight(lines) + spacing.sm.value - e,
                    )
                    assertEquals(
                        "$at: compact text to button",
                        spacing.ml.value,
                        layout.textBottomCompact - layout.buttonsBottomCompact - compactButton,
                        e,
                    )
                    assertTrue(
                        "$at: compact button above the row with room",
                        screen - layout.buttonsBottomCompact <= layout.rowTopCompact - spacing.xl.value + e,
                    )
                }
                // Expanded: bar, synopsis, the two stacked buttons, in that order, above the row.
                val expandedText = heroTextHeight(lines, layout.expandedTitleLines, layout.expandedDescriptionLines)
                val stackedButtons = lines.button * 2 + spacing.sm.value * 3
                assertTrue(
                    "$at: expanded text under the bar",
                    screen - layout.textBottomExpanded - expandedText >= heroBarHeight(lines) + spacing.sm.value - e,
                )
                assertEquals(
                    "$at: expanded text to buttons",
                    spacing.ml.value,
                    layout.textBottomExpanded - layout.buttonsBottomExpanded - stackedButtons,
                    e,
                )
                if (!layout.rowHiddenWhenExpanded) {
                    assertTrue(
                        "$at: expanded buttons to row title",
                        screen - layout.buttonsBottomExpanded <= layout.rowTopExpanded - spacing.xxl.value + e,
                    )
                }
                // The idle hero is never taller than the expanded one: the row only moves up.
                assertTrue("$at: compact row top above the expanded", layout.rowTopCompact <= layout.rowTopExpanded + e)

                // Browse: text and progress bar above the row.
                val browseText = heroTextHeight(lines, layout.titleLines, layout.descriptionLines)
                assertTrue("$at: browse text top", screen - layout.textBottomBrowse - browseText >= spacing.sm.value - e)
                assertTrue(
                    "$at: progress above the row",
                    screen - layout.textBottomBrowse + spacing.sm.value + HERO_PROGRESS_HEIGHT.value <= layout.rowTopExpanded + e,
                )
            }
        }
    }

    @Test
    fun theDefaultKeepsEverything() {
        val layout = layout(UiZoom.DEFAULT, UiFontScale.DEFAULT)
        assertEquals(2, layout.compactTitleLines)
        assertEquals(0, layout.compactDescriptionLines)
        assertEquals(2, layout.expandedTitleLines)
        assertEquals(2, layout.expandedDescriptionLines)
        assertEquals(2, layout.titleLines)
        assertEquals(2, layout.descriptionLines)
        assertTrue(!layout.rowHiddenWhenCompact)
        assertTrue(layout.rowTopCompact < layout.rowTopExpanded)
    }

    /** Smallest, default and largest of both. */
    @Test
    fun theCornersGiveUpInOrder() {
        val zooms = listOf(UiZoom.MIN, UiZoom.DEFAULT, UiZoom.MAX)
        val fonts = listOf(UiFontScale.MIN, UiFontScale.DEFAULT, UiFontScale.MAX)
        val got = zooms.flatMap { zoom -> fonts.map { "$zoom/$it ${step(layout(zoom, it))}" } }
        assertEquals(
            // 4 is everything: compact title, expanded synopsis, browse synopsis, a peek. At 150%
            // zoom the screen is only 360 dp tall and even the idle title must give up its second line.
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
                    layout.rowTopExpanded + lines.heading + spacing.md.value + posterWithFocus + spacing.xl.value <= screen + 0.01f,
                )
            }
        }
    }

    private fun layout(zoom: Int, font: Int) = heroLayout(screen(zoom), lines(zoom, font))

    /** 4: everything. 3: shorter browse synopsis. 2: one-line compact title or shorter browse. 0: no idle row. */
    private fun step(layout: HeroLayout) = when {
        layout.rowHiddenWhenCompact -> 0
        layout.compactTitleLines == 1 -> 1
        layout.descriptionLines < 2 -> 2
        layout.expandedDescriptionLines < 2 -> 3
        else -> 4
    }

    private fun assertDescending(steps: List<Int>, at: String) =
        assertEquals(at, steps.sortedDescending(), steps)

}
