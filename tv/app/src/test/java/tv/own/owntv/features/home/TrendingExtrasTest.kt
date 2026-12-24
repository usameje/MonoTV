package tv.own.owntv.features.home

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.MetadataImages

class TrendingExtrasTest {

    private val cache = MetadataCacheEntity(
        key = "movie:1",
        tmdbId = 1,
        imdbId = null,
        type = "movie",
        title = "New title",
        year = 2020,
        overview = "New overview",
        posterPath = null,
        backdropPath = "/backdrop.jpg",
        rating = 7.0,
        genresJson = "[\"Drama\",\"Thriller\"]",
        castJson = null,
        trailerKey = null,
        logoPath = "/logo.png",
        updatedAt = 0L,
        certification = "PG-13",
    )

    @Test
    fun `maps title overview backdrop genres logo and certification from cache`() {
        val extras = trendingExtrasFrom(cache)

        assertEquals("New title", extras.title)
        assertEquals("New overview", extras.overview)
        assertEquals(MetadataImages.backdrop("/backdrop.jpg", size = "w1280"), extras.backdropUrl)
        assertEquals(listOf("Drama", "Thriller"), extras.genres)
        assertEquals(MetadataImages.logo("/logo.png"), extras.logoUrl)
        assertEquals("PG-13", extras.certification)
    }

    @Test
    fun `null cache maps to empty extras`() {
        assertEquals(TrendingExtras(), trendingExtrasFrom(null))
    }

    @Test
    fun `blank text and backdrop become null`() {
        val extras = trendingExtrasFrom(cache.copy(title = " ", overview = "", backdropPath = " "))
        assertNull(extras.title)
        assertNull(extras.overview)
        assertNull(extras.backdropUrl)
    }
}
