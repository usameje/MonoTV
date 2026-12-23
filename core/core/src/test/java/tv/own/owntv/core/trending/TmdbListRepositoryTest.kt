package tv.own.owntv.core.trending

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.core.catalog.ProviderCatalogMetadataParser
import tv.own.owntv.core.database.dao.TrendingCatalogRow
import tv.own.owntv.core.metadata.MetadataType
import tv.own.owntv.core.metadata.TmdbList
import tv.own.owntv.core.metadata.TrendingCandidate
import tv.own.owntv.core.model.MediaType

class TmdbListRepositoryTest {
    private fun title(name: String, rank: Int) = TrendingCandidate(
        tmdbId = rank, type = MetadataType.MOVIE, localizedTitle = name, originalTitle = null, year = 2026,
        overview = "text", posterPath = "/p.jpg", backdropPath = "/b.jpg", rating = 7.0, popularity = 1.0, trendingRank = rank,
    )

    private fun row(id: Long, name: String, categoryId: Long, quality: Int = 0): TrendingCatalogRow {
        val parsed = ProviderCatalogMetadataParser.parse(name, 2026)
        return TrendingCatalogRow(
            id = id, sourceId = 1, categoryId = categoryId, name = name, year = 2026, remoteId = null, sortOrder = id.toInt(),
            canonicalTitle = parsed.canonicalTitle, titleSignature = parsed.titleSignature, parsedYear = 2026,
            providerLanguage = null, qualityRank = quality, advertisedCapabilities = null,
        )
    }

    private suspend fun ids(rows: List<TrendingCatalogRow>, blocked: Set<Long> = emptySet(), limit: Int = 10) =
        TmdbListRepository.matchIds(listOf(title("Silver River", 2), title("Northern Lights", 1)), MediaType.MOVIE, "en", limit, blocked) { signatures ->
            rows.filter { it.titleSignature in signatures }
        }

    @Test
    fun `titles come in the list's order, up to the limit`() = runTest {
        val rows = listOf(row(1, "Silver River", 5), row(2, "Northern Lights", 5), row(3, "Something Else", 5))
        assertEquals(listOf(2L, 1L), ids(rows))
        assertEquals(listOf(2L), ids(rows, limit = 1))
    }

    @Test
    fun `a copy in a hidden category gives way to another one`() = runTest {
        val rows = listOf(row(1, "Northern Lights", 9, quality = 4), row(2, "Northern Lights", 5))
        assertEquals(listOf(1L), ids(rows))
        assertEquals(listOf(2L), ids(rows, blocked = setOf(9L)))
    }

    @Test
    fun `a list is due after its day, without a download and after a wrong clock`() {
        val now = 1_000_000_000L
        assertTrue(TmdbListRepository.isDue(null, now))
        assertFalse(TmdbListRepository.isDue(now - 1_000, now))
        assertTrue(TmdbListRepository.isDue(now - TrendingScheduleStore.FETCH_INTERVAL_MS, now))
        assertTrue(TmdbListRepository.isDue(now + 5_000, now))
    }

    @Test
    fun `a stored list keeps what matching needs`() {
        val stored = TmdbListStore.Stored(42, listOf(title("Silver River", 3)))
        val back = TmdbListStore.decodeList(TmdbList.MOVIE_POPULAR, TmdbListStore.encodeList(stored))
        assertEquals(42L, back.fetchedAt)
        assertEquals(stored.titles.map { it.copy(overview = null, backdropPath = null) }, back.titles)
    }

    @Test
    fun `a device without a usable country counts as the US`() {
        assertEquals("DE", TmdbListRepository.regionOf("de"))
        assertEquals("US", TmdbListRepository.regionOf(""))
        assertEquals("US", TmdbListRepository.regionOf("419"))
    }
}
