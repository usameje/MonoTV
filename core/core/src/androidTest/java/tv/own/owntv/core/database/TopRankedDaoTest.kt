package tv.own.owntv.core.database

import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.database.entity.ImdbRatingStagingEntity
import tv.own.owntv.core.database.entity.MediaExternalIdEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.metadata.MIN_IMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.model.SourceType

/** The vote thresholds of "Top rated", against the real SQL. */
@RunWith(AndroidJUnit4::class)
class TopRankedDaoTest {

    private lateinit var db: OwnTVDatabase
    private var source = 0L

    @Before
    fun setUp() = runBlocking {
        db = ownTVTestDatabase()
        source = db.sourceDao().insert(SourceEntity(name = "Test", type = SourceType.M3U, url = "http://test"))
    }

    @After
    fun tearDown() = db.close()

    private fun movie(name: String, ratingX10: Int, ratingSource: String, tmdbId: Int? = null) = MovieEntity(
        sourceId = source, name = name, streamUrl = "http://test/$name", remoteId = name,
        effectiveRatingX10 = ratingX10, ratingSource = ratingSource, providerTmdbId = tmdbId,
    )

    private suspend fun imdb(streamId: String, imdbId: Long) = db.metadataDao().upsertExternalIds(
        listOf(MediaExternalIdEntity(source, "MOVIE", streamId, null, imdbId, 1)),
    )

    private suspend fun tmdbVotes(tmdbId: Int, votes: Int?) = db.metadataDao().upsertCache(
        MetadataCacheEntity(
            key = "movie:$tmdbId", tmdbId = tmdbId, imdbId = null, type = "movie", title = "t", year = null,
            overview = null, posterPath = null, backdropPath = null, rating = 10.0, genresJson = null,
            castJson = null, trailerKey = null, logoPath = null, updatedAt = 1, voteCount = votes,
        ),
    )

    @Test
    fun onlyTitlesWithEnoughVotesAreRanked() = runBlocking {
        db.movieDao().insertAll(
            listOf(
                movie("imdbEnough", 80, "IMDB"),
                movie("imdbFew", 99, "IMDB"),
                movie("tmdbEnough", 90, "TMDB", tmdbId = 1),
                movie("tmdbFew", 100, "TMDB", tmdbId = 2),
                movie("tmdbUnknown", 100, "TMDB", tmdbId = 3),
                movie("providerOnly", 100, "PROVIDER"),
            ),
        )
        imdb("imdbEnough", 1)
        imdb("imdbFew", 2)
        db.metadataDao().insertImdbRatingBatch(
            listOf(
                ImdbRatingStagingEntity(1, 80, MIN_IMDB_VOTES_FOR_RANKING.toLong()),
                ImdbRatingStagingEntity(2, 99, MIN_IMDB_VOTES_FOR_RANKING - 1L),
            ),
        )
        db.metadataDao().activateStagingRatings()
        tmdbVotes(1, MIN_TMDB_VOTES_FOR_RANKING)
        tmdbVotes(2, MIN_TMDB_VOTES_FOR_RANKING - 1)
        tmdbVotes(3, null)

        val ranked = db.effectiveRatingDao().topRankedMovies(listOf(source), limit = 20)

        assertEquals(listOf("tmdbEnough", "imdbEnough"), ranked.map { it.name })
    }

    @Test
    fun seriesQueryRunsOnAnEmptyCatalogue() = runBlocking {
        assertEquals(0, db.effectiveRatingDao().topRankedSeries(listOf(source), limit = 20).size)
    }
}
