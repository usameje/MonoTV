package tv.own.owntv.player

import okhttp3.OkHttpClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.skip.RawSkipSegment
import tv.own.owntv.core.skip.SkipKind
import tv.own.owntv.core.skip.SkipSegmentRepository
import tv.own.owntv.core.skip.TheIntroDbClient
import tv.own.owntv.core.subtitles.OpenSubtitlesAccountManager
import tv.own.owntv.core.subtitles.OpenSubtitlesAuthStore
import tv.own.owntv.core.subtitles.OpenSubtitlesClient
import tv.own.owntv.core.subtitles.SubtitleController
import tv.own.owntv.core.subtitles.SubtitleRepository

/** The parts of a film come from the skip service, by the film's TMDB id. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SkipSegmentControllerTest {
    private val h = MpvHarness()
    private val asked = mutableListOf<Int>()
    private val client = OpenSubtitlesClient(OkHttpClient(), h.settings)
    private val accounts = OpenSubtitlesAccountManager(client, OpenSubtitlesAuthStore(h.app))
    private val subtitles = SubtitleController(
        h.app, SubtitleRepository(h.app, client, accounts, OkHttpClient(), inert()), accounts, h.settings, h.player,
    )
    private val skip = SkipSegmentController(h.player, subtitles, SkipSegmentRepository(lookup = { key, _ ->
        asked += key.tmdbId
        TheIntroDbClient.Lookup.Found(listOf(RawSkipSegment(SkipKind.INTRO, 10_000, 70_000))) to null
    }), h.settings)

    private fun playFilm(tmdbId: Long?) {
        h.playFilm("http://example.test/film.mkv")
        subtitles.setMovie(1, MovieEntity(id = 1, sourceId = 1, remoteId = "1", name = "Film", streamUrl = "http://example.test/film.mkv"), tmdbId)
        h.opened(positionSecs = 20, durationSecs = 5_400)
    }

    @Test
    fun theIntroOfAKnownFilmGetsItsButton() {
        playFilm(tmdbId = 42)
        assertEquals(listOf(42), asked)
        assertEquals(SkipKind.INTRO, skip.active.value?.segment?.kind)
        assertEquals(70_000L, skip.active.value?.segment?.endMs)
    }

    @Test
    fun aFilmWithoutATmdbIdIsNotLookedUp() {
        playFilm(tmdbId = null)
        assertEquals(emptyList<Int>(), asked)
        assertNull(skip.active.value)
    }
}
