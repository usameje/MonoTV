package tv.own.owntv.ui.shared.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ValidRatingTest {
    @Test
    fun `only a finite score in 0 to 10 is one`() {
        assertEquals(8.4, validRatingOrNull(8.4)!!, 0.0)
        assertEquals(10.0, validRatingOrNull(10.0)!!, 0.0)
        listOf(null, 0.0, -1.0, 11.0, Double.NaN, Double.POSITIVE_INFINITY).forEach { assertNull(validRatingOrNull(it)) }
    }

    @Test
    fun `score is formatted with one decimal and a western digit`() {
        assertEquals("8.9", formatScore(8.9, java.util.Locale.forLanguageTag("ar")))
        assertEquals("7.0", formatScore(7.0, java.util.Locale.US))
    }
}
