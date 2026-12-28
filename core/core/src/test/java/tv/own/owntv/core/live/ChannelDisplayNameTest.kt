package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/** Names as a screen shows them. All names are invented. */
class ChannelDisplayNameTest {

    private fun shows(raw: String, name: String) = assertEquals(raw, ChannelDisplayName(name), ChannelDisplayName.of(raw))

    @Test
    fun prefixesTagsAndEmojiComeOff() {
        shows("8K: ⚽ North Sports 1", "North Sports 1")
        shows("DE| North Cinema ᴴᴰ", "North Cinema")
        shows("[UK] South News FHD HEVC", "South News")
        shows("8K: DE| North 1", "North 1")
        shows("DE| 4K | North 1", "North 1")
        shows("🎬 South Films 🎬 4K", "South Films")
        shows("South SD", "South")
        shows("شمال 1 HD", "شمال 1")
    }

    @Test
    fun aNameKeepsWhatBelongsToIt() {
        shows("4K Nature Channel", "4K Nature Channel")
        shows("Channel 720", "Channel 720")
        shows("VIP: North 1", "VIP: North 1")
        shows("24", "24")
        shows("HDTV North", "HDTV North")
    }

    @Test
    fun aNameOfNothingButDecorationStays() {
        shows("🎬🎬", "🎬🎬")
        shows(" - ", "-")
        assertEquals("HD", ChannelDisplayName.of("HD").name)
    }

    private val channel = ChannelEntity(id = 1, sourceId = 7, name = "8K: ⚽ North 1", streamUrl = "x", remoteId = "a")

    @Test
    fun aRenameIsShownExactlyAsTyped() {
        val typed = "⭐ Dad's HD: 4K"
        val names = ChannelNames(mapOf("7:a" to typed))
        assertEquals(ChannelDisplayName(typed, "7:LIVE:a"), names.of(channel))
        assertEquals(ChannelDisplayName("North 1", "7:LIVE:a"), ChannelNames().of(channel))
        // Also for a channel that already carries the user's name.
        val renamed = SectionCustomizations(itemNames = mapOf("7:a" to typed)).renamed(channel)
        assertEquals(typed, renamed.name)
        assertEquals(ChannelDisplayName(typed, "7:LIVE:a"), names.of(renamed))
        assertEquals("the guide still matches the provider's name", channel.matchName, renamed.matchName)
    }

    @Test
    fun aLabelStandsBesideTheNameUnlessTheCategorySaysIt() {
        val labels = setOf("PRIME", "TR VIP")
        val prime = channel.copy(name = "FR| PRIME: North 1 HD")
        val names = ChannelNames(labels = labels)
        assertEquals(ChannelDisplayName("North 1", "7:LIVE:a", "PRIME"), names.of(prime))
        assertEquals("TR VIP", names.of(channel.copy(name = "TR VIP: North 1")).label)
        assertEquals("not a label", ChannelDisplayName("Heroes: North", "7:LIVE:a"), names.of(channel.copy(name = "Heroes: North")))
        assertEquals("the title says it", null, names.inside(CategoryLabel("Prime Channels", "FR")).of(prime).label)
        assertEquals("the title's badge says it", null, names.inside(CategoryLabel("Channels", "FR PRIME")).of(prime).label)
        assertEquals("only as a word", "PRIME", names.inside(CategoryLabel("Primetime")).of(prime).label)
        assertEquals("PRIME", names.inside(CategoryLabel("France", "FR")).of(prime).label)
        val typed = ChannelNames(mapOf("7:a" to "PRIME: mine"), labels)
        assertEquals("as typed", ChannelDisplayName("PRIME: mine", "7:LIVE:a"), typed.of(prime))
    }

    @Test
    fun twentyThousandNamesAreCleanedInAMoment() {
        val started = System.nanoTime()
        repeat(20_000) { ChannelDisplayName.of("DE| 8K: ⚽ North Sports $it ᴴᴰ FHD") }
        repeat(20_000) { ChannelHeadings.titleOf("##### North Sports $it #####") }
        val ms = (System.nanoTime() - started) / 1_000_000
        assertTrue("took $ms ms", ms < 5_000)
    }
}
