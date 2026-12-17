package tv.own.owntv.core.home

import android.util.Log
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeSourceIds
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.util.Perf

/**
 * Independent readers for the "For you" Home's New rows (New movies, New series, New Arabic).
 * Each row is a separate suspend read over the latest [NEW_CANDIDATES_PER_SOURCE] entries per active
 * source via the `addedAt` index, applying the same hidden-item, hidden-category and kids-profile
 * rules as [HomeFeedReader].
 */
class NewReleasesReader(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val customize: CustomizationStore,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
) {
    suspend fun loadNewMovies(
        profileId: Long,
        currentYear: Int = currentCalendarYear(),
    ): List<MovieEntity> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val movieIds = activeSourceIds(settings, sourceDao, profileId, MediaType.MOVIE)
        if (movieIds.isEmpty()) return@withContext emptyList()
        val allIds = sourceDao.sourceIdsForProfile(profileId)
        val hidden = readHomeHiddenState(customize, categoryDao, profileDao, profileId, allIds)
        val candidates = movieIds.flatMap { movieDao.recentBySource(it, NEW_CANDIDATES_PER_SOURCE) }
            .filterNot { hidden.hides(it) }
        val result = selectNewMovies(candidates, currentYear)
            .map { it.copy(name = hidden.movie.displayName(it)) }
        logTiming("new-movies", startMs, candidates.size, result.size)
        result
    }

    suspend fun loadNewSeries(
        profileId: Long,
        currentYear: Int = currentCalendarYear(),
    ): List<SeriesEntity> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        val seriesIds = activeSourceIds(settings, sourceDao, profileId, MediaType.SERIES)
        if (seriesIds.isEmpty()) return@withContext emptyList()
        val allIds = sourceDao.sourceIdsForProfile(profileId)
        val hidden = readHomeHiddenState(customize, categoryDao, profileDao, profileId, allIds)
        val candidates = seriesIds.flatMap { seriesDao.recentBySource(it, NEW_CANDIDATES_PER_SOURCE) }
            .filterNot { hidden.hides(it) }
        val result = selectNewSeries(candidates, currentYear)
            .map { it.copy(name = hidden.series.displayName(it)) }
        logTiming("new-series", startMs, candidates.size, result.size)
        result
    }

    suspend fun loadNewArabic(
        profileId: Long,
        currentYear: Int = currentCalendarYear(),
    ): List<NewArabicItem> = withContext(Dispatchers.IO) {
        val startMs = System.currentTimeMillis()
        coroutineScope {
            val movieIdsAsync = async { activeSourceIds(settings, sourceDao, profileId, MediaType.MOVIE) }
            val seriesIdsAsync = async { activeSourceIds(settings, sourceDao, profileId, MediaType.SERIES) }
            val allIdsAsync = async { sourceDao.sourceIdsForProfile(profileId) }
            val movieIds = movieIdsAsync.await()
            val seriesIds = seriesIdsAsync.await()
            if (movieIds.isEmpty() && seriesIds.isEmpty()) return@coroutineScope emptyList()
            val hidden = readHomeHiddenState(customize, categoryDao, profileDao, profileId, allIdsAsync.await())
            val moviesAsync = async {
                movieIds.flatMap { movieDao.recentBySource(it, NEW_CANDIDATES_PER_SOURCE) }
                    .filterNot { hidden.hides(it) }
            }
            val seriesAsync = async {
                seriesIds.flatMap { seriesDao.recentBySource(it, NEW_CANDIDATES_PER_SOURCE) }
                    .filterNot { hidden.hides(it) }
            }
            val movies = moviesAsync.await()
            val series = seriesAsync.await()
            val result = selectNewArabic(movies, series, currentYear).map { item ->
                when (item) {
                    is NewArabicItem.Movie -> item.copy(movie = item.movie.copy(name = hidden.movie.displayName(item.movie)))
                    is NewArabicItem.Series -> item.copy(series = item.series.copy(name = hidden.series.displayName(item.series)))
                }
            }
            logTiming("new-arabic", startMs, movies.size + series.size, result.size)
            result
        }
    }

    private fun logTiming(tag: String, startMs: Long, scanned: Int, selected: Int) {
        val elapsed = System.currentTimeMillis() - startMs
        Log.d(TAG, "$tag elapsed=${elapsed}ms scanned=$scanned selected=$selected")
        Perf.stamp("home-$tag")
    }

    companion object {
        private const val TAG = "NewReleasesReader"
        fun currentCalendarYear(): Int = Calendar.getInstance().get(Calendar.YEAR)
    }
}
