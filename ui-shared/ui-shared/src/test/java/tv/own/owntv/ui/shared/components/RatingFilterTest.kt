package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Test

class RatingFilterTest {
    @Test
    fun thresholdLabelsUseWesternDigitsAndOneDecimalPlace() {
        assertEquals("6.0", formatRatingThreshold(60))
        assertEquals("7.5", formatRatingThreshold(75))
        assertEquals("8.0", formatRatingThreshold(80))
    }

    @Test
    fun allOptionHasNoMinimum() {
        assertEquals(null, RatingFilterOption.ALL.minimumRatingX10)
    }

    @Test
    fun optionsExposeTheSupportedMinimumScoresInOrder() {
        assertEquals(listOf(null, 60, 70, 75, 80), RatingFilterOption.values().map { it.minimumRatingX10 })
    }
}
