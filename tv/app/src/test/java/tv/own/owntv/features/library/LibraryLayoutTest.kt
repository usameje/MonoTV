package tv.own.owntv.features.library

import kotlin.math.ceil
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.components.mono.HeroLines
import tv.own.owntv.ui.components.mono.focusedRowHeight
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.hintRoom
import tv.own.owntv.ui.components.mono.peekRowTop
import tv.own.owntv.ui.shared.theme.MonoType

/** The Library's heights at every UI Zoom and font size, on a 1080p TV: nothing overlaps, and the row with focus is whole wherever it can be. */
class LibraryLayoutTest {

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
    fun `nothing overlaps at any setting`() {
        for (zoom in UiZoom.MIN..UiZoom.MAX step UiZoom.STEP) for (font in UiFontScale.MIN..UiFontScale.MAX step UiFontScale.STEP) for (tool in listOf(false, true)) {
            val at = "zoom $zoom, font $font, pill $tool"
            val lines = lines(zoom, font)
            val screen = TvPage.height(zoom)
            val layout = libraryLayout(screen, lines, tool)
            assertTrue("$at: page under the bar", layout.pageTop >= heroBarHeight(lines))
            assertTrue("$at: page under its pill", layout.contentTop >= layout.pageTop + if (tool) lines.button else 0f)
            assertTrue("$at: rows under the info", layout.rowTop > layout.contentTop + libraryInfoHeight(lines, layout.overviewLines))
            // The description only goes where the row with focus needs its place.
            val bottom = layout.rowTop + focusedRowHeight(lines) + hintRoom(lines.meta)
            assertTrue("$at: the row with focus is whole, or the description is gone", bottom <= screen || layout.overviewLines == 0)
        }
    }

    @Test
    fun `the description and a part of the next row are there at the usual size`() {
        val zoom = 100
        val lines = lines(zoom, 100)
        for (tool in listOf(false, true)) {
            val layout = libraryLayout(TvPage.height(zoom), lines, tool)
            assertEquals(if (tool) 1 else 2, layout.overviewLines)
            assertTrue(layout.rowTop <= peekRowTop(TvPage.height(zoom), lines))
        }
    }
}
