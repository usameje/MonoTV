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
    fun `the category picker slides out through its start edge, to the left in LTR and to the right in RTL`() {
        assertEquals(-428f, sidePanelOffsetPx(1f, 380f, 48f, rtl = false, edge = MonoPanelEdge.START), 0.001f)
        assertEquals(428f, sidePanelOffsetPx(1f, 380f, 48f, rtl = true, edge = MonoPanelEdge.START), 0.001f)
    }

    @Test
    fun `a centred panel never moves sideways`() {
        for (rtl in listOf(false, true)) assertEquals(0f, sidePanelOffsetPx(1f, 464f, 48f, rtl, MonoPanelEdge.CENTER), 0.001f)
    }

    @Test
    fun `a panel in place has no offset in either direction`() {
        assertEquals(0f, sidePanelOffsetPx(0f, 380f, 48f, rtl = false), 0.001f)
        assertEquals(0f, sidePanelOffsetPx(0f, 380f, 48f, rtl = true), 0.001f)
    }

    @Test
    fun `one width for every panel, and rows that are easy to hit`() {
        assertEquals(380f, MonoSidePanelDefaults.Width.value, 0.001f)
        assertTrue(MonoSidePanelDefaults.RowHeight.value >= 40f)
        assertTrue(MonoSidePanelDefaults.CompactRowHeight.value >= 40f)
    }
}

class RatingFilterRingTest {
    @Test
    fun `each minimum rating row has a ring and the rows run from worse to better bands`() {
        val scores = RatingFilterOption.entries.mapNotNull { it.minimumRatingX10?.let { x10 -> x10 / 10.0 } }
        assertEquals(listOf(6.0, 7.0, 7.5, 8.0), scores)
        val bands = scores.map { ratingBand(it) }
        assertEquals(bands.sortedBy { it.ordinal }, bands)
        assertEquals(null, RatingFilterOption.ALL.minimumRatingX10)
    }
}
