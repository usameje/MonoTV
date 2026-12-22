package tv.own.owntv.ui.components.mono

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Test

class MonoToastLiftTest {
    private val host = Rect(0f, 0f, 1920f, 1080f)
    private val card = IntSize(400, 60)

    @Test
    fun nothingFocusedOrFarAwayLeavesTheToastWhereItIs() {
        assertEquals(0f, focusLift(host, card, bottom = 50f, gap = 10f, focused = null))
        assertEquals(0f, focusLift(host, card, bottom = 50f, gap = 10f, focused = Rect(100f, 100f, 400f, 400f)))
        assertEquals(0f, focusLift(host, card, bottom = 50f, gap = 10f, focused = Rect(48f, 900f, 300f, 1040f)))
    }

    @Test
    fun aFocusedCardUnderTheToastLiftsItAboveTheCard() {
        // Toast spans y 970..1030 centred; the focused card spans y 800..1040 under it.
        assertEquals(1030f - 800f + 10f, focusLift(host, card, bottom = 50f, gap = 10f, focused = Rect(800f, 800f, 1100f, 1040f)))
    }

    @Test
    fun aFocusedAreaTooTallToClearLeavesTheToastInPlace() {
        assertEquals(0f, focusLift(host, card, bottom = 50f, gap = 10f, focused = Rect(0f, 20f, 1920f, 1060f)))
    }
}
