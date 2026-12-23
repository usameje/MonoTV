package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The arrows in the card grid: headings and short rows never swallow a press. */
class LiveGridStepsTest {
    // H 1 2 3 4 / 5 6 / H 8 / H H 11 12 13
    private val grid = LiveGridSteps(14, 4, intArrayOf(0, 7, 9, 10))

    private fun LiveGridSteps.to(from: Int, move: GridMove) = (step(from, move) as? GridStep.To)?.index

    @Test
    fun `down goes into a short row and over headings`() {
        assertEquals(5, grid.to(1, GridMove.DOWN))
        assertEquals("the short row's last card", 6, grid.to(4, GridMove.DOWN))
        assertEquals("over one heading", 8, grid.to(6, GridMove.DOWN))
        assertEquals("over two in a row", 11, grid.to(8, GridMove.DOWN))
        assertEquals(GridStep.Stay, grid.step(12, GridMove.DOWN))
    }

    @Test
    fun `up comes back the same way and leaves above the first row`() {
        assertEquals(8, grid.to(13, GridMove.UP))
        assertEquals(5, grid.to(8, GridMove.UP))
        assertEquals(2, grid.to(6, GridMove.UP))
        assertEquals(GridStep.Above, grid.step(3, GridMove.UP))
        assertEquals(GridStep.Above, LiveGridSteps(9, 4).step(2, GridMove.UP))
    }

    @Test
    fun `sideways stays in the row and leaves to the pills from its first card`() {
        assertEquals(2, grid.to(1, GridMove.END))
        assertEquals(GridStep.Stay, grid.step(4, GridMove.END))
        assertEquals("the end of a short row", GridStep.Stay, grid.step(6, GridMove.END))
        assertEquals(5, grid.to(6, GridMove.START))
        assertEquals(GridStep.Start, grid.step(5, GridMove.START))
        assertEquals(GridStep.Start, grid.step(8, GridMove.START))
    }

    @Test
    fun `a heading is seen with its first row only`() {
        assertEquals(GridStep.To(8, 7), grid.step(5, GridMove.DOWN))
        assertEquals(GridStep.To(5, 5), grid.step(1, GridMove.DOWN))
        assertEquals("the lower one of two", 10, grid.revealOf(12))
    }

    @Test
    fun `a jump lands on a card, never on a heading`() {
        assertEquals(1, grid.nearest(0))
        assertEquals(11, grid.nearest(9))
        assertEquals(13, grid.nearest(500))
        assertEquals("only headings after it", 1, LiveGridSteps(3, 4, intArrayOf(0, 2)).nearest(2))
        assertNull(LiveGridSteps(2, 4, intArrayOf(0, 1)).nearest(0))
        assertNull(LiveGridSteps(0, 4).nearest(0))
    }

    @Test
    fun `every card of a big list is reached by holding down and up`() {
        val headings = (0 until 20_000 step 37).toList().toIntArray()
        val big = LiveGridSteps(20_000, 4, headings)
        var at = 1
        var steps = 0
        while (true) {
            at = big.to(at, GridMove.DOWN) ?: break
            assertTrue(!big.isHeading(at))
            steps++
        }
        assertTrue("near the end: $at", at > 19_990)
        repeat(steps) { at = big.to(at, GridMove.UP)!! }
        assertEquals(1, at)
        assertEquals(GridStep.Above, big.step(at, GridMove.UP))
    }
}
