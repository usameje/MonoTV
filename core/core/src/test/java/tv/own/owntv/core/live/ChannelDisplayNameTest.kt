package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.matchName

/** Names as a screen shows them. All names are invented. */
class ChannelDisplayNameTest {

    private fun shows(raw: String, name: String, quality: String?) =
        assertEquals(raw, ChannelDisplayName(name, quality), ChannelDisplayName.of(raw))

    @Test
    fun prefixesTagsAndEmojiComeOff() {
        shows("8K: ⚽ North Sports 1", "North Sports 1", null)
        shows("DE| North Cinema ᴴᴰ", "North Cinema", "HD")
        shows("[UK] South News FHD HEVC", "South News", "FHD")
        shows("8K: DE| North 1", "North 1", null)
        shows("DE| 4K | North 1", "North 1", "4K")
        shows("🎬 South Films 🎬 4K", "South Films", "4K")
        shows("South SD", "South", null)
        shows("شمال 1 HD", "شمال 1", "HD")
    }

    @Test
    fun aNameKeepsWhatBelongsToIt() {
        shows("4K Nature Channel", "4K Nature Channel", "4K")
        shows("Channel 720", "Channel 720", null)
        shows("VIP: North 1", "VIP: North 1", null)
        shows("24", "24", null)
        shows("HDTV North", "HDTV North", null)
    }

    @Test
    fun aNameOfNothingButDecorationStays() {
        shows("🎬🎬", "🎬🎬", null)
        shows(" - ", "-", null)
        assertEquals("HD", ChannelDisplayName.of("HD").name)
    }

    @Test
    fun theQualityComesFromTheProvidersNameWhenTheStoredOneWasShortened() {
        assertEquals(ChannelDisplayName("North 1", "4K"), ChannelDisplayName.of("North 1", "North 1 4K"))
    }

    private val channel = ChannelEntity(id = 1, sourceId = 7, name = "8K: ⚽ North 1", streamUrl = "x", remoteId = "a")

    @Test
    fun aRenameIsShownExactlyAsTyped() {
        val typed = "⭐ Dad's HD: 4K"
        val names = ChannelNames(mapOf("7:a" to typed))
        assertEquals(ChannelDisplayName(typed, null), names.of(channel))
        assertEquals(ChannelDisplayName("North 1", null), ChannelNames().of(channel))
        // Also for a channel that already carries the user's name.
        val renamed = SectionCustomizations(itemNames = mapOf("7:a" to typed)).renamed(channel)
        assertEquals(typed, renamed.name)
        assertEquals(ChannelDisplayName(typed, null), names.of(renamed))
        assertEquals("the guide still matches the provider's name", channel.matchName, renamed.matchName)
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
