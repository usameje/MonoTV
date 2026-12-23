package tv.own.owntv.core.categorylock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PinEntryTest {

    private fun typed(digits: String) = digits.fold(PinEntry()) { entry, digit -> entry.plus(digit) }

    @Test
    fun okWorksFromFourDigitsOn() {
        assertNull(typed("123").pin())
        assertFalse(typed("123").canSubmit)
        assertEquals("1234", typed("1234").pin())
        assertEquals("12345", typed("12345").pin())
    }

    @Test
    fun onlyTheSixthDigitCompletesItByItself() {
        assertFalse(typed("1234").isFull)
        assertFalse(typed("12345").isFull)
        assertTrue(typed("123456").isFull)
        assertEquals("123456", typed("1234567").pin())
    }

    @Test
    fun deleteTakesTheLastDigit() {
        assertEquals("1235", typed("1234").withoutLast().plus('5').pin())
        assertEquals(0, PinEntry().withoutLast().length)
    }

    @Test
    fun onlyWesternDigitsCount() = assertEquals(0, typed("a٣ ").length)

    @Test
    fun itNeverTellsItsDigits() = assertFalse(typed("7391").toString().any { it in "7391" })
}
