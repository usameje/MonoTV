package tv.own.owntv.core.parser

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class M3uLanguageCountryTest {
    private fun parse(extinf: String) = runBlocking {
        val out = mutableListOf<M3uEntry>()
        M3uParser().parse("#EXTM3U\n$extinf\nhttp://example.test/live/1.ts".byteInputStream()) { out += it }
        out.single()
    }

    @Test
    fun `tvg-language and tvg-country are read, blank or missing ones are null`() {
        val e = parse("""#EXTINF:-1 tvg-language=" Turkish " tvg-country="TR",Kanal""")
        assertEquals("Turkish", e.tvgLanguage)
        assertEquals("TR", e.tvgCountry)
        val blank = parse("""#EXTINF:-1 tvg-language="" tvg-country="  ",Kanal""")
        assertNull(blank.tvgLanguage)
        assertNull(blank.tvgCountry)
        assertNull(parse("#EXTINF:-1,Kanal").tvgLanguage)
    }
}
