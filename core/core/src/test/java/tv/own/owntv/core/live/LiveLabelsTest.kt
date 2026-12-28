package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which words in front of names are the provider's. All channel names are invented. */
class LiveLabelsTest {
    private fun many(front: String, count: Int = 10) = List(count) { "$front: North $it" } + "North 1"

    @Test
    fun `a word on many channels is a label, one on a few belongs to their names`() {
        assertEquals(setOf("GOLD", "F", "C+", "IN-PREM", "TR VIP"), LiveLabels.of(many("GOLD") + many("F") + many("C+") + many("IN-PREM") + many("TR VIP") + many("Heroes", 9)))
        assertEquals("behind a country, in any case", setOf("GOLD"), LiveLabels.of(many("DE| Gold", 5) + List(5) { "GOLD: South $it" }))
    }

    @Test
    fun `one channel in many qualities counts once, and events count nothing`() {
        assertEquals(emptySet<String>(), LiveLabels.of(listOf("HD", "FHD", "4K", "SD", "HEVC", "720P", "1080P", "RAW HD", "UHD", "50FPS").map { "GOLD: North $it" }))
        assertEquals(emptySet<String>(), LiveLabels.of(List(20) { "Tennis: North $it vs South @ 20:00" }))
    }

    @Test
    fun `the name is what follows, without its own country and quality`() {
        assertEquals("GOLD" to "North 1", LiveLabels.split(LiveNames.read("Gold: DE| North 1 HD"), setOf("GOLD")))
        assertNull(LiveLabels.split(LiveNames.read("North 1"), setOf("GOLD")))
        assertNull(LiveLabels.split(LiveNames.read("Golden: North 1"), setOf("GOLD")))
        assertNull(LiveLabels.split(LiveNames.read("GOLD:"), setOf("GOLD")))
    }

    @Test
    fun `providers write their labels in different ways`() {
        for (written in listOf("VIP: %s", "VIP | %s", "VIP| %s", "[VIP] %s", "(VIP) %s", "|VIP| %s", "DE| VIP: %s", "DE| VIP | %s")) {
            assertEquals(written, setOf("VIP"), LiveLabels.of(List(10) { written.format("North $it") } + "North 1"))
            assertEquals(written, "VIP" to "North 1", LiveLabels.split(LiveNames.read(written.format("North 1 HD")), setOf("VIP")))
        }
        assertEquals(setOf("PREMIUM"), LiveLabels.of(List(10) { "Premium | North $it" } + "DE| North 1"))
        assertEquals("a country is none", emptySet<String>(), LiveLabels.of(List(10) { "DE| North $it" } + List(10) { "USA | North $it" }))
    }

    @Test
    fun `the parts of one brand are its names, however many`() {
        assertEquals(emptySet<String>(), LiveLabels.of(List(30) { "Heroes: Story $it" } + many("GOLD", 5)))
    }
}
