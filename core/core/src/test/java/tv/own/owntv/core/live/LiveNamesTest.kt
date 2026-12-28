package tv.own.owntv.core.live

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.EpgMatcher
import tv.own.owntv.core.sports.ChannelFacets

/** The one cleaning of channel, category and heading names. All names are invented. */
class LiveNamesTest {

    private fun name(raw: String, shown: String) = assertEquals(raw, shown, LiveNames.read(raw).name)
    private fun rank(raw: String, rank: Int) {
        assertEquals(raw, rank, LiveNames.read(raw).qualityRank)
        assertEquals(raw, rank, ChannelFacets.of(raw).qualityRank)
    }

    @Test
    fun eightKIsABrandAndNeverAQuality() {
        listOf("8K: North 1", "8K | North 1", "8K North 1", "North 1 8K", "North 1 ⁸ᴷ", "[8K] North 1", "AR 8K: North 1").forEach {
            name(it, "North 1")
            rank(it, 0)
            assertEquals(it, emptyList<String>(), LiveNames.read(it).tags)
        }
        name("North 8K Sports", "North 8K Sports")
        rank("North 8K Sports", 0)
    }

    @Test
    fun theQualityComesFromTheOtherTagsAndTheLastOneWins() {
        rank("8K: North 1 HD", 2)
        rank("8K North 3840P", 4)
        rank("North 2160P", 4)
        rank("4K: North 1 HD", 2)
        rank("HD: North 1 ⁴ᴷ", 4)
        rank("4K: North 1 8K", 4)
        rank("FHD: North 1", 3)
        rank("North HD HEVC", 2)
        rank("North FHD Sports", 3)
        rank("North SD", 1)
        name("8K North 3840P", "North")
    }

    @Test
    fun oneCircledLetterAtTheEndIsAMark() {
        name("North 1 Ⓖ", "North 1")
        name("DE| North Ⓨ ", "North")
        name("Ⓝorth", "North")
    }

    @Test
    fun aBrandNeverPutsAChannelFirst() {
        fun version(id: Long, name: String) = ChannelVersion(
            ChannelEntity(id = id, sourceId = 1, name = name, streamUrl = "x"), name, emptyList(), ChannelFacets.of(name).qualityRank, null, null,
        )
        val ordered = ChannelVersionRules.ordered(listOf(version(1, "8K: North 1"), version(2, "North 1 HD"), version(3, "8K: North 1 4K")), listOf(1L))
        assertEquals(listOf(3L, 2L, 1L), ordered.map { it.channel.id })
    }

    @Test
    fun aBallInsideAWordIsItsLetterO() {
        name("NORTH SP⚽RTS", "NORTH SPORTS")
        name("north sp⚽rts", "north sports")
        name("N🏀rth", "North")
        name("F⚽⚽TBALL 1", "FOOTBALL 1")
        name("SP⚽️RTS", "SPORTS")
        name("СП⚽РТ", "СПОРТ")
        name("⚽ North", "North")
        name("North ⚽ Sports", "North Sports")
        name("NORTH⚽", "NORTH")
        name("NORTH⚽HD", "NORTH")
        name("رياضة⚽شمال", "رياضة شمال")
        name("SP🎬RTS", "SP RTS")
    }

    @Test
    fun arrowsRaisedLettersAndLeftoverSeparatorsComeOff() {
        name("▼ North ▼", "North")
        name("North Sports /", "North Sports")
        name("| North - Sports ·", "North - Sports")
        name("North ᴴᴱⱽᶜ", "North")
        name("North ʰᵉᵛᶜ", "North")
        name("North ⱽ", "North")
        name("North ꟳᴴᴰ", "North")
        name("North ᴿᴬᵂ ᴴᴰ", "North")
        name("DE| North\u200E SD", "North")
        name("North (HD) [HEVC]", "North")
        name("SD North Sports", "North Sports")
    }

    @Test
    fun aHalfRaisedTagComesOffWhole() {
        name("North Fᴴᴰ", "North")
        rank("North Fᴴᴰ", 3)
        name("North Uᴴᴰ", "North")
        name("North 4ᴷ", "North")
        rank("North 4ᴷ", 4)
        name("North 1Fᴴᴰ", "North 1")
        name("North ᶠHD", "North")
        name("North Hᴱⱽᶜ", "North")
        name("North 1080ᴾ", "North")
    }

    @Test
    fun aLetterOfTheNameStays() {
        name("North F1", "North F1")
        name("Sport F", "Sport F")
        name("North F1ᴴᴰ", "North F1")
        name("Golfᴴᴰ", "Golf")
        name("Sport F ᴴᴰ", "Sport F")
        name("Monday RAW", "Monday RAW")
        name("UHD 1", "UHD 1")
        name("Canal+", "Canal+")
        name("KIDS | North", "KIDS | North")
        name("4K Nature Channel", "4K Nature Channel")
        name("VIP: North 1", "VIP: North 1")
        name("Channel 720", "Channel 720")
    }

    @Test
    fun aNameOfNothingButTagsKeepsSomethingToShow() {
        assertEquals(LiveName("8K", listOf("AR"), listOf("HD"), 2), LiveNames.read("AR| 8K ᴴᴰ"))
        assertEquals(LiveName("HD", listOf("DE"), emptyList(), 2), LiveNames.read("DE| HD"))
        name("ᴺᴼᴿᵀᴴ", "NORTH")
        name("🎬🎬", "🎬🎬")
        name("", "")
    }

    @Test
    fun matchingStillReadsTheProvidersName() {
        val facets = ChannelFacets.of("DE| North SP⚽RTS ᴴᴰ")
        assertEquals("North SP⚽RTS", facets.name)
        assertEquals("DE", facets.country)
        assertEquals(EpgMatcher.normalizeForEpg("North SP⚽RTS"), facets.portableKey)
    }

    @Test
    fun twentyThousandHardNamesAreReadInAMoment() {
        val started = System.nanoTime()
        repeat(20_000) { LiveNames.read("AR| 8K: ⚽ North SP⚽RTS $it Fᴴᴰ ᴴᴱⱽᶜ / ▼") }
        val ms = (System.nanoTime() - started) / 1_000_000
        println("20,000 names in $ms ms")
        assertEquals("North SPORTS 7", LiveNames.read("AR| 8K: ⚽ North SP⚽RTS 7 Fᴴᴰ ᴴᴱⱽᶜ / ▼").name)
        assertTrue("took $ms ms", ms < 5_000)
    }
}
