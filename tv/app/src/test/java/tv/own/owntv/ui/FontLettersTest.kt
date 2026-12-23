package tv.own.owntv.ui

import java.io.File
import java.nio.ByteBuffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.core.live.PlainLetters

/** Reads the app's font: every Latin letter it lacks that the table replaces must come out as letters it has. */
class FontLettersTest {
    /** Sounds that no letter of the alphabet stands for. */
    private val NO_PLAIN_LETTER = "\u0295\u1D25\u0222"

    private val drawn: Set<Int> by lazy {
        val font = ByteBuffer.wrap(File("../../ui-shared/ui-shared/src/main/res/font/mono_readex_pro_variable.ttf").readBytes())
        val tables = font.getShort(4).toInt()
        val cmap = (0 until tables).first { font.getInt(12 + 16 * it) == 0x636D6170 }.let { font.getInt(12 + 16 * it + 8) }
        val found = HashSet<Int>()
        repeat(font.getShort(cmap + 2).toInt()) { n ->
            val at = cmap + font.getInt(cmap + 4 + 8 * n + 4)
            if (font.getShort(at).toInt() == 4) {
                val doubled = font.getShort(at + 6).toInt()
                for (s in 0 until doubled step 2) {
                    val end = font.getShort(at + 14 + s).toInt() and 0xFFFF
                    val start = font.getShort(at + 16 + doubled + s).toInt() and 0xFFFF
                    if (end != 0xFFFF) found += start..end
                }
            }
        }
        found
    }

    @Test
    fun `what replaces a letter can be drawn, and what can be drawn is not replaced`() {
        assertTrue('A'.code in drawn && 0x026A !in drawn)
        val latin = (0xA1..0x24F) + (0x250..0x2AF) + (0x1D00..0x1D2B) + (0x1D6B..0x1D9A) + (0x1E00..0x1EFF) + (0x2C60..0x2C7F) + (0xA722..0xA7FF)
        for (code in latin) {
            val letter = code.toChar().toString()
            val plain = PlainLetters.of(letter)
            if (code in drawn) assertEquals(letter, plain)
            else if (plain != letter) assertTrue("$letter -> $plain", plain.all { it.code in drawn })
        }
    }

    @Test
    fun `a name of raised letters can be drawn`() {
        val raised = (0x2B0..0x2B8) + (0x2E0..0x2E4) + (0x1D2C..0x1D6A) + (0x1D9B..0x1DBF) + (0x2070..0x209C) + 0x2C7C + 0x2C7D + (0xA7F2..0xA7F4) + 0xA7F8 + 0xA7F9
        val wrong = raised.filter(Character::isDefined).map { LiveNames.read("\u1D3A\u1D3C" + it.toChar()).name }
            .filterNot { shown -> shown.all { it.code in drawn || it in NO_PLAIN_LETTER || Character.UnicodeScript.of(it.code) != Character.UnicodeScript.LATIN } }
        assertEquals(emptyList<String>(), wrong)
    }
}
