package tv.own.owntv.features.shell.components

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class VodRatingTest {
    @Test
    fun `rating uses Western digits under an Arabic default locale`() {
        val previous = Locale.getDefault()
        try {
            Locale.setDefault(Locale.forLanguageTag("ar"))
            assertEquals("9.1", vodRating(9.1))
        } finally {
            Locale.setDefault(previous)
        }
    }
}
