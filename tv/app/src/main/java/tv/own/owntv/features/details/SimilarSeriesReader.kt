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
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.home.mono.newerMetadataRow
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeSourceIds
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.vod.mono.detailsPoster
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.SimilarCandidate
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.details.rankSimilarCandidates
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits

private const val CATEGORY_CANDIDATE_LIMIT = 80
private const val SOURCE_CANDIDATE_LIMIT = 80
private const val DEFAULT_SIMILAR_LIMIT = 16
private const val EMPTY_CONTEXT = ""
private const val KIDS_MATCH_SUFFIX = ":kids"

data class SimilarSeriesItem(
    val series: SeriesEntity,
    val displayTitle: String,
    val posterUrl: String?,
    val year: String?,
    val rating: Double?,
    val ratingSource: RatingSource,
    /** TMDB's cached facts, for the Details header when this card is focused. */
    val meta: MetadataCacheEntity? = null,
    /** The rating from the local IMDb list, kept so the card can be worked out again when [meta] arrives. */
    val localImdbRating: Double? = null,
)

private data class SimilarSeriesSnapshot(
    val candidates: List<SeriesEntity>,
    val customizations: SectionCustomizations,
    val cacheById: Map<Long, MetadataCacheEntity>,
    val mode: MetadataMode,
    val rankedIds: List<Long>,
)

/**
 * Resolves local "More like this" series recommendations from the active profile's library
 * without network requests or database schema changes.
 */
class SimilarSeriesReader(
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val metadataDao: MetadataDao,
    private val metadata: MetadataRepository,
    private val profileDao: ProfileDao,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val customize: CustomizationStore,
) {
    suspend fun load(
        series: SeriesEntity,
        targetGenres: List<String>,
        limit: Int = DEFAULT_SIMILAR_LIMIT,
    ): List<SimilarSeriesItem> = observe(series, targetGenres, limit).first()

    fun observe(
        series: SeriesEntity,
        targetGenres: List<String>,
        limit: Int = DEFAULT_SIMILAR_LIMIT,
    ): Flow<List<SimilarSeriesItem>> = flow {
        val snapshot = withContext(Dispatchers.IO) {
            val pid = settings.activeProfileIdNow().takeIf { it >= 0L } ?: return@withContext null
            val isKids = profileDao.getById(pid)?.isKids == true
            val cust = customize.observeVisible(pid, MediaType.SERIES).first()
            val sourceIds = activeSourceIds(settings, sourceDao, pid, MediaType.SERIES).ifEmpty { listOf(series.sourceId) }
            val hiddenCatIds = computeHiddenCategoryIds(sourceIds, cust, isKids)
            val candidates = collectCandidates(series, pid, sourceIds).filterNot { isHiddenSeries(it, cust, hiddenCatIds) }
            if (candidates.isEmpty()) return@withContext null
            val cfg = settings.metadataConfig()
            val cache = if (cfg.enabled) readCachedSeriesMetadata(metadataDao, candidates, !isKids, cfg.resolvedLanguage) else emptyMap()
            SimilarSeriesSnapshot(candidates, cust, cache, cfg.mode, rankIds(series, targetGenres, candidates, cache, limit))
        } ?: run {
            emit(emptyList())
            return@flow
        }
        observeLocalImdbRatings(snapshot.candidates).collect { ratings ->
            val byId = snapshot.candidates.associateBy { it.id }
            emit(snapshot.rankedIds.mapNotNull { id ->
                val candidate = byId[id] ?: return@mapNotNull null
                toSimilarItem(candidate, snapshot.customizations, snapshot.cacheById[id], snapshot.mode, ratings[id])
            })
        }
    }

    private fun observeLocalImdbRatings(candidates: List<SeriesEntity>): Flow<Map<Long, Double>> {
        val grouped = candidates.groupBy { it.sourceId }.map { (sourceId, items) ->
            val streamToId = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it)) to it.id
            }
            val aliases = items.associate {
                MetadataRepository.seriesLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it))
            }
            streamToId to metadata.localImdbRatingsFlow(sourceId, MediaType.SERIES.name, streamToId.keys.toList(), aliases)
        }
        return combine(grouped.map { it.second }) { resultBatches ->
            buildMap {
                resultBatches.forEachIndexed { index, ratings ->
                    grouped[index].first.forEach { (streamId, seriesId) -> ratings[streamId]?.let { put(seriesId, it) } }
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
            categoryDao.observe(sourceIds, MediaType.SERIES).first(),
            cust.hiddenCategories,
            isKids,
        )
    }

    private suspend fun collectCandidates(
        series: SeriesEntity,
        profileId: Long,
        sourceIds: List<Long>,
    ): List<SeriesEntity> {
        val categorySeries = series.categoryId?.let { catId ->
            seriesDao.snapshotByCategoryManual(catId, profileId, EMPTY_CONTEXT, false, CATEGORY_CANDIDATE_LIMIT)
        }.orEmpty()
        val sourceSeries = sourceIds.take(3).flatMap { srcId ->
            seriesDao.recentBySource(srcId, SOURCE_CANDIDATE_LIMIT)
        }
        return (categorySeries + sourceSeries).distinctBy { it.id }
    }

    private fun isHiddenSeries(
        series: SeriesEntity,
        cust: SectionCustomizations,
        hiddenCatIds: Set<Long>,
    ): Boolean = CustomizeKeys.series(series) in cust.hiddenItems ||
        (series.categoryId != null && (series.categoryId in cust.sealedCategoryIds || series.categoryId in hiddenCatIds))

    private fun rankIds(
        target: SeriesEntity,
        targetGenres: List<String>,
        candidates: List<SeriesEntity>,
        cacheBySeriesId: Map<Long, MetadataCacheEntity>,
        limit: Int,
    ): List<Long> {
        val mapped = candidates.map { cand ->
            val genres = parseJsonStringList(cacheBySeriesId[cand.id]?.genresJson).toSet()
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
        series: SeriesEntity,
        cust: SectionCustomizations,
        cache: MetadataCacheEntity?,
        mode: MetadataMode,
        localImdbRating: Double?,
    ): SimilarSeriesItem {
        return similarSeriesItem(series.copy(name = cust.displayName(series)), cache, mode, localImdbRating)
    }
}

/** This card with TMDB's row as it arrived while the page was open; unchanged when [fresh] adds nothing. */
internal fun SimilarSeriesItem.withFresh(fresh: MetadataCacheEntity?, mode: MetadataMode): SimilarSeriesItem {
    val row = newerMetadataRow(meta, fresh)
    return if (row == meta) this else similarSeriesItem(series, row, mode, localImdbRating)
}

/** One card; [series] already carries the name the user gave it. */
internal fun similarSeriesItem(
    series: SeriesEntity,
    cache: MetadataCacheEntity?,
    mode: MetadataMode,
    localImdbRating: Double?,
): SimilarSeriesItem {
    val tmdbWins = mode.tmdbWins
    val cleaned = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name)
    val year = (if (tmdbWins) cache?.year else null)
        ?: effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear)
        ?: cache?.year
    val (rating, source) = series.displayRating(localImdbRating, cache?.rating, mode)
    return SimilarSeriesItem(
        series = series,
        displayTitle = resolveDetailsTitle(cache?.title, cleaned, series.name, tmdbWins),
        posterUrl = detailsPoster(mode, series.posterUrl, MetadataImages.poster(cache?.posterPath)),
        year = year?.toString()?.westernDigits(),
        rating = rating,
        ratingSource = source,
        meta = cache,
        localImdbRating = localImdbRating,
    )
}

/** TMDB's stored rows of [items], by series id. Films and shows share id numbers, so only the show key will do. */
internal suspend fun readCachedSeriesMetadata(
    metadataDao: MetadataDao,
    items: List<SeriesEntity>,
    allowsAdult: Boolean,
    lang: String,
): Map<Long, MetadataCacheEntity> {
    val matchKeyToIds = items.groupBy(
        keySelector = { s ->
            val base = MetadataRepository.seriesLocalKey(s)
            if (allowsAdult) base else "$base$KIDS_MATCH_SUFFIX"
        },
        valueTransform = { it.id },
    )
    val cacheKeyToIds = metadataDao.getMatches(matchKeyToIds.keys.toList())
        .mapNotNull { match ->
            match.tmdbId?.let { tmdbId ->
                match.localKey to MetadataRepository.tvCacheKey(tmdbId, lang)
            }
        }
        .groupBy({ it.second }, { it.first })
        .mapValues { (_, localKeys) -> localKeys.flatMap { matchKeyToIds[it].orEmpty() } }
    if (cacheKeyToIds.isEmpty()) return emptyMap()
    return metadataDao.getCaches(cacheKeyToIds.keys.toList())
        .flatMap { row -> cacheKeyToIds[row.key].orEmpty().map { id -> id to row } }
        .toMap()
}
