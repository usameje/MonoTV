package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MonoSidePanelTest {
    @Test
    fun `the panel slides out through its end edge, to the right in LTR and to the left in RTL`() {
        assertEquals(428f, sidePanelOffsetPx(1f, panelWidthPx = 380f, edgeGapPx = 48f, rtl = false), 0.001f)
        assertEquals(-428f, sidePanelOffsetPx(1f, panelWidthPx = 380f, edgeGapPx = 48f, rtl = true), 0.001f)
    }

    @Test
    fun `a panel in place has no offset in either direction`() {
        assertEquals(0f, sidePanelOffsetPx(0f, 380f, 48f, rtl = false), 0.001f)
        assertEquals(0f, sidePanelOffsetPx(0f, 380f, 48f, rtl = true), 0.001f)
    }

    @Test
    fun `one width and one row height for every panel`() {
        assertEquals(380f, MonoSidePanelDefaults.Width.value, 0.001f)
        assertTrue(MonoSidePanelDefaults.RowHeight.value >= 48f)
    }
}
