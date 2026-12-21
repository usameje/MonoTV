package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

class SeriesPlaybackCursorTest {
    private fun ep(season: Int, number: Int, series: Long = 1L) = EpisodeEntity(
        id = series * 10_000 + season * 100L + number, seriesId = series, seasonNumber = season, episodeNumber = number,
        name = "S${season}E$number", streamUrl = "u",
    )

    /** Two seasons with a gap in the numbers, and Specials. */
    private val show = listOf(ep(0, 1), ep(1, 1), ep(1, 2), ep(3, 1), ep(3, 2))

    @Test fun autoNextInTheSeason_movesLastPlayed() {
        val cursor = SeriesPlaybackCursor().apply { opened(ep(1, 1), null) }
        cursor.playing(ep(1, 1), openSeriesId = 1L)
        cursor.playing(ep(1, 2), openSeriesId = 1L)
        assertEquals(ep(1, 2).id, cursor.lastPlayed.value)
        assertEquals(1, cursor.season.value)
    }

    @Test fun autoNextIntoTheNextSeason_movesLastPlayedAndTheSeason() {
        val cursor = SeriesPlaybackCursor().apply { opened(ep(1, 2), ep(1, 1).id) }
        cursor.playing(ep(1, 2), openSeriesId = 1L)
        val opener = nextSeasonOpener(show, ep(1, 2))!!
        cursor.playing(opener, openSeriesId = 1L)
        assertEquals(ep(3, 1).id, cursor.lastPlayed.value)
        assertEquals(3, cursor.season.value)
    }

    @Test fun nextSeason_skipsGaps_specialsAreLast_andThenTheShowEnds() {
        assertEquals(ep(3, 1), nextSeasonOpener(show, ep(1, 2)))
        assertEquals(ep(0, 1), nextSeasonOpener(show, ep(3, 2)))
        assertNull(nextSeasonOpener(show, ep(0, 1)))
    }

    @Test fun anotherShowPlaying_leavesTheOpenPageAlone() {
        val cursor = SeriesPlaybackCursor().apply { opened(ep(3, 1), ep(1, 2).id) }
        cursor.playing(ep(5, 7, series = 2L), openSeriesId = 1L)
        assertEquals(ep(1, 2).id, cursor.lastPlayed.value)
        assertEquals(3, cursor.season.value)
    }

    @Test fun nextUp_firstThenResumeThenNextAcrossSeasonsThenNothing() {
        assertEquals(ep(1, 1), nextUpEpisode(show, null, false))
        assertEquals(ep(1, 2), nextUpEpisode(show, ep(1, 2).id, lastFinished = false))
        assertEquals(ep(1, 2), nextUpEpisode(show, ep(1, 1).id, lastFinished = true))
        assertEquals(ep(3, 1), nextUpEpisode(show, ep(1, 2).id, lastFinished = true))
        assertNull(nextUpEpisode(show, ep(0, 1).id, lastFinished = true))
        assertNull(nextUpEpisode(emptyList(), null, false))
    }
}
