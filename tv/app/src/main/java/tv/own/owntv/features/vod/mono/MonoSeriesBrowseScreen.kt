package tv.own.owntv.features.vod.mono

import tv.own.owntv.ui.shared.details.pickOverview
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import org.koin.androidx.compose.koinViewModel
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.details.displayRating
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.details.series.SeriesDownloadQuestion
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.details.resolveDetailsTitle

/** The Series tab of `MonoShell`: [MonoBrowseScreen] over [SeriesViewModel]. */
@Composable
internal fun MonoSeriesBrowseScreen(
    monoBrowse: MonoBrowseHost,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val vm: SeriesViewModel = koinViewModel()
    val hubVm: MonoVodHubViewModel = koinViewModel()
    ContinueFeedFromHome(hubVm, monoBrowse.activeProfileId, monoBrowse.activePlaylistId)
    val model = remember(vm, hubVm) { SeriesBrowseModel(vm, hubVm) }
    MonoBrowseScreen(model, monoBrowse, restoreFocus, onRestored, onEntryHook, modifier)
}

internal class SeriesBrowseModel(
    private val vm: SeriesViewModel,
    private val hub: MonoVodHubViewModel,
) : MonoVodModel<SeriesEntity> {
    override val series = true
    override val mediaType = MediaType.SERIES
    override val allLabelRes = R.string.content_category_all_series
    override val moveTitleRes = R.string.content_reorder_series
    override val nav = hub.series

    override val pager = vm.series
    override val railItems = vm.railItems
    override val selectedKey = vm.selectedKey
    override val count = vm.count
    override val searchQuery = vm.searchQuery
    override val sortMode = vm.sortMode
    override val ratingFilter = vm.ratingFilter
    override val metadataMode = vm.metadataMode
    override val cachedPosters = vm.cachedPosters
    override val selected = vm.selectedSeries

    override val slides = hub.seriesSlides
    override val topRated = hub.seriesTopRated
    override val recent = hub.seriesRecent
    override val tmdbRows = hub.seriesTmdbRows
    override val continueItems = hub.seriesContinue
    override val favorites = hub.seriesFavorites
    override val continueCards = hub.seriesContinueCards
    override val allCount = hub.seriesAllCount
    override val categoryCounts = hub.seriesCategoryCounts
    override val artwork = hub.seriesArtwork
    override val readyScope = hub.seriesReadyScope
    override val gateMemory = hub.gateMemory
    override val trailerKeys = hub.seriesTrailerKeys
    override val marks = hub.seriesMarks

    override val moveState = vm.moveState.map { state -> state?.let { s -> MonoItemMove(s.items.map { it.name }, s.activeIndex) } }
    override val categoryMoveState = vm.categoryMoveState
    override val moveTargets = vm.moveTargets

    override fun id(item: SeriesEntity) = item.id
    override fun name(item: SeriesEntity) = item.name
    override fun title(item: SeriesEntity) = item.cardTitle()
    override fun providerPoster(item: SeriesEntity) = item.posterUrl
    override fun year(item: SeriesEntity) = item.year
    override fun rating(item: SeriesEntity) = monoCardRating(item.effectiveRatingX10, item.ratingSource, item.rating)

    override fun select(key: LiveKey) = vm.select(key)
    override fun focused(item: SeriesEntity) = vm.onSeriesFocused(item)
    override fun open(item: SeriesEntity) { vm.openSeries(item) }
    override fun setSort(mode: SortMode) = vm.setSort(mode)
    override fun showSort(temporary: SortMode?) = vm.showSort(temporary)
    override fun setSessionRatingFilter(option: RatingFilterOption?) = vm.setSessionRatingFilter(option)
    override fun refreshFavorites() = hub.refreshFavorites()
    override fun setSearchQuery(query: String) = vm.setSearchQuery(query)
    override fun postersWanted(items: List<SeriesEntity>) = vm.onPostersWanted(items)
    override val facts = hub.seriesFacts.facts
    override val factsSettled = hub.seriesFacts.settled
    override val imdbRatings = hub.seriesImdbRatings
    override fun requestFacts(item: SeriesEntity) = hub.seriesFacts.request(item)
    override val seasonCounts = hub.seasonCounts.counts
    override fun requestSeasonCounts(ids: List<Long>) = hub.seasonCounts.request(ids)
    override fun focusFacts(item: SeriesEntity) = hub.seriesFacts.requestFocused(item)
    override fun providerBackdrop(item: SeriesEntity) = item.backdropUrl
    override suspend fun noteTrailer(item: SeriesEntity) =
        hub.noteSeriesTrailer(item.id, hub.seriesDetailCache(item)?.trailerKey ?: hub.seriesFacts.facts.value[item.id]?.trailerKey)

    override fun createCustomCategory(name: String) = vm.createCustomCategory(name)
    override fun moveToCategory(item: SeriesEntity, originKey: String, targetId: String, keepInOrigin: Boolean) =
        vm.moveToCategory(CustomizeKeys.series(item), item.id, originKey, targetId, keepInOrigin)
    override suspend fun tmdbName(item: SeriesEntity) =
        vm.seriesTmdbNamePrefill(item).let { TmdbName(it.title, it.year, it.hasOverride) }
    override fun setTmdbName(item: SeriesEntity, title: String, year: Int?) = vm.setSeriesTmdbName(item, title, year)
    override fun clearTmdbName(item: SeriesEntity) = vm.clearSeriesTmdbName(item)
    override fun moveItem(from: Int, to: Int) = vm.move(from, to)
    override fun commitMove() = vm.commitMove()
    override fun cancelMove() = vm.cancelMove()

    override suspend fun categoryRestorePlan(key: LiveKey) = vm.categoryRestorePlan(key)
    override fun hideCategory(key: LiveKey) = vm.hideCategory(key)
    override fun setCategoryFavourite(key: LiveKey, favourite: Boolean) = vm.setCategoryFavourite(key, favourite)
    override fun enterCategoryMoveMode(key: LiveKey) = vm.enterCategoryMoveMode(key)
    override fun restoreCategory(key: LiveKey) = vm.restoreCategory(key)
    override fun moveCategory(from: Int, to: Int) = vm.moveCategory(from, to)
    override fun commitCategoryMove() = vm.commitCategoryMove()
    override fun cancelCategoryMove() = vm.cancelCategoryMove()

    @Composable
    override fun heroInfo(item: SeriesEntity, posterUrl: String?, texts: MonoHeaderTexts): MonoVodHeroInfo {
        val meta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
        val facts by hub.seriesFacts.facts.collectAsStateWithLifecycle()
        return buildSeriesHeroInfo(item, meta?.takeIf { it.seriesId == item.id }, facts[item.id], posterUrl, texts.mode, texts.localImdbRating, texts.language, texts.storedSeasons)
    }

    @Composable
    override fun hubContent(item: SeriesEntity, art: CachedArtwork?, facts: MetadataCacheEntity?, texts: MonoHeaderTexts) =
        seriesHubHeroContent(
            item, art, facts, texts.mode, texts.localImdbRating, texts.language, seasonCountLabel(texts.storedSeasons),
            stringResource(R.string.details_list_separator),
        )

    @Composable
    override fun OptionsMenu(item: SeriesEntity, callbacks: MonoMenuCallbacks) =
        MonoSeriesOptionsHost(vm, item, callbacks)

    @Composable
    override fun Extras() = SeriesDownloadQuestion(vm)
}

@Composable
internal fun buildSeriesHeroInfo(
    series: SeriesEntity,
    meta: SeriesViewModel.SeriesMeta?,
    facts: MetadataCacheEntity?,
    posterUrl: String?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    localImdbRating: Double?,
    language: String,
    storedSeasons: Int?,
): MonoVodHeroInfo {
    val cache = facts ?: meta?.cache
    val tmdbWins = metadataMode == tv.own.owntv.core.metadata.MetadataMode.TMDB_ONLY
    val title = series.ownName ?: tv.own.owntv.ui.shared.details.resolveDetailsTitle(
        tmdbTitle = cache?.title,
        cleanedProviderTitle = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name),
        rawName = series.name,
        tmdbWins = tmdbWins,
    )
    val (rating, ratingSource) = series.displayRating(meta?.localImdbRating ?: localImdbRating, cache?.rating, metadataMode)
    val year = (if (tmdbWins) cache?.year ?: series.year else series.year ?: cache?.year)?.toString()
    val genres = remember(cache?.genresJson) { parseJsonArray(cache?.genresJson) }
    val providerPlot = series.plot?.takeIf { it.isNotBlank() }
    return MonoVodHeroInfo(
        id = series.id,
        title = title,
        backdropUrl = MetadataImages.backdrop(cache?.backdropPath, size = "w1280")
            ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        posterFallbackUrl = monoCardImages(posterUrl, MetadataImages.poster(cache?.posterPath)).first,
        // The logo is the title drawn: not over a name the user gave.
        logoUrl = if (series.ownName == null) MetadataImages.logo(cache?.logoPath) else null,
        year = null,
        rating = rating?.takeIf { it > 0.0 && it <= 10.0 },
        ratingSource = ratingSource,
        details = monoHeroFacts(genres, seasonCountLabel(storedSeasons), year, stringResource(R.string.details_list_separator)),
        ageRating = cache?.certification,
        overview = pickOverview(providerPlot, cache?.overview?.takeIf { metadataMode.enrich }, language, tmdbWins),
        badges = monoHeroBadges(series.name, cache?.certification, series.qualityRank, series.advertisedCapabilities, series.subtitleLang),
        genresIndex = monoHeroGenresIndex(genres),
    )
}

/** Level 1 `HeroContent` for a series: TMDB artwork and facts over the provider's own data. */
internal fun seriesHubHeroContent(
    series: SeriesEntity,
    art: CachedArtwork?,
    facts: MetadataCacheEntity?,
    mode: MetadataMode,
    localImdbRating: Double?,
    language: String,
    seasonsLabel: String?,
    listSeparator: String,
): HeroContent {
    val (rating, ratingSource) = series.displayRating(localImdbRating, facts?.rating, mode)
    val tmdbWins = mode == MetadataMode.TMDB_ONLY
    val plot = series.plot?.takeIf { it.isNotBlank() }
    val year = if (tmdbWins) facts?.year ?: series.year else series.year ?: facts?.year
    return HeroContent(
        title = series.cardTitle(),
        backdrop = art?.heroBackdropUrl ?: art?.backdropUrl ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        description = pickOverview(plot, facts?.overview?.takeIf { mode.enrich }, language, tmdbWins),
        rating = rating,
        ratingSource = ratingSource,
        details = monoHeroFacts(parseJsonArray(facts?.genresJson), seasonsLabel, year?.toString(), listSeparator),
        ageRating = facts?.certification,
        logo = art?.logoUrl.takeIf { series.ownName == null },
        posterFallback = monoCardImages(series.posterUrl, art?.posterUrl).first,
        badges = monoHeroBadges(series.name, facts?.certification, series.qualityRank, series.advertisedCapabilities, series.subtitleLang),
        genresIndex = monoHeroGenresIndex(parseJsonArray(facts?.genresJson)),
        id = MetadataRepository.seriesLocalKey(series),
        holdRoom = true,
    )
}
