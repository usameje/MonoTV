package tv.own.owntv.features.details

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.withContext
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeSourceIds
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.SimilarCandidate
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.rankSimilarCandidates
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits

private const val CATEGORY_CANDIDATE_LIMIT = 80
private const val SOURCE_CANDIDATE_LIMIT = 80
private const val DEFAULT_SIMILAR_LIMIT = 16
private const val EMPTY_CONTEXT = ""
private const val KIDS_MATCH_SUFFIX = ":kids"

data class SimilarMovieItem(
    val movie: MovieEntity,
    val displayTitle: String,
    val posterUrl: String?,
    val year: String?,
    val rating: Double?,
    val ratingSource: RatingSource,
)

private data class SimilarMovieSnapshot(
    val candidates: List<MovieEntity>,
    val customizations: SectionCustomizations,
    val cacheById: Map<Long, MetadataCacheEntity>,
    val tmdbWins: Boolean,
    val rankedIds: List<Long>,
)

/**
 * Resolves local "More like this" recommendations from the active profile's library without
 * network requests or database schema changes.
 */
class SimilarMoviesReader(
    private val movieDao: MovieDao,
    private val categoryDao: CategoryDao,
    private val metadataDao: MetadataDao,
    private val metadata: MetadataRepository,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
) {
    suspend fun load(
        movie: MovieEntity,
        targetGenres: List<String>,
        limit: Int = DEFAULT_SIMILAR_LIMIT,
    ): List<SimilarMovieItem> = observe(movie, targetGenres, limit).first()

    fun observe(
        movie: MovieEntity,
        targetGenres: List<String>,
        limit: Int = DEFAULT_SIMILAR_LIMIT,
    ): Flow<List<SimilarMovieItem>> = flow {
        val snapshot = withContext(Dispatchers.IO) {
            val pid = settings.activeProfileIdNow().takeIf { it >= 0L } ?: return@withContext null
            val isKids = profileDao.getById(pid)?.isKids == true
            val cust = customize.observeVisible(pid, MediaType.MOVIE).first()
            val sourceIds = activeSourceIds(settings, sourceDao, pid, MediaType.MOVIE).ifEmpty { listOf(movie.sourceId) }
            val hiddenCatIds = computeHiddenCategoryIds(sourceIds, cust, isKids)
            val candidates = collectCandidates(movie, pid, sourceIds).filterNot { isHiddenMovie(it, cust, hiddenCatIds) }
            if (candidates.isEmpty()) return@withContext null
            val cfg = settings.metadataConfig()
            val cache = if (cfg.enabled) readCachedMetadata(candidates, !isKids, cfg.resolvedLanguage) else emptyMap()
            SimilarMovieSnapshot(candidates, cust, cache, cfg.mode.tmdbWins, rankIds(movie, targetGenres, candidates, cache, limit))
        } ?: run {
            emit(emptyList())
            return@flow
        }
        observeLocalImdbRatings(snapshot.candidates).collect { ratings ->
            val byId = snapshot.candidates.associateBy { it.id }
            emit(snapshot.rankedIds.mapNotNull { id ->
                val candidate = byId[id] ?: return@mapNotNull null
                toSimilarItem(candidate, snapshot.customizations, snapshot.cacheById[id], snapshot.tmdbWins, ratings[id])
            })
        }
    }

    private fun observeLocalImdbRatings(candidates: List<MovieEntity>): Flow<Map<Long, Double>> {
        val grouped = candidates.groupBy { it.sourceId }.map { (sourceId, items) ->
            val streamToId = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it)) to it.id
            }
            val aliases = items.associate {
                MetadataRepository.movieLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it))
            }
            streamToId to metadata.localImdbRatingsFlow(sourceId, MediaType.MOVIE.name, streamToId.keys.toList(), aliases)
        }
        return combine(grouped.map { it.second }) { resultBatches ->
            buildMap {
                resultBatches.forEachIndexed { index, ratings ->
                    grouped[index].first.forEach { (streamId, movieId) -> ratings[streamId]?.let { put(movieId, it) } }
                }
            }
        }
    }

    private suspend fun computeHiddenCategoryIds(
        sourceIds: List<Long>,
        cust: SectionCustomizations,
        isKids: Boolean,
    ): Set<Long> {
        if ((cust.hiddenCategories.isEmpty() && !isKids) || sourceIds.isEmpty()) return emptySet()
        return AdultCategoryClassifier.hiddenCategoryIds(
            categoryDao.observe(sourceIds, MediaType.MOVIE).first(),
            cust.hiddenCategories,
            isKids,
        )
    }

    private suspend fun collectCandidates(
        movie: MovieEntity,
        profileId: Long,
        sourceIds: List<Long>,
    ): List<MovieEntity> {
        val categoryMovies = movie.categoryId?.let { catId ->
            movieDao.snapshotByCategoryManual(catId, profileId, EMPTY_CONTEXT, false, CATEGORY_CANDIDATE_LIMIT)
        }.orEmpty()
        val sourceMovies = sourceIds.take(3).flatMap { srcId ->
            movieDao.recentBySource(srcId, SOURCE_CANDIDATE_LIMIT)
        }
        return (categoryMovies + sourceMovies).distinctBy { it.id }
    }

    private fun isHiddenMovie(
        movie: MovieEntity,
        cust: SectionCustomizations,
        hiddenCatIds: Set<Long>,
    ): Boolean = CustomizeKeys.movie(movie) in cust.hiddenItems ||
        (movie.categoryId != null && (movie.categoryId in cust.sealedCategoryIds || movie.categoryId in hiddenCatIds))

    private suspend fun readCachedMetadata(
        movies: List<MovieEntity>,
        allowsAdult: Boolean,
        lang: String,
    ): Map<Long, MetadataCacheEntity> {
        val matchKeyToIds = movies.groupBy(
            keySelector = { m ->
                val base = MetadataRepository.movieLocalKey(m)
                if (allowsAdult) base else "$base$KIDS_MATCH_SUFFIX"
            },
            valueTransform = { it.id },
        )
        val cacheKeyToIds = metadataDao.getMatches(matchKeyToIds.keys.toList())
            .mapNotNull { match ->
                match.tmdbId?.let { tmdbId ->
                    match.localKey to MetadataRepository.cacheKey(tmdbId, lang)
                }
            }
            .groupBy({ it.second }, { it.first })
            .mapValues { (_, localKeys) -> localKeys.flatMap { matchKeyToIds[it].orEmpty() } }
        if (cacheKeyToIds.isEmpty()) return emptyMap()
        return metadataDao.getCaches(cacheKeyToIds.keys.toList())
            .flatMap { row -> cacheKeyToIds[row.key].orEmpty().map { id -> id to row } }
            .toMap()
    }

    private fun rankIds(
        target: MovieEntity,
        targetGenres: List<String>,
        candidates: List<MovieEntity>,
        cacheByMovieId: Map<Long, MetadataCacheEntity>,
        limit: Int,
    ): List<Long> {
        val mapped = candidates.map { cand ->
            val genres = parseJsonStringList(cacheByMovieId[cand.id]?.genresJson).toSet()
            SimilarCandidate(
                id = cand.id,
                categoryId = cand.categoryId,
                signature = cand.titleSignature,
                genres = genres,
                qualityRank = cand.qualityRank,
                addedAt = cand.addedAt ?: 0L,
            )
        }
        return rankSimilarCandidates(
            targetId = target.id,
            targetCategoryId = target.categoryId,
            targetSignature = target.titleSignature,
            targetGenres = targetGenres.toSet(),
            candidates = mapped,
            limit = limit,
        )
    }

    private fun toSimilarItem(
        movie: MovieEntity,
        cust: SectionCustomizations,
        cache: MetadataCacheEntity?,
        tmdbWins: Boolean,
        localImdbRating: Double?,
    ): SimilarMovieItem {
        val customName = cust.displayName(movie)
        val cleaned = TitleNormalizer.cleanTitle(movie.canonicalTitle, customName)
        val title = resolveDetailsTitle(cache?.title, cleaned, customName, tmdbWins)
        val tmdbPoster = MetadataImages.poster(cache?.posterPath)
        val provPoster = movie.posterUrl?.takeIf { it.isNotBlank() }
        val poster = if (tmdbWins) tmdbPoster ?: provPoster else provPoster ?: tmdbPoster
        val year = (if (tmdbWins) cache?.year else null)
            ?: effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
            ?: cache?.year
        val tmdbRating = cache?.rating?.takeIf { it > 0.0 }
        val provRating = movie.rating?.takeIf { it > 0.0 }
        val imdbRating = localImdbRating?.takeIf { it > 0.0 && it.isFinite() }
        val (rating, source) = when {
            imdbRating != null -> imdbRating to RatingSource.IMDB
            tmdbWins && tmdbRating != null -> tmdbRating to RatingSource.TMDB
            !tmdbWins && provRating != null -> provRating to RatingSource.PROVIDER
            provRating != null -> provRating to RatingSource.PROVIDER
            tmdbRating != null -> tmdbRating to RatingSource.TMDB
            else -> null to RatingSource.PROVIDER
        }
        return SimilarMovieItem(
            movie = movie.copy(name = customName),
            displayTitle = title,
            posterUrl = poster,
            year = year?.toString()?.westernDigits(),
            rating = rating,
            ratingSource = source,
        )
    }
}
