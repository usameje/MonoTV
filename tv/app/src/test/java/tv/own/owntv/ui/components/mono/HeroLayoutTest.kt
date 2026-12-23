package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.mono.MONO_TV_DEFAULT_ZOOM
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.features.vod.mono.gridBelowHeroDp
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoType

/**
 * The home page's heights at every UI Zoom and font size, on a 1080p TV: the idle (compact)
 * hero, the expanded hero and the browse panel, none of them allowed to overlap the row or cut text.
 */
class HeroLayoutTest {
    private val zooms = UiZoom.MIN..UiZoom.MAX step UiZoom.STEP
    private val fonts = UiFontScale.MIN..UiFontScale.MAX step UiFontScale.STEP
    private val spacing = MonoSpacing()

    private fun screen(zoom: Int) = TvPage.height(zoom)

    private fun lines(zoom: Int, font: Int): HeroLines {
        val density = 2f * TvPage.scale(zoom)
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
        val e = 0.01f
        for (zoom in zooms) {
            for (font in fonts) {
                val at = "zoom $zoom, font $font"
                val screen = screen(zoom)
                val lines = lines(zoom, font)
                val layout = heroLayout(screen, lines)
                // States 1 and 2 share the row position; the hero image is 62% high, or taller only when state 2 needs it.
                assertEquals("$at: states 1 and 2 share the row top", layout.rowTopExpanded, layout.rowTopCompact, e)
                assertTrue("$at: hero is at least 62%", layout.rowTopExpanded >= screen * HERO_HEIGHT_FRACTION - e)
                // State 2 (the tallest featured state): top bar, 40dp, content, inset, all above the row.
                val content = heroTextHeight(lines, heroTitleBlock(), layout.overviewLines) + heroButtonsHeight(stacked = true)
                val top = screen - layout.contentBottomFeatured - content
                assertTrue("$at: >= 40dp under the bar", top >= heroBarHeight(lines) + 40f - e)
                assertEquals("$at: content ends above the dots", layout.rowTopExpanded - HERO_CONTENT_BOTTOM_INSET.value, screen - layout.contentBottomFeatured, e)
                assertTrue("$at: dots sit on the image's lower edge", layout.dotsBottom + HERO_DOTS_SIZE.value <= screen - layout.rowTopExpanded + HERO_CONTENT_BOTTOM_INSET.value)
                // State 3.
                assertTrue("$at: focused card fits at browse row top", layout.rowTopBrowse + layout.rowBlockHeight <= screen + e)
                assertTrue("$at: browse row top <= featured", layout.rowTopBrowse <= layout.rowTopExpanded + e)
                val browseText = heroTextHeight(lines, heroTitleBlock(), layout.browseOverviewLines) + HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value
                val browseTop = screen - layout.contentBottomBrowse - browseText
                // At the largest zoom and font the focused card wins over the text's top margin.
                if (layout.rowTopBrowse < screen - layout.rowBlockHeight - e) {
                    assertTrue("$at: browse text under the top margin", browseTop >= spacing.tvSafeVertical.value - e)
                }
                assertEquals("$at: browse text to row", HERO_BROWSE_ROW_GAP.value, layout.rowTopBrowse - (screen - layout.contentBottomBrowse), e)
            }
        }
    }

    @Test
    fun theDefaultKeepsTwoOverviewLinesAtSeventyFivePercent() {
        for (zoom in listOf(MONO_TV_DEFAULT_ZOOM)) {
            val screen = screen(zoom)
            val layout = heroLayout(screen, lines(zoom, UiFontScale.DEFAULT))
            assertTrue("zoom $zoom: hero within 62-75%", layout.rowTopExpanded / screen in 0.62f..0.75f + 0.001f)
            assertTrue("zoom $zoom: state 2 overview", layout.overviewLines >= 2)
            assertEquals("zoom $zoom: state 3 overview", 2, layout.browseOverviewLines)
            val browseFrac = layout.rowTopBrowse / screen
            assertTrue("zoom $zoom browseFrac=$browseFrac", browseFrac in 0.45f..0.49f)
        }
    }

    @Test
    fun lessSpaceNeverGivesMore() {
        for (zoom in zooms) {
            val row = fonts.map { layout(zoom, it) }
            assertDescending(row.map { it.overviewLines }, "zoom $zoom overview")
            assertDescending(row.map { it.browseOverviewLines }, "zoom $zoom browse")
        }
        for (font in fonts) {
            val col = zooms.map { layout(it, font) }
            assertDescending(col.map { it.overviewLines }, "font $font overview")
            assertDescending(col.map { it.browseOverviewLines }, "font $font browse")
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
            }
        }
    }

    /** The grid card height at [zoom], as the grid computes it. */
    private fun gridCardHeight(zoom: Int): Float {
        val width = TvPage.width(zoom)
        return gridFit(width - spacing.tvSafeHorizontal.value * 2, CardSizes.homePosterWidth.value, spacing.lg.value).cardHeight
    }

    @Test
    fun gridHeroKeepsTheHubGapsAndGivesWayBeforeThem() {
        val e = 0.01f
        for (zoom in zooms) {
            for (font in fonts) {
                val at = "zoom $zoom, font $font"
                val screen = screen(zoom)
                val lines = lines(zoom, font)
                val below = gridBelowHeroDp(lines, gridCardHeight(zoom))
                val hub = heroLayout(screen, lines)
                val grid = heroLayoutUnderBar(screen, lines, below)
                val text = heroTextHeight(lines, grid.titleSlot, grid.browseOverviewLines) +
                    HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value
                val textTop = screen - grid.contentBottomBrowse - text
                assertTrue("$at: the hub hero's gap under the bar", textTop >= heroBarHeight(lines) + spacing.heroBarGap.value - e)
                assertTrue("$at: rows never above the hub's", grid.rowTopBrowse >= hub.rowTopBrowse - e)
                assertEquals("$at: the hub's row gap from the text to the rows", grid.rowTopBrowse - spacing.rowGap.value, screen - grid.contentBottomBrowse, e)
                assertTrue("$at: the slot only shrinks", grid.titleSlot <= HERO_TITLE_SLOT.value + e)
                if (grid.browseOverviewLines > 0) {
                    assertTrue("$at: one card row fits", grid.rowTopBrowse + below <= screen + e)
                }
            }
        }
        val screen = screen(MONO_TV_DEFAULT_ZOOM)
        val lines = lines(MONO_TV_DEFAULT_ZOOM, UiFontScale.DEFAULT)
        val below = gridBelowHeroDp(lines, gridCardHeight(MONO_TV_DEFAULT_ZOOM))
        val grid = heroLayoutUnderBar(screen, lines, below)
        assertEquals("default: the hub's 2-line overview", 2, grid.browseOverviewLines)
        assertTrue("default: one full card row", grid.rowTopBrowse + below <= screen)
        assertEquals("default: the hub's whole title slot", HERO_TITLE_SLOT.value, grid.titleSlot, e)
        // One step larger the hint bar's strip takes room from the slot; logo and title keep at least one full title line.
        val larger = MONO_TV_DEFAULT_ZOOM + UiZoom.STEP * 2
        val tight = heroLayoutUnderBar(screen(larger), lines(larger, UiFontScale.DEFAULT), gridBelowHeroDp(lines(larger, UiFontScale.DEFAULT), gridCardHeight(larger)))
        assertEquals("$larger: a one-line title slot", lines(larger, UiFontScale.DEFAULT).title * HERO_TITLE_SCALE, tight.titleSlot, e)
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

    private fun assertDescending(steps: List<Int>, at: String) =
        assertEquals(at, steps.sortedDescending(), steps)
}
