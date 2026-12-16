package tv.own.owntv.ui.shared.format

import java.util.Locale
import org.junit.Assert.assertEquals
import org.junit.Test

class CountFormatTest {
    @Test
    fun groupsAsTheDefaultLocaleDoes() {
        val before = Locale.getDefault()
        try {
            Locale.setDefault(Locale.US)
            assertEquals("1,284", formatCount(1284))
            Locale.setDefault(Locale.GERMANY)
            assertEquals("1.284", formatCount(1284))
        } finally {
            Locale.setDefault(before)
        }
    }
}
