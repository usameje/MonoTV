package tv.own.owntv.core.home

import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.json.JSONArray
import tv.own.owntv.core.content.AdultCategoryClassifier
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.customize.SectionCustomizations
import tv.own.owntv.core.database.dao.CategoryDao
import tv.own.owntv.core.database.dao.MetadataDao
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.SourceDao
import tv.own.owntv.core.database.dao.TrendingDao
import tv.own.owntv.core.database.entity.CategoryEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.database.entity.TrendingItemEntity
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.repository.activeSourceIds
import tv.own.owntv.core.settings.SettingsRepository

/** A safe trending title shown on the "Who is watching?" start screen before any profile is chosen. */
@Immutable
data class GateTitle(
    val sourceId: Long,
    val itemId: Long,
    val mediaType: MediaType,
    val title: String,
    val genres: List<String>,
    val ageTier: Int,
    val backdropPath: String,
    val logoPath: String?,
)

/** The local film or show a profile may open from a [GateTitle]. */
@Immutable
sealed interface GateOpenTarget {
    data class Movie(val movie: MovieEntity) : GateOpenTarget
    data class Series(val series: SeriesEntity) : GateOpenTarget
}

/**
 * Local-only reader for the "Who is watching?" start screen.
 *
 * Reads only stored trending items, catalog rows and cached metadata (never network, writes,
 * history, favourites or progress). Every rule errs on the side of hiding because the start screen
 * is visible to everyone in the room before any profile or PIN is entered.
 */
class GateTitlesReader(
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val categoryDao: CategoryDao,
    private val customize: CustomizationStore,
    private val sourceDao: SourceDao,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val trendingDao: TrendingDao,
    private val metadataDao: MetadataDao,
) {
    suspend fun load(ageTier: (String?) -> Int?): List<GateTitle> = withContext(Dispatchers.IO) {
        val metadataConfig = settings.metadataConfig()
        if (!metadataConfig.enabled) return@withContext emptyList()
        val profiles = profileDao.getAllOnce()
        if (profiles.isEmpty()) return@withContext emptyList()

        val activeMovieSources = linkedSetOf<Long>()
        val activeSeriesSources = linkedSetOf<Long>()
        val movieCustomizations = ArrayList<SectionCustomizations>(profiles.size)
        val seriesCustomizations = ArrayList<SectionCustomizations>(profiles.size)
        for (profile in profiles) {
            activeMovieSources += activeSourceIds(settings, sourceDao, profile.id, MediaType.MOVIE)
            activeSeriesSources += activeSourceIds(settings, sourceDao, profile.id, MediaType.SERIES)
            // Read stored customizations directly so session-unlocked categories stay excluded.
            movieCustomizations += customize.observe(profile.id, MediaType.MOVIE).first()
            seriesCustomizations += customize.observe(profile.id, MediaType.SERIES).first()
        }
        val allSourceIds = (activeMovieSources + activeSeriesSources).toList()
        if (allSourceIds.isEmpty()) return@withContext emptyList()

        val snapshots = trendingDao.getItemsForSources(allSourceIds)
        if (snapshots.isEmpty()) return@withContext emptyList()

        val input = readGateInput(
            metadataLanguage = metadataConfig.resolvedLanguage,
            preferredLanguage = preferredTrendingLanguage(metadataConfig.resolvedLanguage),
            hasKidsProfile = profiles.any { it.isKids },
            sourceOrder = allSourceIds,
            snapshots = snapshots,
            activeMovieSources = activeMovieSources,
            activeSeriesSources = activeSeriesSources,
            movieCustomizations = movieCustomizations,
            seriesCustomizations = seriesCustomizations,
        )
        selectGateTitles(input, ageTier)
    }

    suspend fun opensFor(profileId: Long, title: GateTitle): GateOpenTarget? = withContext(Dispatchers.IO) {
        if (title.mediaType != MediaType.MOVIE && title.mediaType != MediaType.SERIES) return@withContext null
        val profile = profileDao.getById(profileId) ?: return@withContext null
        val activeSources = activeSourceIds(settings, sourceDao, profileId, title.mediaType).toSet()
        if (title.sourceId !in activeSources) return@withContext null
        // Stored customizations: a locked category never opens directly from the start screen.
        val customizations = customize.observe(profileId, title.mediaType).first()
        val movie = if (title.mediaType == MediaType.MOVIE) movieDao.getById(title.itemId) else null
        val series = if (title.mediaType == MediaType.SERIES) seriesDao.getSeriesById(title.itemId) else null
        val categoryId = movie?.categoryId ?: series?.categoryId
        val category = categoryId?.let { categoryDao.getById(it) }
        resolveGateOpenTarget(
            title = title,
            movie = movie,
            series = series,
            category = category,
            isKidsProfile = profile.isKids,
            activeSourceIds = activeSources,
            customizations = customizations,
        )
    }

    private suspend fun readGateInput(
        metadataLanguage: String,
        preferredLanguage: String,
        hasKidsProfile: Boolean,
        sourceOrder: List<Long>,
        snapshots: List<TrendingItemEntity>,
        activeMovieSources: Set<Long>,
        activeSeriesSources: Set<Long>,
        movieCustomizations: List<SectionCustomizations>,
        seriesCustomizations: List<SectionCustomizations>,
    ): GateTitlesInput = coroutineScope {
        val movieIds = snapshots.asSequence()
            .filter { it.mediaType == MediaType.MOVIE && it.sourceId in activeMovieSources }
            .map { it.providerItemId }.distinct().toList()
        val seriesIds = snapshots.asSequence()
            .filter { it.mediaType == MediaType.SERIES && it.sourceId in activeSeriesSources }
            .map { it.providerItemId }.distinct().toList()
        val cacheKeys = snapshots.mapNotNull { snapshot ->
            val active = when (snapshot.mediaType) {
                MediaType.MOVIE -> snapshot.sourceId in activeMovieSources
                MediaType.SERIES -> snapshot.sourceId in activeSeriesSources
                else -> false
            }
            if (active) gateMetadataCacheKey(snapshot.mediaType, snapshot.tmdbId, metadataLanguage) else null
        }.distinct()

        val moviesAsync = async {
            if (movieIds.isEmpty()) emptyMap() else movieDao.getByIds(movieIds).associateBy { it.id }
        }
        val seriesAsync = async {
            if (seriesIds.isEmpty()) emptyMap() else seriesDao.getSeriesByIds(seriesIds).associateBy { it.id }
        }
        val movieCatsAsync = async {
            if (activeMovieSources.isEmpty()) emptyMap()
            else categoryDao.observe(activeMovieSources.toList(), MediaType.MOVIE).first().associateBy { it.id }
        }
        val seriesCatsAsync = async {
            if (activeSeriesSources.isEmpty()) emptyMap()
            else categoryDao.observe(activeSeriesSources.toList(), MediaType.SERIES).first().associateBy { it.id }
        }
        val metadataAsync = async {
            if (cacheKeys.isEmpty()) emptyMap()
            else metadataDao.getCaches(cacheKeys).associateBy { it.key }
        }

        GateTitlesInput(
            metadataEnabled = true,
            metadataLanguage = metadataLanguage,
            preferredLanguage = preferredLanguage,
            hasKidsProfile = hasKidsProfile,
            sourceOrder = sourceOrder,
            snapshots = snapshots,
            moviesById = moviesAsync.await(),
            seriesById = seriesAsync.await(),
            movieRules = GateSectionRules(activeMovieSources, movieCatsAsync.await(), movieCustomizations),
            seriesRules = GateSectionRules(activeSeriesSources, seriesCatsAsync.await(), seriesCustomizations),
            metadataByKey = metadataAsync.await(),
        )
    }
}

internal const val MAX_GATE_TITLES = 8
private const val EXCLUDED_ADULT_AGE_TIER = 18
private const val MAX_KIDS_AGE_TIER = 12

internal data class GateSectionRules(
    val activeSourceIds: Set<Long>,
    val categoriesById: Map<Long, CategoryEntity>,
    val profileCustomizations: List<SectionCustomizations>,
) {
    val hiddenItemKeys: Set<String> = profileCustomizations.flatMapTo(HashSet()) { it.hiddenItems.keys }
    val blockedCategoryKeys: Set<String> = buildSet {
        profileCustomizations.forEach {
            addAll(it.hiddenCategories)
            addAll(it.lockedCategories)
        }
    }
}

internal data class GateTitlesInput(
    val metadataEnabled: Boolean,
    val metadataLanguage: String,
    val preferredLanguage: String,
    val hasKidsProfile: Boolean,
    val sourceOrder: List<Long>,
    val snapshots: List<TrendingItemEntity>,
    val moviesById: Map<Long, MovieEntity>,
    val seriesById: Map<Long, SeriesEntity>,
    val movieRules: GateSectionRules,
    val seriesRules: GateSectionRules,
    val metadataByKey: Map<String, MetadataCacheEntity>,
)

private data class GateCandidate(
    val snapshot: TrendingItemEntity,
    val title: GateTitle,
)

private data class ResolvedGateItem(
    val sourceId: Long,
    val itemId: Long,
)

internal fun selectGateTitles(
    input: GateTitlesInput,
    ageTier: (String?) -> Int?,
): List<GateTitle> {
    if (!input.metadataEnabled || input.snapshots.isEmpty()) return emptyList()
    val candidates = input.snapshots.mapNotNull { snapshot ->
        buildGateCandidate(snapshot, input, ageTier)
    }
    if (candidates.isEmpty()) return emptyList()
    val sourceRanks = input.sourceOrder.withIndex().associate { it.value to it.index }
    val variantOrder = compareBy<GateCandidate> { it.snapshot.trendingRank }
        .thenBy { homeLanguageRank(it.snapshot.providerLanguage, input.preferredLanguage) }
        .thenByDescending { homeQualityRank(it.snapshot.advertisedQuality) }
        .thenBy { sourceRanks[it.snapshot.sourceId] ?: Int.MAX_VALUE }
        .thenBy { it.snapshot.position }
    val deduplicated = candidates
        .groupBy { it.snapshot.mediaType to it.snapshot.tmdbId }
        .values
        .map { variants -> variants.minWith(variantOrder) }
        .sortedWith(variantOrder)
    val movies = deduplicated.filter { it.title.mediaType == MediaType.MOVIE }.map { it.title }
    val series = deduplicated.filter { it.title.mediaType == MediaType.SERIES }.map { it.title }
    return interleaveTrending(movies, series, MAX_GATE_TITLES)
}

private fun buildGateCandidate(
    snapshot: TrendingItemEntity,
    input: GateTitlesInput,
    ageTier: (String?) -> Int?,
): GateCandidate? {
    val item = resolveAllowedGateItem(snapshot, input) ?: return null
    val cacheKey = gateMetadataCacheKey(snapshot.mediaType, snapshot.tmdbId, input.metadataLanguage) ?: return null
    val details = input.metadataByKey[cacheKey] ?: return null
    val tier = ageTier(details.certification) ?: return null
    if (!isGateAgeAllowed(tier, input.hasKidsProfile)) return null
    val backdrop = details.backdropPath?.takeIf { it.isNotBlank() }
        ?: snapshot.backdropPath?.takeIf { it.isNotBlank() }
        ?: return null
    val title = details.title.takeIf { it.isNotBlank() } ?: snapshot.localizedTitle
    return GateCandidate(
        snapshot = snapshot,
        title = GateTitle(
            sourceId = item.sourceId,
            itemId = item.itemId,
            mediaType = snapshot.mediaType,
            title = title,
            genres = parseGateGenres(details.genresJson),
            ageTier = tier,
            backdropPath = backdrop,
            logoPath = details.logoPath?.takeIf { it.isNotBlank() },
        ),
    )
}

private fun resolveAllowedGateItem(
    snapshot: TrendingItemEntity,
    input: GateTitlesInput,
): ResolvedGateItem? = when (snapshot.mediaType) {
    MediaType.MOVIE -> input.moviesById[snapshot.providerItemId]?.let { movie ->
        val allowed = isGateItemAllowed(
            sourceId = movie.sourceId,
            expectedSourceId = snapshot.sourceId,
            itemKey = CustomizeKeys.movie(movie),
            categoryId = movie.categoryId,
            rules = input.movieRules,
        )
        if (allowed) ResolvedGateItem(movie.sourceId, movie.id) else null
    }
    MediaType.SERIES -> input.seriesById[snapshot.providerItemId]?.let { series ->
        val allowed = isGateItemAllowed(
            sourceId = series.sourceId,
            expectedSourceId = snapshot.sourceId,
            itemKey = CustomizeKeys.series(series),
            categoryId = series.categoryId,
            rules = input.seriesRules,
        )
        if (allowed) ResolvedGateItem(series.sourceId, series.id) else null
    }
    else -> null
}

internal fun isGateItemAllowed(
    sourceId: Long,
    expectedSourceId: Long,
    itemKey: String,
    categoryId: Long?,
    rules: GateSectionRules,
): Boolean {
    if (sourceId != expectedSourceId || sourceId !in rules.activeSourceIds) return false
    if (itemKey in rules.hiddenItemKeys) return false
    if (categoryId != null) {
        val category = rules.categoriesById[categoryId] ?: return false
        if (AdultCategoryClassifier.isAdult(category.name)) return false
        if (CustomizeKeys.category(category) in rules.blockedCategoryKeys) return false
    }
    return true
}

internal fun isGateAgeAllowed(tier: Int?, hasKidsProfile: Boolean): Boolean {
    if (tier == null || tier >= EXCLUDED_ADULT_AGE_TIER) return false
    return !hasKidsProfile || tier <= MAX_KIDS_AGE_TIER
}

internal fun gateMetadataCacheKey(mediaType: MediaType, tmdbId: Int, lang: String): String? = when (mediaType) {
    MediaType.MOVIE -> MetadataRepository.cacheKey(tmdbId, lang)
    MediaType.SERIES -> MetadataRepository.tvCacheKey(tmdbId, lang)
    else -> null
}

internal fun parseGateGenres(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = JSONArray(json)
        buildList(array.length()) {
            for (index in 0 until array.length()) {
                if (array.isNull(index)) continue
                val name = array.optString(index).trim()
                if (name.isNotEmpty()) add(name)
            }
        }
    }.getOrDefault(emptyList())
}

internal fun resolveGateOpenTarget(
    title: GateTitle,
    movie: MovieEntity?,
    series: SeriesEntity?,
    category: CategoryEntity?,
    isKidsProfile: Boolean,
    activeSourceIds: Set<Long>,
    customizations: SectionCustomizations,
): GateOpenTarget? = when (title.mediaType) {
    MediaType.MOVIE -> movie?.takeIf {
        canProfileOpenGateTitle(
            sourceId = it.sourceId,
            expectedSourceId = title.sourceId,
            itemKey = CustomizeKeys.movie(it),
            categoryId = it.categoryId,
            category = category,
            isKidsProfile = isKidsProfile,
            activeSourceIds = activeSourceIds,
            customizations = customizations,
        )
    }?.let(GateOpenTarget::Movie)
    MediaType.SERIES -> series?.takeIf {
        canProfileOpenGateTitle(
            sourceId = it.sourceId,
            expectedSourceId = title.sourceId,
            itemKey = CustomizeKeys.series(it),
            categoryId = it.categoryId,
            category = category,
            isKidsProfile = isKidsProfile,
            activeSourceIds = activeSourceIds,
            customizations = customizations,
        )
    }?.let(GateOpenTarget::Series)
    else -> null
}

internal fun canProfileOpenGateTitle(
    sourceId: Long,
    expectedSourceId: Long,
    itemKey: String,
    categoryId: Long?,
    category: CategoryEntity?,
    isKidsProfile: Boolean,
    activeSourceIds: Set<Long>,
    customizations: SectionCustomizations,
): Boolean {
    if (sourceId != expectedSourceId || sourceId !in activeSourceIds) return false
    if (itemKey in customizations.hiddenItems) return false
    if (categoryId != null) {
        if (category == null) return false
        val catKey = CustomizeKeys.category(category)
        if (catKey in customizations.hiddenCategories) return false
        if (catKey in customizations.lockedCategories) return false
        if (isKidsProfile && AdultCategoryClassifier.isAdult(category.name)) return false
    }
    return true
}
