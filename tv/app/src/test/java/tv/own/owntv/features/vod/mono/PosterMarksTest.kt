package tv.own.owntv.features.vod.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.dao.SeriesProgressRow
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataMode

class PosterMarksTest {
    private fun film(id: Long, at: Long, of: Long) =
        PlaybackProgressEntity(profileId = 1, mediaType = MediaType.MOVIE, itemId = id, positionMs = at, durationMs = of, updatedAt = 0)

    private fun show(id: Long, at: Long) = SeriesProgressRow(id, at, 100, 0)

    @Test
    fun `a film shows its real progress and a full bar from 95 percent`() {
        val marks = filmMarks(listOf(film(1, 25, 100), film(2, 95, 100), film(3, 10, 0)))
        assertEquals(PosterMark(false, 0.25f), marks[1])
        assertEquals(PosterMark(true, null), marks[2])
        assertNull(marks[3])
    }

    @Test
    fun `a show is finished with its last episode, not with the one watched last`() {
        val marks = showMarks(listOf(show(1, 50), show(2, 100), show(3, 100)), finished = listOf(3))
        assertEquals(PosterMark(false, 0.5f), marks[1])
        assertNull(marks[2])
        assertEquals(PosterMark(true, null), marks[3])
    }

    @Test
    fun `the user's own name stands on card and hero as typed, without the logo`() {
        val art = MetadataCacheEntity(
            key = "k", tmdbId = 1, imdbId = null, type = "movie", title = "T", year = null, overview = null, posterPath = null, backdropPath = null,
            rating = null, genresJson = null, castJson = null, trailerKey = null, logoPath = "/l.png", updatedAt = 1L,
        )
        val film = MovieEntity(sourceId = 1, name = "DE| mine", streamUrl = "").also { it.ownName = "DE| mine" }
        val show = SeriesEntity(sourceId = 1, name = "DE| mine").also { it.ownName = "DE| mine" }
        assertEquals("DE| mine", film.cardTitle())
        assertEquals("mine", film.copy().cardTitle())
        val heroes = listOf(
            movieHubHeroContent(film, null, art, MetadataMode.TMDB_ONLY, null, "", null, ", "),
            seriesHubHeroContent(show, null, art, MetadataMode.TMDB_ONLY, null, "", null, ", "),
        )
        heroes.forEach {
            assertEquals("DE| mine", it.title)
            assertNull(it.logo)
        }
    }
}
