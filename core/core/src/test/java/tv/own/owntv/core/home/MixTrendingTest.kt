package tv.own.owntv.core.home

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.TrendingItemEntity
import tv.own.owntv.core.model.MediaType

class MixTrendingTest {
    private fun films(count: Int) = (1..count).map {
        TrendingHomeItem.Movie(snapshot(it, MediaType.MOVIE), MovieEntity(id = it.toLong(), sourceId = 1, name = "m$it", streamUrl = "u$it"))
    }

    private fun shows(count: Int) = (101..100 + count).map {
        TrendingHomeItem.Series(snapshot(it, MediaType.SERIES), SeriesEntity(id = it.toLong(), sourceId = 1, name = "s$it"))
    }

    private fun mix(films: Int, shows: Int) = mixTrending(films(films), shows(shows)).map { it.snapshot.tmdbId }

    @Test fun `ten of each become five and five in turn`() =
        assertEquals(listOf(1, 101, 2, 102, 3, 103, 4, 104, 5, 105), mix(10, 10))

    @Test fun `a type that runs short leaves its places to the other`() {
        assertEquals(listOf(1, 101, 2, 102, 3, 4, 5, 6, 7, 8), mix(10, 2))
        assertEquals(listOf(1, 101, 2, 102, 103, 104, 105, 106, 107, 108), mix(2, 10))
    }

    @Test fun `too few are not shown`() = assertEquals(emptyList<Int>(), mix(2, 1))

    private fun snapshot(id: Int, type: MediaType) = TrendingItemEntity(
        sourceId = 1, position = id, tmdbId = id, mediaType = type, trendingRank = id, providerItemId = id.toLong(),
        providerRemoteId = null, providerStableKey = "$id", providerRawName = "$id", canonicalTitle = "$id",
        providerLanguage = null, advertisedQuality = null, advertisedCapabilities = null, localizedTitle = "$id",
        originalTitle = null, year = null, overview = null, posterPath = null, backdropPath = null, rating = null,
        trailerKey = null, generationId = "g", refreshedAt = 0,
    )
}
