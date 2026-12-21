package tv.own.owntv.core.database

import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.database.dao.rankedPaging
import tv.own.owntv.core.database.dao.rankedPagingInCategory
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType

/**
 * The "Highest rated" paging lists against the real SQL: titles with enough votes come first, best
 * rating first; obscure titles at 10.0 (a provider-only rating, too few votes) are still listed, but only
 * after every qualifying one, in every scope (all sources, one category) for movies and series.
 */
@RunWith(AndroidJUnit4::class)
class RankedPagingDaoTest {

    private lateinit var db: OwnTVDatabase
    private var source = 0L
    private var action = 0L
    private var drama = 0L

    @Before
    fun setUp() = runBlocking {
        db = ownTVTestDatabase()
        source = db.sourceDao().insert(SourceEntity(name = "Test", type = SourceType.M3U, url = "http://test"))
        val ids = db.categoryDao().insertAll(
            listOf(
                CategoryEntity(sourceId = source, mediaType = MediaType.MOVIE, name = "Action"),
                CategoryEntity(sourceId = source, mediaType = MediaType.MOVIE, name = "Drama"),
            ),
        )
        action = ids[0]
        drama = ids[1]
    }

    @After
    fun tearDown() = db.close()

    private fun movie(name: String, ratingX10: Int, ratingSource: String, category: Long, tmdbId: Int? = null) = MovieEntity(
        sourceId = source, categoryId = category, name = name, streamUrl = "http://test/$name", remoteId = name,
        effectiveRatingX10 = ratingX10, ratingSource = ratingSource, providerTmdbId = tmdbId,
    )

    private fun series(name: String, ratingX10: Int, ratingSource: String, category: Long, tmdbId: Int? = null) = SeriesEntity(
        sourceId = source, categoryId = category, name = name, remoteId = name,
        effectiveRatingX10 = ratingX10, ratingSource = ratingSource, providerTmdbId = tmdbId,
    )

    private suspend fun votes(type: String, tmdbId: Int, count: Int?) = db.metadataDao().upsertCache(
        MetadataCacheEntity(
            key = "$type:$tmdbId", tmdbId = tmdbId, imdbId = null, type = type, title = "t", year = null,
            overview = null, posterPath = null, backdropPath = null, rating = 10.0, genresJson = null,
            castJson = null, trailerKey = null, logoPath = null, updatedAt = 1, voteCount = count,
        ),
    )

    private suspend fun load(source: PagingSource<Int, *>): List<String> {
        val page = source.load(PagingSource.LoadParams.Refresh(null, 50, false)) as PagingSource.LoadResult.Page
        return page.data.map {
            when (it) {
                is MovieEntity -> it.name
                is SeriesEntity -> it.name
                else -> error("unexpected $it")
            }
        }
    }

    @Test
    fun moviesWithTooFewVotesOrOnlyAProviderRatingComeAfterTheQualifyingOnes() = runBlocking {
        db.movieDao().insertAll(
            listOf(
                movie("imdbEnough", 80, "IMDB", action),
                movie("imdbFew", 100, "IMDB", action),
                movie("tmdbEnough", 90, "TMDB", drama, tmdbId = 1),
                movie("tmdbFew", 100, "TMDB", drama, tmdbId = 2),
                movie("providerOnly", 100, "PROVIDER", drama),
            ),
        )
        db.metadataDao().upsertExternalIds(
            listOf(
                MediaExternalIdEntity(source, "MOVIE", "imdbEnough", null, 1, 1),
                MediaExternalIdEntity(source, "MOVIE", "imdbFew", null, 2, 1),
            ),
        )
        db.metadataDao().insertImdbRatingBatch(
            listOf(
                ImdbRatingStagingEntity(1, 80, MIN_IMDB_VOTES_FOR_RANKING.toLong()),
                ImdbRatingStagingEntity(2, 100, MIN_IMDB_VOTES_FOR_RANKING - 1L),
            ),
        )
        db.metadataDao().activateStagingRatings()
        votes("movie", 1, MIN_TMDB_VOTES_FOR_RANKING)
        votes("movie", 2, MIN_TMDB_VOTES_FOR_RANKING - 1)

        val dao = db.movieDao()
        assertEquals(
            listOf("tmdbEnough", "imdbEnough", "imdbFew", "providerOnly", "tmdbFew"),
            load(dao.rankedPaging(listOf(source))),
        )
        assertEquals(listOf("imdbEnough", "imdbFew"), load(dao.rankedPagingInCategory(action)))
        assertEquals(listOf("tmdbEnough", "providerOnly", "tmdbFew"), load(dao.rankedPagingInCategory(drama)))
    }

    @Test
    fun seriesWithTooFewVotesOrOnlyAProviderRatingComeAfterTheQualifyingOnes() = runBlocking {
        db.seriesDao().insertSeriesNormalized(
            listOf(
                series("tmdbEnough", 90, "TMDB", action, tmdbId = 1),
                series("tmdbFew", 100, "TMDB", action, tmdbId = 2),
                series("providerOnly", 100, "PROVIDER", drama),
            ),
        )
        votes("tv", 1, MIN_TMDB_VOTES_FOR_RANKING)
        votes("tv", 2, MIN_TMDB_VOTES_FOR_RANKING - 1)

        val dao = db.seriesDao()
        assertEquals(listOf("tmdbEnough", "providerOnly", "tmdbFew"), load(dao.rankedPaging(listOf(source))))
        assertEquals(listOf("tmdbEnough", "tmdbFew"), load(dao.rankedPagingInCategory(action)))
        assertEquals(listOf("providerOnly"), load(dao.rankedPagingInCategory(drama)))
    }

    @Test
    fun equalRatingsKeepAStableOrder() = runBlocking {
        db.movieDao().insertAll(
            listOf(movie("b", 80, "TMDB", action, tmdbId = 1), movie("a", 80, "TMDB", action, tmdbId = 2)),
        )
        votes("movie", 1, MIN_TMDB_VOTES_FOR_RANKING)
        votes("movie", 2, MIN_TMDB_VOTES_FOR_RANKING)
        assertEquals(listOf("a", "b"), load(db.movieDao().rankedPaging(listOf(source))))
    }

    @Test
    fun searchNarrowsTheRankedList() = runBlocking {
        db.movieDao().insertAll(
            listOf(movie("Alpha", 90, "TMDB", action, tmdbId = 1), movie("Beta", 80, "TMDB", action, tmdbId = 2)),
        )
        votes("movie", 1, MIN_TMDB_VOTES_FOR_RANKING)
        votes("movie", 2, MIN_TMDB_VOTES_FOR_RANKING)
        assertEquals(listOf("Beta"), load(db.movieDao().rankedPaging(listOf(source), "beta")))
    }

    @Test
    fun providerOnlyRatingsAtTenNeverTopTheListButStayListed() = runBlocking {
        db.movieDao().insertAll(
            listOf(
                movie("League of Gods", 100, "PROVIDER", action),
                movie("Unrated", 0, "NONE", action),
                movie("Dune", 84, "TMDB", action, tmdbId = 1),
            ),
        )
        votes("movie", 1, MIN_TMDB_VOTES_FOR_RANKING)
        assertEquals(listOf("Dune", "League of Gods", "Unrated"), load(db.movieDao().rankedPaging(listOf(source))))
    }

    @Test
    fun aMinimumRatingKeepsTheSameOrderAndTheFloor() = runBlocking {
        db.movieDao().insertAll(
            listOf(
                movie("Snitch", 100, "TMDB", action, tmdbId = 2),
                movie("Good", 75, "TMDB", action, tmdbId = 1),
                movie("Weak", 50, "TMDB", action, tmdbId = 3),
            ),
        )
        votes("movie", 1, MIN_TMDB_VOTES_FOR_RANKING)
        votes("movie", 2, 1)
        votes("movie", 3, MIN_TMDB_VOTES_FOR_RANKING)
        assertEquals(listOf("Good", "Snitch"), load(db.movieDao().rankedPaging(listOf(source), minimumX10 = 70)))
    }
}
