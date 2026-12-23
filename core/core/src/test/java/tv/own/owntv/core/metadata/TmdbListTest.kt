package tv.own.owntv.core.metadata

import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TmdbListTest {
    private fun url(list: TmdbList, language: String = "ar", key: String? = "k") =
        list.url("https://api.example/", key, language, "DE", 2, LocalDate.of(2026, 12, 23))

    @Test
    fun `popular films and cinemas have their own path and country`() {
        assertEquals("https://api.example/3/movie/popular?page=2&region=DE&language=ar&api_key=k", url(TmdbList.MOVIE_POPULAR))
        assertEquals("https://api.example/3/movie/now_playing?page=2&region=DE", url(TmdbList.MOVIE_IN_THEATRES, language = "", key = null))
    }

    @Test
    fun `new on Netflix asks for a window of dates and for Netflix`() {
        val films = url(TmdbList.MOVIE_NEW_NETFLIX)
        assertTrue(films, "/3/discover/movie?" in films && "with_watch_providers=8" in films && "watch_region=DE" in films)
        assertTrue(films, "primary_release_date.gte=2026-06-26" in films && "primary_release_date.lte=2026-12-23" in films)
        val shows = url(TmdbList.SERIES_NEW_NETFLIX)
        assertTrue(shows, "/3/discover/tv?" in shows && "with_networks=213" in shows && "air_date.gte=2026-10-24" in shows)
        assertFalse(shows, "first_air_date" in shows)
    }

    @Test
    fun `each hub has four lists`() {
        assertEquals(4, TmdbList.of(MetadataType.MOVIE).size)
        assertEquals(4, TmdbList.of(MetadataType.TV).size)
    }
}
