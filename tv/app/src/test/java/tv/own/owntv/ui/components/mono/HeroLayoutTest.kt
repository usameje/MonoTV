package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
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
                assertCompactAndExpandedFit(at, screen, lines, layout)
                assertBrowseFits(at, screen, lines, layout)
            }
        }
    }

    private fun assertCompactAndExpandedFit(at: String, screen: Float, lines: HeroLines, layout: HeroLayout) {
        val e = 0.01f
        assertTrue("$at: expanded row top stays inside viewport", layout.rowTopExpanded < screen)
        assertTrue("$at: focused card fits at compact row top", layout.rowTopCompact + layout.rowBlockHeight <= screen + e)
        if (!layout.rowHiddenWhenCompact) {
            val compactText = heroTextHeight(lines, layout.compactTitleLines, layout.compactDescriptionLines)
            val compactButton = lines.button + spacing.sm.value * 2
            assertTrue(
                "$at: compact text under bar",
                screen - layout.textBottomCompact - compactText >= heroBarHeight(lines) + spacing.sm.value - e,
            )
            assertEquals("$at: compact text to button", spacing.ml.value, layout.textBottomCompact - layout.buttonsBottomCompact - compactButton, e)
            assertTrue("$at: compact button above row", screen - layout.buttonsBottomCompact <= layout.rowTopCompact - spacing.xl.value + e)
        }
        val expandedText = heroTextHeight(lines, layout.expandedTitleLines, layout.expandedDescriptionLines)
        val stackedButtons = (lines.button + spacing.sm.value * 2) * 2 + spacing.sm.value
        assertTrue(
            "$at: expanded text under bar",
            screen - layout.textBottomExpanded - expandedText >= heroBarHeight(lines) + spacing.sm.value - e,
        )
        assertEquals(
            "$at: expanded text to buttons",
            HERO_EXPANDED_TEXT_TO_BUTTONS_GAP.value,
            layout.textBottomExpanded - layout.buttonsBottomExpanded - stackedButtons,
            e,
        )
        if (!layout.rowHiddenWhenExpanded) {
            assertTrue("$at: expanded buttons to row title", screen - layout.buttonsBottomExpanded <= layout.rowTopExpanded - spacing.xl.value + e)
        }
        assertTrue("$at: compact row top <= expanded", layout.rowTopCompact <= layout.rowTopExpanded + e)
    }

    private fun assertBrowseFits(at: String, screen: Float, lines: HeroLines, layout: HeroLayout) {
        val e = 0.01f
        assertTrue("$at: focused card fits at browse row top", layout.rowTopBrowse + layout.rowBlockHeight <= screen + e)
        assertTrue("$at: browse row top <= expanded", layout.rowTopBrowse <= layout.rowTopExpanded + e)
        val browseText = heroTextHeight(lines, layout.titleLines, layout.descriptionLines)
        assertTrue("$at: browse text top margin >= sm", layout.textTopBrowse >= spacing.sm.value - e)
        assertTrue("$at: browse text top margin <= safe vertical", layout.textTopBrowse <= spacing.tvSafeVertical.value + e)
        val browseBottom = layout.textTopBrowse + browseText + HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + spacing.sm.value
        assertTrue("$at: browse preview + progress above row", browseBottom <= layout.rowTopBrowse + e)
    }

    @Test
    fun theDefaultKeepsEverythingAndProportionalRegions() {
        val defaultLayout = layout(UiZoom.DEFAULT, UiFontScale.DEFAULT)
        assertEquals(2, defaultLayout.expandedTitleLines)
        assertEquals(2, defaultLayout.expandedDescriptionLines)
        for (zoom in listOf(UiZoom.DEFAULT, 100)) {
            val screen = screen(zoom)
            val lines = lines(zoom, UiFontScale.DEFAULT)
            val layout = heroLayout(screen, lines)
            assertEquals(2, layout.compactTitleLines)
            assertEquals(0, layout.compactDescriptionLines)
            assertEquals(2, layout.titleLines)
            assertEquals(2, layout.descriptionLines)
            assertTrue(!layout.rowHiddenWhenCompact)
            assertTrue(layout.rowTopCompact < layout.rowTopExpanded)
            // Compact row sits cleanly in ~52–56% of viewport height (room under bar + peek of row 2).
            val compactFrac = layout.rowTopCompact / screen
            assertTrue("zoom $zoom compactFrac=$compactFrac", compactFrac in 0.52f..0.56f)
            // Expanded row sits at ~70–72% of viewport height so row 1 peeks cleanly beneath the trailer.
            val expandedFrac = layout.rowTopExpanded / screen
            assertTrue("zoom $zoom expandedFrac=$expandedFrac", expandedFrac in 0.70f..0.72f)
            // Browse row sits cleanly in ~45–49% of viewport height for preview breathing room and clean next-row peek.
            val browseFrac = layout.rowTopBrowse / screen
            assertTrue("zoom $zoom browseFrac=$browseFrac", browseFrac in 0.45f..0.49f)
            assertEquals(spacing.tvSafeVertical.value, layout.textTopBrowse, 0.01f)
            val browsePreviewBottom = layout.textTopBrowse +
                heroTextHeight(lines, layout.titleLines, layout.descriptionLines) +
                HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value
            assertTrue("zoom $zoom clear gap in browse", layout.rowTopBrowse - browsePreviewBottom >= spacing.lg.value)
        }
    }

    /** Smallest, default and largest of both. */
    @Test
    fun theCornersGiveUpInOrder() {
        val zooms = listOf(UiZoom.MIN, UiZoom.DEFAULT, UiZoom.MAX)
        val fonts = listOf(UiFontScale.MIN, UiFontScale.DEFAULT, UiFontScale.MAX)
        val got = zooms.flatMap { zoom -> fonts.map { "$zoom/$it ${step(layout(zoom, it))}" } }
        assertEquals(
            listOf(
                "50/60 4", "50/100 4", "50/140 4",
                "90/60 4", "90/100 4", "90/140 4",
                "150/60 0", "150/100 0", "150/140 0",
            ),
            got,
        )
    }

    @Test
    fun lessSpaceNeverGivesMore() {
        for (zoom in zooms) {
            val row = fonts.map { layout(zoom, it) }
            assertDescending(row.map(::step), "zoom $zoom step")
            assertDescending(row.map { it.compactTitleLines }, "zoom $zoom compactTitle")
            assertDescending(row.map { it.expandedTitleLines + it.expandedDescriptionLines }, "zoom $zoom expanded")
            assertDescending(row.map { it.titleLines + it.descriptionLines }, "zoom $zoom browse")
        }
        for (font in fonts) {
            val col = zooms.map { layout(it, font) }
            assertDescending(col.map(::step), "font $font step")
            assertDescending(col.map { it.compactTitleLines }, "font $font compactTitle")
            assertDescending(col.map { it.expandedTitleLines + it.expandedDescriptionLines }, "font $font expanded")
            assertDescending(col.map { it.titleLines + it.descriptionLines }, "font $font browse")
        }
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
                    "zoom $zoom, font $font: home poster row fits with bottom margin in browse",
                    layout.rowTopBrowse + lines.heading + spacing.md.value + posterWithFocus + spacing.xl.value <= screen + 0.01f,
                )
                assertTrue(
                    "zoom $zoom, font $font: home poster row fits with bottom margin in compact",
                    layout.rowTopCompact + lines.heading + spacing.md.value + posterWithFocus + spacing.xl.value <= screen + 0.01f,
                )
            }
        }
    }

    @OptIn(ExperimentalFoundationApi::class)
    @Test
    fun startAlignedBringIntoViewAlignsToStartPaddingInLtrAndRtl() {
        val ltr = StartAlignedBringIntoViewSpec(startPaddingPx = 96f, rtl = false)
        assertEquals(0f, ltr.calculateScrollDistance(offset = 96f, size = 400f, containerSize = 1920f), 0.01f)
        assertEquals(440f, ltr.calculateScrollDistance(offset = 536f, size = 400f, containerSize = 1920f), 0.01f)
        assertEquals(-96f, ltr.calculateScrollDistance(offset = 0f, size = 400f, containerSize = 1920f), 0.01f)

        val rtl = StartAlignedBringIntoViewSpec(startPaddingPx = 96f, rtl = true)
        assertEquals(0f, rtl.calculateScrollDistance(offset = 1424f, size = 400f, containerSize = 1920f), 0.01f)
        assertEquals(-440f, rtl.calculateScrollDistance(offset = 984f, size = 400f, containerSize = 1920f), 0.01f)
    }

    private fun layout(zoom: Int, font: Int) = heroLayout(screen(zoom), lines(zoom, font))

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
