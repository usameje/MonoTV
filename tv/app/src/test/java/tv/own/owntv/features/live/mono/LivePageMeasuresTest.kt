package tv.own.owntv.features.live.mono

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FOCUS_ROOM
import tv.own.owntv.ui.components.mono.hintRoom
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeId

/** What the Live page shows under its pills, and what its hero has room for, on a 1080p TV. */
class LivePageMeasuresTest {
    private val spacing = MonoSpacing()

    private fun page(zoom: Int) = TvPage.height(zoom)

    /** From the pills' lower edge to the screen's. */
    private fun underPills(zoom: Int) = page(zoom) * (1 - TOP_PILLS) - PILLS - spacing.sm.value

    private fun cards(room: Float) =
        CardRows(room, CardSizes.liveChannelHeight.value, spacing.lg.value, GRID_TOP.value, FOCUS_ROOM.value)

    private fun cards(zoom: Int) = cards(underPills(zoom) - hintRoom(META))

    private fun hero(zoom: Int) = page(zoom) * TOP_PILLS - spacing.lg.value - TABS_END

    @Test
    fun `two whole rows of cards at the normal zoom`() {
        assertEquals(2, cards(100).whole)
        assertEquals("one step larger", 2, cards(110).whole)
    }

    @Test
    fun `walking down and up keeps whole rows, and never cuts the focused card`() {
        val step = CardSizes.liveChannelHeight.value + spacing.lg.value
        for (zoom in UiZoom.MIN..UiZoom.MAX step UiZoom.STEP) {
            val rows = cards(zoom)
            var at = GRID_TOP.value
            for (key in listOf(1, 1, 1, 1, -1, -1, -1, -1)) {
                at += key * step
                at -= rows.scrollFor(at)
                assertTrue("$zoom: above", at - FOCUS_ROOM.value >= 0f)
                assertTrue("$zoom: below", at + CardSizes.liveChannelHeight.value + FOCUS_ROOM.value <= rows.room || rows.whole == 1)
                assertEquals("$zoom: a row begins at the top", 0f, (at - GRID_TOP.value) % step, 0.01f)
                assertTrue("$zoom: the next row is there for the next key", at + step < rows.room)
            }
        }
    }

    @Test
    fun `the end of the list shows whole rows too`() {
        val rows = cards(100)
        val lastTop = rows.room - rows.foot - CardSizes.liveChannelHeight.value
        assertEquals(GRID_TOP.value + CardSizes.liveChannelHeight.value + spacing.lg.value, lastTop, 0.01f)
    }

    @Test
    fun `as many categories as channels, and one more where it has room`() {
        fun categories(zoom: Int): Pair<Int, Int> {
            val under = underPills(zoom) - RULER - LiveGuideMetrics.RowGap.value
            val table = (under - hintRoom(META)).toInt()
            return categoryRowsFit(table, (under - spacing.tvSafeVertical.value).toInt(), row = 44, gap = 4, arrow = 12) to
                WholeRows(table, row = 44, gap = 4, rows = 100, last = 0).fit
        }
        assertEquals("at the normal zoom", 6 to 6, categories(100))
        // Room for 6 rows and 40 dp more: the 7th and its arrow would need 60.
        assertEquals(6, categoryRowsFit(timetable = 300, list = 328, row = 44, gap = 4, arrow = 12))
        assertEquals("clear room for one more", 7, categoryRowsFit(timetable = 322, list = 350, row = 44, gap = 4, arrow = 12))
        for (zoom in UiZoom.MIN..UiZoom.MAX step UiZoom.STEP) categories(zoom).let { (list, table) -> assertTrue("$zoom: $list, $table", list - table in 0..1) }
    }

    @Test
    fun `the focused category stands in the middle until the list ends`() {
        assertEquals(listOf(0, 0, 0, 1, 2, 3, 4, 4, 4, 4), (0..9).map { firstCategoryFor(it, fit = 6, count = 10) })
        assertEquals("a short list stands still", 0, firstCategoryFor(3, fit = 6, count = 4))
    }

    @Test
    fun `six whole channels of the timetable at the normal zoom`() {
        val room = underPills(100) - hintRoom(META) - RULER - LiveGuideMetrics.RowGap.value
        assertEquals(6, WholeRows(room.toInt(), row = 44, gap = 4, rows = 100, last = 0).fit)
    }

    @Test
    fun `the hero stays under the tabs and gives up description lines first`() {
        assertEquals(2, LiveHeroMeasures.aboutLines(hero(100), BODY))
        assertEquals(1, LiveHeroMeasures.aboutLines(hero(120), BODY))
        assertEquals(0, LiveHeroMeasures.aboutLines(hero(135), BODY))
        assertEquals("never less than none", 0, LiveHeroMeasures.aboutLines(10f, BODY))
    }

    @Test
    fun `text over the brightest picture stays readable`() {
        for (theme in MonoThemeId.entries) {
            val colors = MonoPalettes.of(theme)
            fun contrast(text: Color, x: Float, y: Float): Float {
                val page = colors.background
                val under = page.copy(alpha = LiveScrim.DOWN.at(y)).compositeOver(page.copy(alpha = LiveScrim.SIDE.at(x)).compositeOver(Color.White))
                return (text.luminance() + 0.05f) / (under.luminance() + 0.05f)
            }
            for (y in listOf(0.13f, 0.2f, 0.26f, 0.32f)) {
                for (x in listOf(0.05f, 0.2f, 0.4f, 0.44f)) assertTrue("$theme quiet text at $x, $y: ${contrast(colors.onSurfaceMuted, x, y)}", contrast(colors.onSurfaceMuted, x, y) >= 4.5f)
                assertTrue("$theme the name at $y", contrast(colors.onBackground, 0.55f, y) >= 4.5f)
            }
            for (x in listOf(0.05f, 0.5f, 0.95f)) for (y in listOf(TOP_PILLS, 0.45f)) assertTrue("$theme pills at $x", contrast(colors.onBackground, x, y) >= 4.5f)
        }
    }

    private fun List<Pair<Float, Float>>.at(place: Float): Float {
        val next = indexOfFirst { it.first >= place }.takeIf { it > 0 } ?: return if (place <= 0f) first().second else last().second
        val (from, a) = this[next - 1]
        val (to, b) = this[next]
        return a + (b - a) * (place - from) / (to - from)
    }

    private companion object {
        /** The category pill with its count badge. */
        const val PILLS = 44f
        const val META = 20f
        const val BODY = 21f

        /** The tabs' lower edge: the safe edge and a 24 dp icon with 8 dp around it. */
        const val TABS_END = 67f
        const val RULER = 21f
    }
}
