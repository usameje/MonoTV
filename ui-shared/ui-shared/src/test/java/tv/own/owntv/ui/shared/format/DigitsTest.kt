package tv.own.owntv.ui.shared.format

import org.junit.Assert.assertEquals
import org.junit.Test

class DigitsTest {
    @Test
    fun arabicAndPersianDigitsBecomeWestern() {
        assertEquals("1 س 52 د", "\u0661 س \u0665\u0662 د".westernDigits())
        assertEquals("2025", "\u06F2\u06F0\u06F2\u06F5".westernDigits())
        assertEquals("8.9", "\u0668\u066B\u0669".westernDigits())
    }

    @Test
    fun otherTextIsUntouched() {
        assertEquals("مساء الخير 8:15 م", "مساء الخير 8:15 م".westernDigits())
    }
}
