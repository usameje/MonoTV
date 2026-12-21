package tv.own.owntv.core.database

import androidx.paging.PagingSource
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import tv.own.owntv.core.database.dao.pagingAtOrAbove
import tv.own.owntv.core.database.dao.pagingCustomAtOrAbove
import tv.own.owntv.core.database.dao.pagingInCategoryAtOrAbove
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.CustomCategoryMemberEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.metadata.MIN_TMDB_VOTES_FOR_RANKING
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.SourceType
import tv.own.owntv.core.settings.SettingsRepository.SortMode

/**
 * A minimum IMDb rating only filters: with one set, every sort keeps the order it has without one
 * (Date added, A–Z, Provider order, Highest rated with its vote floor), minus the titles below it.
 *
 * Five titles whose rating, date added, provider order and name each give a different order; `Echo`
 * is below the 7.0 minimum, and `Bravo` is the only one with enough votes to rank.
 */
@RunWith(AndroidJUnit4::class)
class AtOrAbovePagingDaoTest {

    private lateinit var db: OwnTVDatabase
    private var source = 0L
    private var category = 0L
    private var profile = 0L

    private data class Row(val name: String, val ratingX10: Int, val addedAt: Long?, val sortOrder: Int, val tmdbId: Int? = null)

    private val rows = listOf(
        Row("Delta", 90, 100, 3),
        Row("alpha", 80, 300, 2),
        Row("Charlie", 72, 200, 1),
        Row("Bravo", 75, null, 4, tmdbId = 1),
        Row("Echo", 60, 400, 0),
    )

    @Before
    fun setUp() = runBlocking {
        db = ownTVTestDatabase()
        source = db.sourceDao().insert(SourceEntity(name = "Test", type = SourceType.M3U, url = "http://test"))
        category = db.categoryDao().insertAll(
            listOf(CategoryEntity(sourceId = source, mediaType = MediaType.MOVIE, name = "Action")),
        )[0]
        profile = db.profileDao().insert(ProfileEntity(name = "Primary", avatarColor = 1))
    }

    @After
    fun tearDown() = db.close()

    private fun ratingSource(row: Row) = if (row.tmdbId != null) "TMDB" else "PROVIDER"

    private suspend fun insertMovies() {
        db.movieDao().insertAll(
            rows.map {
                MovieEntity(
                    sourceId = source, categoryId = category, name = it.name, streamUrl = "http://test/${it.name}",
                    remoteId = it.name, effectiveRatingX10 = it.ratingX10, ratingSource = ratingSource(it),
                    providerTmdbId = it.tmdbId, addedAt = it.addedAt, sortOrder = it.sortOrder,
                )
            },
        )
        votes("movie")
    }

    private suspend fun insertSeries() {
        db.seriesDao().insertSeriesNormalized(
            rows.map {
                SeriesEntity(
                    sourceId = source, categoryId = category, name = it.name, remoteId = it.name,
                    effectiveRatingX10 = it.ratingX10, ratingSource = ratingSource(it),
                    providerTmdbId = it.tmdbId, addedAt = it.addedAt, sortOrder = it.sortOrder,
                )
            },
        )
        votes("tv")
    }

    /** `Bravo` (TMDB id 1) has exactly the vote floor, so it ranks; the rest are provider-only. */
    private suspend fun votes(type: String) = db.metadataDao().upsertCache(
        MetadataCacheEntity(
            key = "$type:1", tmdbId = 1, imdbId = null, type = type, title = "t", year = null,
            overview = null, posterPath = null, backdropPath = null, rating = 7.5, genresJson = null,
            castJson = null, trailerKey = null, logoPath = null, updatedAt = 1, voteCount = MIN_TMDB_VOTES_FOR_RANKING,
        ),
    )

    private suspend fun movieIds(): Map<String, Long> =
        rows.associate { it.name to db.movieDao().findByName(source, it.name)!!.id }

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

    private val ids get() = listOf(source)

    @Test
    fun moviesInEveryScopeKeepTheChosenSort() = runBlocking {
        insertMovies()
        val dao = db.movieDao()
        for (inScope in listOf<suspend (SortMode) -> List<String>>(
            { load(dao.pagingAtOrAbove(ids, it, "", MINIMUM)) },
            { load(dao.pagingInCategoryAtOrAbove(category, it, "", MINIMUM)) },
        )) {
            assertEquals(listOf("alpha", "Charlie", "Delta", "Bravo"), inScope(SortMode.DATE_ADDED))
            assertEquals(listOf("alpha", "Bravo", "Charlie", "Delta"), inScope(SortMode.ALPHA))
            assertEquals(listOf("Charlie", "alpha", "Delta", "Bravo"), inScope(SortMode.PLAYLIST))
            // Bravo has the votes to rank, so it leads although Delta and alpha are rated higher.
            assertEquals(listOf("Bravo", "Delta", "alpha", "Charlie"), inScope(SortMode.RATING))
        }
    }

    @Test
    fun moviesMatchTheListWithoutAMinimumMinusTheTitlesBelowIt() = runBlocking {
        insertMovies()
        val dao = db.movieDao()
        val below = setOf("Echo")
        assertEquals(load(dao.pagingAllDateAdded(ids)) - below, load(dao.pagingAtOrAbove(ids, SortMode.DATE_ADDED, "", MINIMUM)))
        assertEquals(load(dao.pagingAll(ids)) - below, load(dao.pagingAtOrAbove(ids, SortMode.ALPHA, "", MINIMUM)))
        assertEquals(load(dao.pagingAllOriginal(ids)) - below, load(dao.pagingAtOrAbove(ids, SortMode.PLAYLIST, "", MINIMUM)))
        assertEquals(
            load(dao.pagingByCategoryDateAdded(category)) - below,
            load(dao.pagingInCategoryAtOrAbove(category, SortMode.DATE_ADDED, "", MINIMUM)),
        )
        assertEquals(load(dao.pagingByCategoryAlpha(category)) - below, load(dao.pagingInCategoryAtOrAbove(category, SortMode.ALPHA, "", MINIMUM)))
        assertEquals(load(dao.pagingByCategory(category)) - below, load(dao.pagingInCategoryAtOrAbove(category, SortMode.PLAYLIST, "", MINIMUM)))
        // Search keeps the order of the plain search too.
        assertEquals(load(dao.searchAll("a", ids)) - below, load(dao.pagingAtOrAbove(ids, SortMode.ALPHA, "a", MINIMUM)))
        assertEquals(load(dao.searchInCategory("a", category)) - below, load(dao.pagingInCategoryAtOrAbove(category, SortMode.ALPHA, "a", MINIMUM)))
    }

    @Test
    fun aManualOrderInAFolderKeepsItsPinsWithAMinimum() = runBlocking {
        insertMovies()
        val id = movieIds()
        db.contentOrderDao().insertAll(listOf(ContentOrderEntity(profileId = profile, mediaType = MediaType.MOVIE, contextKey = CTX, itemId = id.getValue("Bravo"), position = 0)))
        val dao = db.movieDao()
        for (alpha in listOf(false, true)) {
            val plain = load(dao.pagingByCategoryManual(category, profile, CTX, alpha))
            assertEquals("Bravo", plain.first())
            assertEquals(plain - "Echo", load(dao.pagingByCategoryManual(category, profile, CTX, alpha, MINIMUM)))
        }
    }

    @Test
    fun aCustomCategoryKeepsItsMemberOrderWithAMinimum() = runBlocking {
        insertMovies()
        val id = movieIds()
        val members = listOf("Delta", "Charlie", "alpha", "Bravo", "Echo")
        db.customCategoryDao().insertAll(
            members.mapIndexed { position, name ->
                CustomCategoryMemberEntity(profileId = profile, mediaType = MediaType.MOVIE, contextKey = CUSTOM, itemId = id.getValue(name), position = position)
            },
        )
        val custom = db.customCategoryDao()
        assertEquals(listOf("Delta", "Charlie", "alpha", "Bravo"), load(custom.pagingMovies(profile, CUSTOM, ids, alpha = false, minimumX10 = MINIMUM)))
        assertEquals(listOf("alpha", "Bravo", "Charlie", "Delta"), load(custom.pagingMovies(profile, CUSTOM, ids, alpha = true, minimumX10 = MINIMUM)))
        val dao = db.movieDao()
        assertEquals(listOf("Bravo", "Delta", "alpha", "Charlie"), load(dao.pagingCustomAtOrAbove(profile, CUSTOM, ids, SortMode.RATING, "", MINIMUM)))
        // A search in a custom category keeps the member order, as without a minimum.
        assertEquals(
            load(custom.searchMovies("a", profile, CUSTOM, ids)) - "Echo",
            load(dao.pagingCustomAtOrAbove(profile, CUSTOM, ids, SortMode.ALPHA, "a", MINIMUM)),
        )
    }

    @Test
    fun seriesKeepTheChosenSort() = runBlocking {
        insertSeries()
        val dao = db.seriesDao()
        assertEquals(listOf("alpha", "Charlie", "Delta", "Bravo"), load(dao.pagingAtOrAbove(ids, SortMode.DATE_ADDED, "", MINIMUM)))
        assertEquals(listOf("alpha", "Bravo", "Charlie", "Delta"), load(dao.pagingAtOrAbove(ids, SortMode.ALPHA, "", MINIMUM)))
        assertEquals(listOf("Charlie", "alpha", "Delta", "Bravo"), load(dao.pagingAtOrAbove(ids, SortMode.PLAYLIST, "", MINIMUM)))
        assertEquals(listOf("Bravo", "Delta", "alpha", "Charlie"), load(dao.pagingAtOrAbove(ids, SortMode.RATING, "", MINIMUM)))
        assertEquals(listOf("Charlie", "alpha", "Delta", "Bravo"), load(dao.pagingInCategoryAtOrAbove(category, SortMode.PLAYLIST, "", MINIMUM)))
        assertEquals(load(dao.pagingAllDateAdded(ids)) - "Echo", load(dao.pagingAtOrAbove(ids, SortMode.DATE_ADDED, "", MINIMUM)))
    }

    private companion object {
        const val MINIMUM = 70
        const val CTX = "cat:test"
        const val CUSTOM = "custom:test"
    }
}
