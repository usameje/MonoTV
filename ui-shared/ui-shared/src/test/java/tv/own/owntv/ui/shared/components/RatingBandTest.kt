package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.shared.theme.RatingScale

class RatingBandTest {
    @Test
    fun `band edges`() {
        assertEquals(RatingBand.POOR, ratingBand(0.1))
        assertEquals(RatingBand.POOR, ratingBand(4.9))
        assertEquals(RatingBand.FAIR, ratingBand(5.0))
        assertEquals(RatingBand.FAIR, ratingBand(6.4))
        assertEquals(RatingBand.AVERAGE, ratingBand(6.5))
        assertEquals(RatingBand.AVERAGE, ratingBand(7.4))
        assertEquals(RatingBand.GOOD, ratingBand(7.5))
        assertEquals(RatingBand.GOOD, ratingBand(8.4))
        assertEquals(RatingBand.EXCELLENT, ratingBand(8.5))
        assertEquals(RatingBand.EXCELLENT, ratingBand(10.0))
    }

    @Test
    fun `band follows the score as displayed`() {
        assertEquals(RatingBand.FAIR, ratingBand(4.96))
        assertEquals(RatingBand.AVERAGE, ratingBand(6.46))
        assertEquals(RatingBand.GOOD, ratingBand(8.44))
    }

    @Test
    fun `every band has its own colour in both scales, on a surface and on the focus fill`() {
        for (scale in listOf(RatingScale.Dark, RatingScale.OnLightFill)) {
            val colours = RatingBand.values().map { scale.colorOf(it) }
            assertEquals(5, colours.toSet().size)
        }
    }
}
