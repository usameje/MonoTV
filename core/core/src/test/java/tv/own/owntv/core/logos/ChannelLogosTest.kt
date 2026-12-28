package tv.own.owntv.core.logos

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.util.zip.GZIPOutputStream
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.EpgLogoStore
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.epg.launcherLogoUrl

/** Which logo a channel gets: only an exact name and country, or an exact guide id, takes the provider's place. */
class ChannelLogosTest {
    private val entries = mapOf(
        "sha" to "abc",
        "n|ae|mbc1" to "http://i/ae1\tmbc1", "n|mu|mbc1" to "http://i/mu1\tmbc1", "i|mbc1.ae" to "http://i/ae1\tmbc1",
        "n|ar|canal9" to "http://i/ar9\tcanal9", "n|eg|canal9" to "http://i/eg9\tcanal9",
        "n|de|sat1" to "http://i/sat1\tsat1", "n|de|twice" to "\t?", "n|de|bare" to "\tbare",
        "i|dazn1.de" to "http://i/dazn1\tdazn1", "n|uk|itv1" to "http://i/itv1\titv1", "i|itv1.uk" to "http://i/itv1\titv1",
        "n|uk|4" to "http://i/four\t4", "n|uk|4plus1" to "http://i/four1\t4plus1",
        "b|newsy" to "http://i/news\tnewsy", "n|pl|newsy" to "http://i/newspl\tnewsy", "n|it|newsy" to "\t?",
        "p|sat1" to "sat1.light.svg\tde", "p|bare" to "bare.default.svg\t",
    )

    private fun use(removed: Set<String> = emptySet(), categories: Map<Long, List<String>> = emptyMap()) {
        ChannelLogos.lookup = ChannelLogos.Lookup(LogoIndex.read(file(entries).inputStream(), removed), categories)
    }

    private fun channel(name: String, logo: String? = PROVIDER, epgId: String? = null, category: Long? = null, provider: String? = null) =
        ChannelEntity(sourceId = 1, name = name, logoUrl = logo, streamUrl = "http://x/1", epgChannelId = epgId, categoryId = category, providerName = provider)

    @After
    fun reset() {
        ChannelLogos.lookup = null
        EpgLogoStore.icons = emptyMap()
    }

    @Test
    fun `without the index the provider's logo stays`() {
        assertEquals(PROVIDER, channel("DE| SAT 1 HD").displayLogoUrl)
    }

    @Test
    fun `iptv-org leads, then the provider, then picons`() {
        use()
        val sat = channel("DE| SAT 1 HD")
        assertEquals("http://i/sat1", sat.displayLogoUrl)
        assertEquals(listOf(PROVIDER, "${PICONS}sat1.light.svg"), LogoLinks.after("http://i/sat1"))
        assertEquals(PROVIDER, sat.launcherLogoUrl)
        assertEquals("${PICONS}bare.default.svg", channel("DE| Bare", logo = null).displayLogoUrl)
        assertNull(channel("DE| Nobody", logo = null).displayLogoUrl)
    }

    @Test
    fun `a guide's logo the user switched on leads`() {
        use()
        EpgLogoStore.icons = mapOf("sat1.x" to "http://guide/sat1")
        assertEquals("http://guide/sat1", channel("DE| SAT 1", epgId = "sat1.x").displayLogoUrl)
    }

    @Test
    fun `AR means Arabic, and a name Argentina has too finds nothing`() {
        use()
        assertEquals("http://i/ae1", channel("AR| MBC 1 FHD").displayLogoUrl)
        assertEquals(PROVIDER, channel("AR| Canal 9").displayLogoUrl)
    }

    @Test
    fun `no country, an unsure name or another number find nothing`() {
        use()
        assertEquals(PROVIDER, channel("MBC 1").displayLogoUrl)
        assertEquals(PROVIDER, channel("DE| Twice").displayLogoUrl)
        assertEquals(PROVIDER, channel("DE| SAT 2").displayLogoUrl)
        assertEquals(PROVIDER, channel("UK| ITV 1+").displayLogoUrl)
        assertEquals(PROVIDER, channel("UK| ITV+ 1").displayLogoUrl)
    }

    @Test
    fun `a channel shown an hour later has the channel's logo, unless it has its own`() {
        use()
        assertEquals("http://i/itv1", channel("UK| ITV 1 +1").displayLogoUrl)
        assertEquals("http://i/itv1", channel("ITV 1 +1", epgId = "ITV1.uk").displayLogoUrl)
        assertEquals("http://i/four1", channel("UK| Four +1").displayLogoUrl)
        assertEquals(PROVIDER, channel("UK| Nobody +1").displayLogoUrl)
    }

    @Test
    fun `a provider's label in front is no part of the name, but the country still counts`() {
        use(categories = mapOf(7L to listOf("UK")))
        assertEquals("http://i/itv1", channel("GOLD: ITV 1", category = 7).displayLogoUrl)
        assertEquals("http://i/itv1", channel("UK| VIP: ITV 1 +1 HD").displayLogoUrl)
        assertEquals(PROVIDER, channel("GOLD: ITV 1").displayLogoUrl)
        assertEquals(PROVIDER, channel("FR| GOLD: ITV 1").displayLogoUrl)
        assertEquals(PROVIDER, channel("UK| GOLD: ITV 1 Extra").displayLogoUrl)
    }

    @Test
    fun `an event link has its brand's logo, a real channel's number stays`() {
        use()
        assertEquals("http://i/news", channel("4K| NEWSY (EVENT ONLY)").displayLogoUrl)
        assertEquals("http://i/news", channel("NEWSY 2 (EVENT ONLY) 4K").displayLogoUrl)
        assertEquals(PROVIDER, channel("NEWSY 2 4K").displayLogoUrl)
        assertEquals(PROVIDER, channel("Nobody (EVENT ONLY)").displayLogoUrl)
    }

    @Test
    fun `a brand with one logo everywhere has it in any country, but a channel of that very name leads`() {
        use()
        assertEquals("http://i/news", channel("FR| NEWSY").displayLogoUrl)
        assertEquals("http://i/news", channel("NEWSY").displayLogoUrl)
        assertEquals("http://i/newspl", channel("PL| NEWSY").displayLogoUrl)
        assertEquals(PROVIDER, channel("IT| NEWSY").displayLogoUrl)
        assertEquals(PROVIDER, channel("FR| NEWSY 2").displayLogoUrl)
    }

    @Test
    fun `the country also comes from the category, the guide id or the provider's own name`() {
        use(categories = mapOf(7L to listOf("DE")))
        assertEquals("http://i/sat1", channel("SAT 1", category = 7).displayLogoUrl)
        assertEquals("http://i/sat1", channel("SAT 1", epgId = "whatever.de").displayLogoUrl)
        assertEquals("http://i/sat1", channel("SAT 1", provider = "DE| SAT 1 HD").displayLogoUrl)
    }

    @Test
    fun `an exact guide id works unless the name contradicts it`() {
        use()
        assertEquals("http://i/ae1", channel("MBC 1", epgId = "MBC1.ae@SD").displayLogoUrl)
        assertEquals("http://i/dazn1", channel("FR| DAZN 1", epgId = "DAZN1.de").displayLogoUrl)
        assertEquals(PROVIDER, channel("DAZN 1 Bar", epgId = "DAZN1.de").displayLogoUrl)
        assertEquals(PROVIDER, channel("DAZN 2", epgId = "DAZN1.de").displayLogoUrl)
        assertEquals(PROVIDER, channel("Cinema 1", epgId = "DAZN1.de").displayLogoUrl)
    }

    @Test
    fun `a picons logo is refused for a channel of another country`() {
        use()
        assertNull(channel("FR| SAT 1", logo = null).displayLogoUrl)
        assertEquals("${PICONS}sat1.light.svg", channel("SAT 1", logo = null).displayLogoUrl)
    }

    @Test
    fun `a removed logo is never shown`() {
        use(removed = setOf("iptv-org:MBC1.ae", "picons:bare"))
        assertEquals(PROVIDER, channel("AR| MBC 1").displayLogoUrl)
        assertNull(channel("DE| Bare", logo = null).displayLogoUrl)
    }

    @Test
    fun `a link rests only as long as told`() {
        val real = LogoLinks.clock
        try {
            var now = 0L
            LogoLinks.clock = { now }
            LogoLinks.rest("http://i/rest", 100)
            assertTrue(LogoLinks.isResting("http://i/rest"))
            now = 100
            assertFalse(LogoLinks.isResting("http://i/rest"))
        } finally {
            LogoLinks.clock = real
        }
    }

    private fun file(entries: Map<String, String>): ByteArray {
        val values = entries.values.distinct()
        val rows = entries.map { (key, value) -> LogoIndex.hash(key) to values.indexOf(value) }.sortedBy { it.first }
        val blobs = values.map { it.toByteArray() }
        val bytes = ByteArrayOutputStream()
        DataOutputStream(GZIPOutputStream(bytes)).use { out ->
            out.writeInt(LogoIndex.MAGIC)
            out.writeInt(rows.size)
            rows.forEach { out.writeLong(it.first) }
            rows.forEach { out.writeInt(it.second) }
            out.writeInt(values.size)
            blobs.runningFold(0) { at, blob -> at + blob.size }.forEach(out::writeInt)
            blobs.forEach(out::write)
        }
        return bytes.toByteArray()
    }

    private companion object {
        const val PROVIDER = "http://provider/logo.png"
        const val PICONS = "https://raw.githubusercontent.com/picons/picons/abc/build-source/logos/"
    }
}
