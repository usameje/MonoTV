package tv.own.owntv.features.series

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity

class SeriesPlaybackCursorTest {
    private fun ep(
        season: Int, number: Int, series: Long = 1L,
        remoteId: String? = null, streamUrl: String = "u",
    ) = EpisodeEntity(
        id = series * 10_000 + season * 100L + number, seriesId = series, seasonNumber = season, episodeNumber = number,
        name = "S${season}E$number", streamUrl = streamUrl, remoteId = remoteId,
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

    @Test fun finishedEpisode_matchesStalkerByContentKey_whenThePlayedUrlIsMinted() {
        val stalkerShow = listOf(
            ep(1, 1, remoteId = "101", streamUrl = "cmd-season-1"),
            ep(1, 2, remoteId = "102", streamUrl = "cmd-season-1"),
            ep(2, 1, remoteId = "201", streamUrl = "cmd-season-2"),
        )
        val finished = finishedEpisode(
            stalkerShow,
            sourceId = 7L,
            currentContentKey = tv.own.owntv.core.player.enginePinKey(7L, "EPISODE", "102"),
            currentUrl = "http://portal/minted/play/token-1",
        )
        assertEquals(stalkerShow[1], finished)
        assertEquals(stalkerShow[2], nextSeasonOpener(stalkerShow, finished!!))
    }

    @Test fun finishedEpisode_withoutContentKey_fallsBackToTheStreamUrl() {
        val rows = listOf(
            ep(1, 1, streamUrl = "ep-1"),
            ep(1, 2, streamUrl = "ep-2"),
            ep(2, 1, streamUrl = "ep-3"),
        )
        val finished = finishedEpisode(rows, sourceId = 7L, currentContentKey = null, currentUrl = "ep-2")
        assertEquals(rows[1], finished)
        assertEquals(rows[2], nextSeasonOpener(rows, finished!!))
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

    private val now = 1_000_000L

    private fun mark(target: EpisodeEntity, completed: Set<EpisodeEntity> = emptySet(), last: EpisodeEntity? = null, lastAt: Long = 0L) =
        watchedUpTo(show, target, completed.map { it.id }.toSet(), last, lastAt, now)

    @Test fun watchedUpToHere_coversEarlierSeasons_notTheSpecials_andEndsNow() {
        val marks = mark(ep(3, 1))
        assertEquals(listOf(ep(1, 1), ep(1, 2), ep(3, 1)).map { it.id }, marks.map { it.episodeId })
        // Rising times ending at the target: the episode after it is the next one.
        assertEquals(listOf(now - 2, now - 1, now), marks.map { it.at })
        assertEquals(ep(3, 2), nextUpEpisode(show, marks.maxBy { it.at }.episodeId, lastFinished = true))
    }

    @Test fun watchedUpToHere_skipsWhatIsWatched_butStillEndsAtTheTarget() {
        assertEquals(listOf(ep(1, 2).id, ep(3, 1).id), mark(ep(3, 1), completed = setOf(ep(1, 1))).map { it.episodeId })
        val targetWatched = mark(ep(3, 1), completed = setOf(ep(3, 1)), last = ep(3, 1), lastAt = 10L)
        assertEquals(ep(3, 1).id, targetWatched.last().episodeId)
        assertEquals(now, targetWatched.last().at)
    }

    @Test fun watchedUpToHere_keepsThePlaceOfAUserFurtherOn() {
        val marks = mark(ep(1, 2), completed = setOf(ep(1, 2)), last = ep(3, 1), lastAt = 500L)
        assertEquals(listOf(WatchedMark(ep(1, 1).id, 499L)), marks)
    }

    @Test fun watchedUpToASpecial_isTheSpecialsBeforeIt_notTheWholeShow() {
        val withSpecials = show + ep(0, 2) + ep(0, 3)
        assertEquals(listOf(ep(0, 1), ep(0, 2)), episodesUpTo(withSpecials, ep(0, 2)))
        assertEquals(listOf(ep(1, 1)), episodesUpTo(withSpecials, ep(1, 1)))
    }
}
