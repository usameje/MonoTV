package tv.own.owntv.features.home

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity

class ContinueCardTest {
    private val film = MovieEntity(id = 1, sourceId = 9, categoryId = 50, name = "Film", streamUrl = "u")
    private val show = SeriesEntity(id = 2, sourceId = 9, categoryId = 60, name = "Show")
    private val s1e2 = EpisodeEntity(id = 12, seriesId = 2, seasonNumber = 1, episodeNumber = 2, name = "E2", streamUrl = "u")

    private val filmCard = ContinueCard(playId = 1, showId = null, positionMs = 60_000, durationMs = 120_000)
    private val showCard = ContinueCard(playId = 12, showId = 2, positionMs = 30_000, durationMs = 120_000, season = 1, episode = 2)

    private class Playlist(
        val films: List<MovieEntity> = emptyList(),
        val shows: List<SeriesEntity> = emptyList(),
        val episodes: List<EpisodeEntity> = emptyList(),
        val locked: Set<Long> = emptySet(),
    ) : ContinueLookup {
        override suspend fun movie(id: Long) = films.firstOrNull { it.id == id }
        override suspend fun episode(id: Long) = episodes.firstOrNull { it.id == id }
        override suspend fun show(id: Long) = shows.firstOrNull { it.id == id }
        override suspend fun allowed(categoryId: Long?) = categoryId !in locked
    }

    private fun outcome(card: ContinueCard, playlist: Playlist) = runBlocking { continueOutcome(card, playlist) }

    @Test fun ok_playsTheFilm_orTheEpisodeTheCardNames() {
        assertEquals(ContinueOutcome.PlayMovie(film), outcome(filmCard, Playlist(films = listOf(film))))
        val played = outcome(showCard, Playlist(shows = listOf(show), episodes = listOf(s1e2))) as ContinueOutcome.PlayEpisode
        assertEquals(show, played.show)
        assertEquals(showCard.season to showCard.episode, played.episode.seasonNumber to played.episode.episodeNumber)
    }

    @Test fun theBadge_namesTheEpisodeThatPlays_andAFilmHasNone() {
        val played = outcome(showCard, Playlist(shows = listOf(show), episodes = listOf(s1e2))) as ContinueOutcome.PlayEpisode
        assertEquals(played.episode.seasonNumber to played.episode.episodeNumber, showCard.episodeCode)
        assertNull(filmCard.episodeCode)
        assertNull(filmCard.copy(season = 1, episode = 2).episodeCode)
    }

    @Test fun aLockedCategory_playsNothing_evenWhenTheEpisodeIsGone() {
        assertEquals(ContinueOutcome.Locked, outcome(filmCard, Playlist(films = listOf(film), locked = setOf(50))))
        assertEquals(ContinueOutcome.Locked, outcome(showCard, Playlist(shows = listOf(show), episodes = listOf(s1e2), locked = setOf(60))))
        assertEquals(ContinueOutcome.Locked, outcome(showCard, Playlist(shows = listOf(show), locked = setOf(60))))
    }

    @Test fun aMissingEpisode_opensItsShow_andAMissingTitleIsGone() {
        assertEquals(ContinueOutcome.OpenShow(show), outcome(showCard, Playlist(shows = listOf(show))))
        assertEquals(ContinueOutcome.Gone, outcome(showCard, Playlist()))
        assertEquals(ContinueOutcome.Gone, outcome(filmCard, Playlist()))
        // An id a re-sync gave to another show's episode is not this one.
        assertEquals(ContinueOutcome.OpenShow(show), outcome(showCard, Playlist(shows = listOf(show), episodes = listOf(s1e2.copy(seriesId = 3)))))
    }

    @Test fun theBar_isTheResumePoint_andANextEpisodeHasNone() {
        assertEquals(0.25f, showCard.progress)
        assertNull(showCard.copy(positionMs = 0).progress)
        assertNull(showCard.copy(durationMs = 0).progress)
    }

    @Test fun backLandsOnTheSameCard_orTheFirst() {
        assertEquals("b", continueRestoreKey("b", listOf("a", "b")))
        assertEquals("a", continueRestoreKey("x", listOf("a", "b")))
        assertNull(continueRestoreKey(null, listOf("a", "b")))
        assertNull(continueRestoreKey("x", emptyList()))
    }
}
