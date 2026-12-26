package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

class SeriesCrossSeasonQueueTest {

    private fun episode(id: Long, season: Int, number: Int, name: String = "S${season}E$number") = EpisodeEntity(
        id = id,
        seriesId = 10L,
        seasonNumber = season,
        episodeNumber = number,
        name = name,
        streamUrl = "https://example.invalid/s${season}e$number.mkv",
    )

    @Test
    fun buildCrossSeasonQueue_queuesSeason2Episode1AfterSeason1Finale() {
        val episodes = listOf(
            episode(id = 4, season = 2, number = 2, name = "Grilled"),
            episode(id = 1, season = 1, number = 1, name = "Pilot"),
            episode(id = 3, season = 2, number = 1, name = "Seven Thirty-Seven"),
            episode(id = 2, season = 1, number = 7, name = "A No-Rough-Stuff-Type Deal"),
        )

        val queue = buildCrossSeasonQueue(episodes)
        assertEquals(listOf(1L, 2L, 3L, 4L), queue.map { it.id })

        val finaleIndex = queue.indexOfFirst { it.id == 2L }
        assertTrue("Season finale must have a next episode in the queue", finaleIndex + 1 < queue.size)
        val nextUp = queue[finaleIndex + 1]
        assertEquals(2, nextUp.seasonNumber)
        assertEquals(1, nextUp.episodeNumber)
        assertEquals("Seven Thirty-Seven", nextUp.name)
    }

    @Test
    fun buildCrossSeasonQueue_placesSpecialsAfterMainSeasons() {
        val episodes = listOf(
            episode(id = 10, season = 0, number = 1, name = "Special"),
            episode(id = 1, season = 1, number = 1),
            episode(id = 2, season = 2, number = 1),
        )

        val queue = buildCrossSeasonQueue(episodes)
        assertEquals(listOf(1L, 2L, 10L), queue.map { it.id })
    }
}
