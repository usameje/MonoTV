package tv.own.owntv.features.live.mono

import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.features.shell.mono.TvPage
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.shared.theme.MonoSpacing

/** The channel card's fixed measures: how many fill a row, and that a mark never reaches the logo. */
class LiveCardMeasuresTest {
    private val spacing = MonoSpacing()

    private fun fit(zoom: Int) =
        gridFit(TvPage.width(zoom) - 2 * spacing.tvSafeHorizontal.value, CardSizes.liveChannelWidth.value, spacing.lg.value)

    @Test
    fun `six landscape cards fill the row at the normal zoom`() {
        val fit = fit(100)
        assertEquals(6, fit.columns)
        val room = TvPage.width(100) - 2 * spacing.tvSafeHorizontal.value
        assertEquals("no strip is left", room, 6 * fit.cardWidth + 5 * spacing.lg.value, 0.01f)
        assertTrue(fit.cardWidth > CardSizes.liveChannelHeight.value * 1.5f)
        assertEquals("the size the pages were first drawn for", 5, fit(110).columns)
    }

    @Test
    fun `a mark stands clear of the edge and of the logo`() {
        val edge = CardSizes.liveMarkEdge.value
        assertTrue(edge >= 8f)
        assertTrue(CardSizes.liveCardSidePadding.value >= 12f)
        for (zoom in UiZoom.MIN..UiZoom.MAX step UiZoom.STEP) {
            val card = fit(zoom).cardWidth
            val logo = logoWidth(card.dp).value
            assertTrue("$zoom: $logo in $card", (card - logo) / 2 - edge - CardSizes.liveWidestBadge.value >= 4f - 0.01f)
            assertTrue("$zoom: still a logo", logo >= CardSizes.liveLogoHeight.value * 1.4f)
        }
    }
}
