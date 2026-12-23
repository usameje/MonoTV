package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Letters the font lacks become plain ones. All names are invented. */
class PlainLettersTest {

    private fun name(raw: String, shown: String) = assertEquals(raw, shown, LiveNames.read(raw).name)

    /** Every way Unicode writes a small, raised or phonetic A to Z; X has no small capital. */
    private val written = mapOf(
        'A' to "ᴀᴬᵃᵅɑ", 'B' to "ʙᴮᵇᴃ", 'C' to "ᴄᶜꟲᶝ", 'D' to "ᴅᴰᵈ", 'E' to "ᴇᴱᵉᵋɛ", 'F' to "ꜰᶠꟳ", 'G' to "ɢᴳᵍᶢɡ",
        'H' to "ʜᴴʰʱ", 'I' to "ɪᴵⁱᶦᶤᶥ", 'J' to "ᴊᴶʲᶨ", 'K' to "ᴋᴷᵏ", 'L' to "ʟᴸˡᶫᶩ", 'M' to "ᴍᴹᵐᶬ", 'N' to "ɴᴺⁿᶰ",
        'O' to "ᴏᴼᵒᵓᶱ", 'P' to "ᴘᴾᵖ", 'Q' to "ꞯꟴ", 'R' to "ʀᴿʳʶʴ", 'S' to "ꜱˢᶳᶴ", 'T' to "ᴛᵀᵗᶵ", 'U' to "ᴜᵁᵘᶸᶶ",
        'V' to "ᴠⱽᵛᶹ", 'W' to "ᴡᵂʷ", 'X' to "ˣ", 'Y' to "ʏʸ", 'Z' to "ᴢᶻᶼᶽᶾ",
    )

    @Test
    fun `every small capital and phonetic letter of a tag is its plain letter`() {
        assertEquals(('A'..'Z').toSet(), written.keys)
        val wrong = written.flatMap { (plain, forms) -> forms.map { it to plain } }.filterNot { (form, plain) ->
            // A name of raised letters only is shown as the tag it is made of.
            val inTag = !(RaisedLetters.isRaised(form) || PlainLetters.isSmallCapital(form)) || LiveNames.read("ᴺᴼ$form").name == "NO$plain"
            inTag && PlainLetters.flat(form.toString()).uppercase() == plain.toString()
        }
        assertEquals(emptyList<Any>(), wrong)
    }

    @Test
    fun `a raised name with a small capital I reads as the word`() {
        name("ᴹᴼⱽᶦᴱˢ", "MOVIES")
        name("ˢᴱᴿᶦᴱˢ", "SERIES")
        name("DE| ᴹᴼⱽᶦᴱˢ", "MOVIES")
        name("MOVᶦES", "MOVIES")
        name("ᴹᴼⱽɪᴱˢ", "MOVIES")
        name("ɪᴺᶠᴼ", "INFO")
        name("Nᴏʀᴛʜᴴᴰ", "North")
        name("MOVɪES", "MOVIES")
        assertEquals("MOVIES", PlainLetters.flat("ᴹᴼⱽᶦᴱˢ").uppercase())
    }

    @Test
    fun `a small capital takes the case of its word`() {
        name("Nᴏʀᴛʜ 1", "North 1")
        name("ɴᴏʀᴛʜ 1", "NORTH 1")
        name("Northᴇrn", "Northern")
    }

    @Test
    fun `boxed, circled, wide and mathematical letters are read`() {
        name("🄽🄾🅁🅃🄷 1", "NORTH 1")
        name("🅽🅾🆁🆃🅷 🅷🅳", "NORTH")
        assertEquals(2, LiveNames.read("North 🅷🅳").qualityRank)
        name("Ｎｏｒｔｈ １", "North 1")
        name("𝐍𝐨𝐫𝐭𝐡 Ⓗⓓ", "North")
    }

    @Test
    fun `other scripts, real accents and signs stay`() {
        listOf("شمال 1", "Север", "Βορράς", "Çağrı", "Ñandú", "Żółw", "Đông", "北 1", "North™", "North №1").forEach {
            assertEquals(it, PlainLetters.of(it))
        }
        assertEquals("Hawai Bbd", PlainLetters.of("Hawaɨ Ḃƀḓ"))
    }

    @Test
    fun `nothing the table names is left over`() {
        val left = (0x17F..0x2AF).map { it.toChar() }.filter { PlainLetters.of(it.toString()) != it.toString() }
            .filter { PlainLetters.of(PlainLetters.of(it.toString())) != PlainLetters.of(it.toString()) }
        assertTrue("$left", left.isEmpty())
    }
}
