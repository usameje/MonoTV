package tv.own.owntv.ui.components.mono.player

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge

class NextEpisodeContentTest {
    private val code = formatSeasonEpisodeBadge(1, 3)

    private fun content(title: String?, show: String? = "Lost", season: Int? = 1, number: Int? = 3, pictures: List<String> = emptyList()) =
        nextEpisodeContent(MediaMeta(title = title, subtitle = show, seasonNumber = season, episodeNumber = number, pictureUrls = pictures))

    private fun assertTitle(expected: String?, raw: String?) = assertEquals(raw, NextEpisodeContent("Lost", code, expected), content(raw))

    @Test fun aPlainTitle_isKept() {
        assertTitle("Tabula Rasa", "Tabula Rasa")
        assertTitle("Lost Souls", "Lost Souls")
    }

    @Test fun theShowsNameAndTheCode_areNotSaidTwice() {
        assertTitle("Tabula Rasa", "Lost - S01E03 - Tabula Rasa")
        assertTitle("Tabula Rasa", "S01E03 Tabula Rasa")
        assertTitle("Tabula Rasa", "Lost 1x03 Tabula Rasa")
        assertTitle("Tabula Rasa", "EN - Lost - S01E03 - Tabula Rasa")
        assertTitle("Tabula Rasa", "Lost (2004) S01 E03 - Tabula Rasa")
        assertTitle("Tabula Rasa", "Tabula Rasa S01E03")
    }

    @Test fun aTitleThatIsOnlyTheShowAndCode_orMissing_leavesTheCode() {
        for (raw in listOf("Lost S01E03", "EN - Lost - S01E03", "Lost", "S01E03", "", null)) assertTitle(null, raw)
    }

    @Test fun anEpisodeWithNoTitle_hasTheShowAndTheCode() {
        for (raw in listOf(null, "", "  ")) assertEquals(NextEpisodeContent("Lost", code, null), content(raw))
    }

    @Test fun withoutAShow_theTitleIsTheHeading() {
        assertEquals(NextEpisodeContent("Tabula Rasa", code, null), content("Tabula Rasa", show = null))
        assertEquals(NextEpisodeContent("Clip", null, null), content("Clip", show = null, season = null, number = null))
        assertEquals(NextEpisodeContent(null, null, null), nextEpisodeContent(null))
    }

    @Test fun pictures_keepTheirOrder_andMayBeMissing() {
        assertEquals(listOf("still", "backdrop"), content("Tabula Rasa", pictures = listOf("still", "backdrop")).pictures)
        assertEquals(emptyList<String>(), content("Tabula Rasa").pictures)
    }

    @Test fun crossSeasonTransition_marksSeasonPremiere() {
        val premiere = nextEpisodeContent(
            MediaMeta(title = "Seven Thirty-Seven", subtitle = "Breaking Bad", seasonNumber = 2, episodeNumber = 1),
            currentSeason = 1,
        )
        assertEquals(2, premiere.seasonPremiere)
        assertEquals("Seven Thirty-Seven", premiere.title)

        val sameSeason = nextEpisodeContent(
            MediaMeta(title = "Grilled", subtitle = "Breaking Bad", seasonNumber = 2, episodeNumber = 2),
            currentSeason = 2,
        )
        assertEquals(null, sameSeason.seasonPremiere)
    }
}
