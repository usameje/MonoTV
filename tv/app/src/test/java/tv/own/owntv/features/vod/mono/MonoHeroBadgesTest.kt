package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.ui.shared.components.TechBadgeTone

class MonoHeroBadgesTest {

    @Test
    fun theAgeRatingStaysOutAndTheRestFollowTheDetailsOrder() {
        val badges = monoHeroBadges("Film 2024", "16", qualityRank = 4, advertisedCapabilities = "Dolby Vision • 5.1 Audio", subtitleLang = "en")
        assertEquals(listOf("4K", "Dolby Vision", "5.1", "CC"), badges.map { it.text })
    }

    @Test
    fun aCodeWithoutAnAgeDropsNoOtherBadge() {
        assertEquals(listOf("4K"), monoHeroBadges("Film 2024", "NR", 4, null, null).map { it.text })
    }

    @Test
    fun aCinemaRecordingShowsItsWarningAndNoQuality() {
        val badges = monoHeroBadges("Film 2024 CAM", null, qualityRank = 3, advertisedCapabilities = null, subtitleLang = null)
        assertEquals(1, badges.size)
        assertEquals(TechBadgeTone.Warning, badges.single().tone)
    }

    @Test
    fun sdShowsNoBadge() {
        assertEquals(emptyList<String>(), monoHeroBadges("Film", null, 1, null, null).map { it.text })
    }
}
