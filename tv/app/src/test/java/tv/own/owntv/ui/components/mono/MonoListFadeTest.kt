package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Dp at the normal zoom, as numbers. */
class MonoListFadeTest {
    private fun rows(vararg heights: Float): List<ClosedFloatingPointRange<Float>> {
        var top = 0f
        return heights.map { (top..top + it).also { _ -> top += it } }
    }

    private fun cut(vararg heights: Float) = rowsCut(rows(*heights), viewport = 240f, least = 72f, all = 96f)

    @Test
    fun aThinStripOfTheNextRowIsNotShown() {
        assertEquals("a poster row leaves 10 dp", 230f, cut(230f, 230f))
        assertEquals("only the next title would show", 200f, cut(200f, 230f))
    }

    @Test
    fun aUsefulPartOfTheNextRowIsShown() {
        assertEquals("under the category chips", 240f, cut(102f, 230f))
        assertEquals("everything fits", 240f, cut(102f, 102f))
        assertEquals("the focused row alone is never cut", 240f, cut(300f))
    }

    @Test
    fun aRowComingInOpensStepByStep() {
        val cuts = (200 downTo 100 step 5).map { cut(it.toFloat(), 230f) - it }
        assertEquals("never less while more of it is there", cuts.sorted(), cuts)
    }

    @Test
    fun aRowThatWouldRestWithItsTitleAloneOpensOnlyOnTheWay() {
        fun shown(row: Float, scrolled: Float): Float {
            val rows = rows(row, 230f).map { it.start - scrolled..it.endInclusive - scrolled }
            val from = peekFrom(rows, viewport = 240f, lead = 0f, least = 72f, all = 96f)
            return rowsCut(rows, viewport = 240f, least = from, all = from + 24f) - rows.last().start
        }
        assertEquals("80 dp are left at rest: nothing", 0f, shown(160f, 0f), 0.01f)
        val opening = (0..40).map { shown(160f, it.toFloat()) }
        assertEquals("step by step while it comes", opening.sorted(), opening)
        assertTrue("never at once", opening.zipWithNext().all { (a, b) -> b - a < 12f })
        assertEquals("then all there is room for", 104f, shown(160f, 24f), 0.01f)
        assertEquals("96 dp are left at rest: all of them", 96f, shown(144f, 0f), 0.01f)
        assertEquals("a page whose rows rest lower", 80f, peekFrom(rows(152f, 230f), 240f, lead = 8f, least = 72f, all = 96f), 0.01f)
    }

    @Test
    fun scrolledCardsLeaveRoomUnderThePills() {
        val fade = topFade(clear = 4f, fade = 24f, scrolled = 98f, fadeIn = 16f, focusedTop = 32f)
        assertEquals(EdgeFade(edge = 4f, end = 28f, alpha = 1f), fade)
        assertEquals("the list at its start has no fade", 0f, topFade(4f, 24f, 0f, 16f, 2f).alpha)
    }

    @Test
    fun aFocusedCardIsNeverFaded() {
        for (top in 0..40) assertTrue(topFade(4f, 24f, 50f, 16f, top.toFloat()).run { edge <= top && end <= top })
        for (bottom in 100..260) {
            val fade = bottomFade(viewport = 188f, fade = 24f, left = 50f, fadeIn = 16f, focusedBottom = bottom.toFloat())
            assertTrue(fade.end >= minOf(bottom.toFloat(), 188f))
        }
    }

    @Test
    fun aFocusedFilmOrSeriesIsNeitherCutNorFaded() {
        // Movies and Series: 12 dp free under the pills, a 168 dp card growing 6 dp each way.
        for (viewport in 180..500) {
            val top = cardTop(size = 168f, viewport = viewport.toFloat(), room = 6f)
            assertTrue("cut below at $viewport", top + 168f + 6f <= viewport)
            if (viewport < 192) continue
            assertTrue("cut above at $viewport", top >= 6f)
            assertTrue("faded at $viewport", topFade(12f, 24f, 500f, 16f, top - 6f).end <= top - 6f)
        }
        assertEquals("a third down where there is room", 120f, cardTop(168f, 400f, 6f), 0.01f)
    }

    @Test
    fun theEndOfAListIsNotFaded() {
        assertEquals(0f, bottomFade(188f, 24f, left = 0f, fadeIn = 16f, focusedBottom = null).alpha)
        assertEquals(EdgeFade(edge = 188f, end = 164f, alpha = 1f), bottomFade(188f, 24f, left = 40f, fadeIn = 16f, focusedBottom = null))
    }
}
