package tv.own.owntv.features.details

import java.lang.reflect.Proxy
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MetadataMatchEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository

/** What the "Related" cards read from TMDB's stored rows. */
class SimilarTitlesTest {
    private fun row(key: String, title: String) = MetadataCacheEntity(
        key = key, tmdbId = 7, imdbId = null, type = key.substringBefore(':'), title = title, year = 2011,
        overview = null, posterPath = "/$title.jpg", backdropPath = null, rating = 8.0, genresJson = null,
        castJson = null, trailerKey = null, logoPath = null, updatedAt = 1L,
    )

    /** A dao that holds one match per key asked for (all of TMDB id 7) and [rows]. */
    @Suppress("UNCHECKED_CAST")
    private fun dao(vararg rows: MetadataCacheEntity) = Proxy.newProxyInstance(
        MetadataDao::class.java.classLoader, arrayOf(MetadataDao::class.java),
    ) { _, method, args ->
        val keys = args[0] as List<String>
        when (method.name) {
            "getMatches" -> keys.map { MetadataMatchEntity(it, "tv", 7, 1.0, 1L) }
            "getCaches" -> rows.filter { it.key in keys }
            else -> error(method.name)
        }
    } as MetadataDao

    @Test
    fun `a related show never takes the film with the same TMDB number`() = runBlocking {
        val show = SeriesEntity(id = 1, sourceId = 1, name = "Show", remoteId = "1")
        val film = row(MetadataRepository.cacheKey(7, "ar"), "Film")
        val own = row(MetadataRepository.tvCacheKey(7, "ar"), "Show")
        assertEquals(mapOf(1L to own), readCachedSeriesMetadata(dao(film, own), listOf(show), true, "ar"))
        assertEquals(emptyMap<Long, MetadataCacheEntity>(), readCachedSeriesMetadata(dao(film), listOf(show), true, "ar"))
    }

    @Test
    fun `a related film fills in when its facts arrive`() {
        val film = MovieEntity(id = 1, sourceId = 1, name = "raw", streamUrl = "")
        val card = similarMovieItem(film, null, MetadataMode.TMDB_ONLY, null)
        assertEquals(null, card.posterUrl)
        assertSame(card, card.withFresh(null, MetadataMode.TMDB_ONLY))
        val filled = card.withFresh(row("movie:7", "Film"), MetadataMode.TMDB_ONLY)
        assertEquals("Film", filled.displayTitle)
        assertEquals("2011", filled.year)
        assertEquals(true, filled.posterUrl?.endsWith("/Film.jpg"))
    }

    @Test
    fun `a related show fills in and keeps its local rating`() {
        val card = similarSeriesItem(SeriesEntity(id = 1, sourceId = 1, name = "raw"), null, MetadataMode.TMDB_ONLY, 6.5)
        val filled = card.withFresh(row("tv:7", "Show"), MetadataMode.TMDB_ONLY)
        assertEquals("Show", filled.displayTitle)
        assertEquals(true, filled.posterUrl?.endsWith("/Show.jpg"))
        assertEquals(6.5, filled.localImdbRating!!, 0.0)
    }
}
