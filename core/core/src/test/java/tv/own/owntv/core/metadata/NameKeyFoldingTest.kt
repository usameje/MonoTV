package tv.own.owntv.core.metadata

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class NameKeyFoldingTest {
    private fun same(vararg names: String) {
        val keys = names.map(NameKey::of).distinct()
        assertEquals("one key for ${names.toList()}, got $keys", 1, keys.size)
    }

    @Test
    fun arabicLetterVariants_areOneKey() {
        same("أفاتار", "افاتار", "إفاتار", "آفاتار")
        same("المدرسة", "المدرسه")
        same("على", "علي")
    }

    @Test
    fun tashkeelAndTatweel_areIgnored() {
        same("الجوكر", "الجُوكر", "الـــجوكر", "اَلْجُوكَر")
    }

    @Test
    fun arabicIndicDigits_areAscii() {
        same("فيلم 2049", "فيلم ٢٠٤٩", "فيلم ۲۰۴۹")
        assertEquals("1917", NameKey.of("١٩١٧"))
    }

    @Test
    fun hamzaOnWawAndYaStays() {
        assertNotEquals(NameKey.of("مؤمن"), NameKey.of("مومن"))
        assertNotEquals(NameKey.of("رئيس"), NameKey.of("ريس"))
    }

    @Test
    fun turkishI_isOneLetter() {
        same("ISPARTA", "Isparta", "ısparta", "İsparta", "isparta")
    }

    @Test
    fun diacriticsAndCase_areIgnoredInLatinText() {
        same("Fack ju Göthe", "FACK JU GOTHE")
        same("Amélie", "Amelie")
        same("Kış Uykusu", "Kis Uykusu")
    }

    @Test
    fun punctuationBecomesOneSpace_andApostrophesVanish() {
        assertEquals("dune part two", NameKey.of("Dune: Part Two"))
        assertEquals("spider man no way home", NameKey.of("Spider-Man:  No Way Home"))
        assertEquals("oceans 8", NameKey.of("Ocean's 8"))
        assertEquals("oceans 8", NameKey.of("Ocean\u2019s 8"))
        assertEquals("", NameKey.of(""))
    }

    @Test
    fun otherScripts_keepTheirMarks() {
        assertEquals("\u0915\u093F\u0924\u093E\u092C", NameKey.of("\u0915\u093F\u0924\u093E\u092C"))
        assertEquals("\u4F60\u597D", NameKey.of("\u4F60\u597D"))
    }
}
