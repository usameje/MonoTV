package tv.own.owntv.features.customize

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MoveWindowTest {
    private val rows = ('a'..'j').toList()

    private fun window(moves: CharRange) = moveWindow(rows, { it in moves }, Char::toString)

    @Test
    fun `one row stands between two neighbours on either side`() {
        assertEquals(MoveWindow(listOf("c", "d", "e", "f", "g"), setOf(2)), window('e'..'e'))
    }

    @Test
    fun `at an end of the list there is nothing past it`() {
        assertEquals(MoveWindow(listOf("a", "b", "c"), setOf(0)), window('a'..'a'))
        assertEquals(MoveWindow(listOf("h", "i", "j"), setOf(2)), window('j'..'j'))
    }

    @Test
    fun `a long block shows its first and last two`() {
        assertEquals(MoveWindow(listOf("a", "b", "c", "f", "g", "h", "i"), setOf(1, 2, 3, 4)), window('b'..'g'))
    }

    @Test
    fun `a row that is gone has no place`() = assertNull(window('x'..'x'))
}
