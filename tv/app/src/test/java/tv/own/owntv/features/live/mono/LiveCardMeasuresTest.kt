package tv.own.owntv.features.live.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.shared.theme.MonoSpacing

/** The channel card's fixed measures: how many fill a row, and that a mark never reaches the logo. */
class LiveCardMeasuresTest {
    private val spacing = MonoSpacing()

    private fun fit(zoom: Int) =
        gridFit(960f / UiZoom.factor(zoom) - 2 * spacing.tvSafeHorizontal.value, CardSizes.liveChannelWidth.value, spacing.lg.value)

    @Test
    fun `five landscape cards fill the row at the normal zoom`() {
        val fit = fit(UiZoom.DEFAULT)
        assertEquals(5, fit.columns)
        val room = 960f / UiZoom.factor(UiZoom.DEFAULT) - 2 * spacing.tvSafeHorizontal.value
        assertEquals("no strip is left", room, 5 * fit.cardWidth + 4 * spacing.lg.value, 0.01f)
        assertTrue(fit.cardWidth > CardSizes.liveChannelHeight.value * 1.5f)
        assertEquals("also without zoom", 5, fit(100).columns)
    }

    @Test
    fun `a mark stands clear of the edge and of the logo`() {
        val edge = CardSizes.liveMarkEdge.value
        assertTrue(edge >= 8f)
        assertTrue(CardSizes.liveCardSidePadding.value >= 12f)
        val besideLogo = (fit(UiZoom.DEFAULT).cardWidth - CardSizes.liveLogoWidthWithMark.value) / 2
        assertTrue("$besideLogo", besideLogo - edge - WIDEST_BADGE >= 4f)
    }

    private companion object {
        /** "FHD", measured in ui-shared's MonoLabelledNameTest. */
        const val WIDEST_BADGE = 44f
    }
}
