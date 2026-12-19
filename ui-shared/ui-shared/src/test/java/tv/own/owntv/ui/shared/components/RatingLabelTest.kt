package tv.own.owntv.ui.shared.components

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RatingLabelTest {
    @Test
    fun `rating text keeps label and western score together in Arabic locales`() {
        val locale = Locale.forLanguageTag("ar")

        assertEquals("IMDb 4.6", formatRatingText(4.6, "IMDb", locale))
        assertEquals("TMDB 7.2", formatRatingText(7.2, "TMDB", locale))
    }

    @Test
    fun `non-positive and non-finite ratings are hidden`() {
        val locale = Locale.US

        assertNull(formatRatingText(0.0, "IMDb", locale))
        assertNull(formatRatingText(-1.0, "IMDb", locale))
        assertNull(formatRatingText(Double.NaN, "IMDb", locale))
        assertNull(formatRatingText(Double.POSITIVE_INFINITY, "IMDb", locale))
    }
}
