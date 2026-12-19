package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.hasFixedOrder
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.details.SeriesDetailsScreen
import tv.own.owntv.features.details.resolveRatingForDisplay
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.SeriesBulkDownloadConfirmHost
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.features.shell.components.vodCount
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.resolveDetailsTitle

/**
 * Series tab of `MonoShell`: the approved 2-Level Prime Video Browse, the Series twin of
 * [MonoMoviesBrowseScreen]. Level 1 hub (hero + 2:3 rows) over a full-width Level 2 category grid;
 * details always open detached through `ShellDetailsHost`.
 */
@Composable
internal fun MonoSeriesBrowseScreen(
    monoBrowse: MonoBrowseHost,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    openedSeries: SeriesEntity? = null,
    modifier: Modifier = Modifier,
) {
    val vm: SeriesViewModel = koinViewModel()
    val hubVm: MonoVodHubViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()
    val level by hubVm.seriesLevel.collectAsStateWithLifecycle()
    val currentLevel = level

    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val sortMode by vm.sortMode.collectAsStateWithLifecycle()
    val ratingFilter by vm.ratingFilter.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val moveState by vm.moveState.collectAsStateWithLifecycle()
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberSeries by settingsVm.rememberLastSeries.collectAsStateWithLifecycle()

    val slides by hubVm.seriesSlides.collectAsStateWithLifecycle()
    val topRated by hubVm.seriesTopRated.collectAsStateWithLifecycle()
    val recent by hubVm.seriesRecent.collectAsStateWithLifecycle()
    val continueItems by hubVm.seriesContinue.collectAsStateWithLifecycle()
    val continueProgress by hubVm.seriesContinueProgress.collectAsStateWithLifecycle()
    val allCount by hubVm.seriesAllCount.collectAsStateWithLifecycle()
    val categoryCounts by hubVm.seriesCategoryCounts.collectAsStateWithLifecycle()
    val categoryPreviews by hubVm.seriesCatPreviews.collectAsStateWithLifecycle()
    val artwork by hubVm.seriesArtwork.collectAsStateWithLifecycle()
    val trailerKeys by hubVm.seriesTrailerKeys.collectAsStateWithLifecycle()

    val gridState = rememberLazyGridState()
    val perCategoryGrid = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val effectiveGridState = if (rememberSeries) perCategoryGrid.getOrPut(selectedKey) { LazyGridState() } else gridState
    val railListState = rememberLazyListState()

    var sortOpen by remember { mutableStateOf(false) }
    var searchDialogOpen by remember { mutableStateOf(false) }
    var contextSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    var contextSeriesIndex by remember { mutableIntStateOf(-1) }
    var contextCategory by remember { mutableStateOf<LiveRailItem?>(null) }
    var moveItem by remember { mutableStateOf<SeriesEntity?>(null) }
    var moveOriginKey by remember { mutableStateOf<String?>(null) }
    var moveOriginName by remember { mutableStateOf<String?>(null) }
    var creatingCategory by remember { mutableStateOf(false) }
    var setTmdbNameSeries by remember { mutableStateOf<SeriesEntity?>(null) }
    var trailerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var pickerOpen by remember { mutableStateOf(false) }
    val toast = rememberInAppToast()

    // Coming back from Details or the player the screen recomposes with the target still set:
    // the hub's and grid's own effects re-focus the exact row/card. Hero restores land on Play.
    val restore by hubVm.seriesRestore.collectAsStateWithLifecycle()
    LaunchedEffect(restoreFocus) {
        if (!restoreFocus) return@LaunchedEffect
        if (restore is MonoVodRestore.Hero) {
            repeat(4) {
                withFrameNanos { }
                if (runCatching { monoBrowse.heroState.play.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
            }
        }
        onRestored()
    }

    val selectedItem = railItems.firstOrNull { it.key == selectedKey }
    val sealed = selectedItem?.sealed == true
    val categoryLabel = selectedItem?.let { monoVodCategoryLabel(it, R.string.content_category_all_series) }
        ?: stringResource(R.string.content_category_all_series)
    val countText = if (sealed) "" else vodCount(true, count)
    val posterOf: (SeriesEntity) -> String? = { it.posterUrl?.takeIf { u -> u.isNotBlank() } ?: cachedPosters[it.id] }

    val hasAnyModal = sortOpen || searchDialogOpen || contextSeries != null || contextCategory != null ||
        moveItem != null || creatingCategory || setTmdbNameSeries != null || trailerTarget != null ||
        pickerOpen

    val selectedSeries by vm.selectedSeries.collectAsStateWithLifecycle()
    val selectedSeriesMeta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val showsPager = vm.series.collectAsLazyPagingItems()
    val activeHeroSeries = selectedSeries ?: showsPager.itemSnapshotList.items.firstOrNull()
    val heroInfo = activeHeroSeries?.let { show ->
        buildSeriesHeroInfo(
            series = show,
            meta = selectedSeriesMeta?.takeIf { it.seriesId == show.id },
            posterUrl = posterOf(show),
            metadataMode = metadataMode,
        )
    }

    LaunchedEffect(effectiveGridState, showsPager) {
        snapshotFlow {
            effectiveGridState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> showsPager.peek(info.index) }
                .filter { it.posterUrl.isNullOrBlank() }
        }.distinctUntilChanged().collect { vm.onPosterlessVisible(it) }
    }

    LaunchedEffect(currentLevel) {
        (currentLevel as? MonoBrowseLevel.Grid)?.let { grid -> vm.select(grid.key) }
    }

    val openGrid: (LiveKey, SettingsRepository.SortMode?, String, Any) -> Unit = { key, sort, rowKey, cardKey ->
        sort?.let(vm::setSort)
        hubVm.setSeriesRestore(MonoVodRestore.Hub(rowKey, cardKey))
        hubVm.openSeriesGrid(key, rowKey, cardKey)
    }
    val openPicker: (String, Any) -> Unit = { rowKey, cardKey ->
        hubVm.setSeriesRestore(MonoVodRestore.Hub(rowKey, cardKey))
        pickerOpen = true
    }
    val openDetails: (SeriesEntity, String, Any) -> Unit = { show, rowKey, cardKey ->
        hubVm.setSeriesRestore(
            when {
                rowKey == "hero" -> MonoVodRestore.Hero
                currentLevel is MonoBrowseLevel.Grid -> MonoVodRestore.Grid(show.id)
                else -> MonoVodRestore.Hub(rowKey, cardKey)
            },
        )
        vm.openSeries(show)
    }
    val playHero: (SeriesEntity) -> Unit = { show ->
        hubVm.setSeriesRestore(if (currentLevel is MonoBrowseLevel.Grid) MonoVodRestore.Grid(show.id) else MonoVodRestore.Hero)
        vm.openSeries(show)
    }

    val seriesItemRating: (SeriesEntity) -> Pair<Double?, RatingSource> = { s ->
        val r = monoValidRating(s.effectiveRatingX10, s.rating)
        r to if (ratingFilter != RatingFilterOption.ALL) RatingSource.IMDB else RatingSource.PROVIDER
    }
    val heroMap = seriesHubHeroMap(slides + continueItems + topRated + recent + categoryPreviews.values.flatten(), artwork)
    val heroSlides = remember(slides, heroMap) {
        slides.map { sh -> sh to (heroMap[sh.id] ?: seriesHubHeroContent(sh, artwork[sh.id])) }
    }
    val heroTrailerKeys = remember(slides, trailerKeys) {
        slides.map { trailerKeys[it.id] }
    }
    LaunchedEffect(currentLevel, selectedSeries) {
        val s = selectedSeries ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        if (selectedSeries?.id != s.id) return@LaunchedEffect
        if (currentLevel is MonoBrowseLevel.Grid) hubVm.noteSeriesTrailer(s.id, hubVm.seriesDetailCache(s)?.trailerKey)
    }
    LaunchedEffect(heroSlides.size) {
        val first = heroSlides.firstOrNull()?.first ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        if (heroSlides.firstOrNull()?.first?.id == first.id) {
            hubVm.noteSeriesTrailer(first.id, hubVm.seriesDetailCache(first)?.trailerKey)
        }
    }

    when (currentLevel) {
        is MonoBrowseLevel.Grid -> {
            val grid = currentLevel
            MonoVodCategoryGridScreen(
                monoBrowse = monoBrowse,
                series = true,
                allLabelRes = R.string.content_category_all_series,
                categoryLabel = categoryLabel,
                countText = countText,
                sealed = sealed,
                searchQuery = searchQuery,
                ratingFilter = ratingFilter,
                sortMode = sortMode,
                fixedOrder = grid.key.hasFixedOrder,
                hero = heroInfo,
                gridState = effectiveGridState,
                restoreCardId = (restore as? MonoVodRestore.Grid)?.cardId,
                hasAnyModal = hasAnyModal,
                chNavEnabled = chNavEnabled,
                chNavUpSkip = chNavUpSkip,
                chNavDownSkip = chNavDownSkip,
                onEntryHook = onEntryHook,
                items = showsPager,
                itemId = { it.id },
                itemTitle = { TitleNormalizer.cleanTitle(it.canonicalTitle, it.name).ifBlank { it.name } },
                itemPoster = posterOf,
                itemYear = { it.year?.toString() },
                itemRating = seriesItemRating,
                onFocused = { show, _ -> vm.onSeriesFocused(show) },
                onClick = { show, _ -> openDetails(show, "__grid__", show.id) },
                onLongClick = { show, index -> contextSeries = show; contextSeriesIndex = index },
                onConsumedRestore = { hubVm.clearSeriesRestore() },
                onOpenCategoryPicker = { pickerOpen = true },
                onLongPressCategory = { contextCategory = selectedItem },
                onOpenSearch = { searchDialogOpen = true },
                onSelectRating = vm::setRatingFilter,
                onOpenSortMenu = { sortOpen = true },
                onUnlockSealed = { lockVm.open(MediaType.SERIES, grid.key) },
                onResetRatingFilter = { vm.setRatingFilter(RatingFilterOption.ALL) },
                onClearSearch = { vm.setSearchQuery("") },
                onBackToHub = {
                    val g = level as MonoBrowseLevel.Grid
                    hubVm.setSeriesRestore(
                        MonoVodRestore.Hub(g.returnRowKey ?: HUB_ROW_CATEGORIES, g.returnCardKey),
                    )
                    hubVm.closeSeriesGrid()
                },
                modifier = modifier,
            )
        }
        MonoBrowseLevel.Hub -> {
            val hub = restore as? MonoVodRestore.Hub
            MonoVodHubScreen(
                monoBrowse = monoBrowse,
                allLabelRes = R.string.content_category_all_series,
                allCount = allCount,
                heroSlides = heroSlides,
                heroTrailerKeys = heroTrailerKeys,
                trailerAllowed = monoBrowse.trailerAllowed && !hasAnyModal,
                continueItems = continueItems,
                topRatedItems = topRated,
                recentItems = recent,
                railItems = railItems,
                categoryCounts = categoryCounts,
                categoryPreviews = categoryPreviews,
                continueProgress = continueProgress,
                restoreRowKey = hub?.rowKey,
                restoreCardKey = hub?.cardKey,
                onConsumedReturnTarget = { _, _ -> hubVm.clearSeriesRestore() },
                onEntryHook = onEntryHook,
                itemId = { it.id },
                itemTitle = { TitleNormalizer.cleanTitle(it.canonicalTitle, it.name).ifBlank { it.name } },
                itemPoster = posterOf,
                itemYear = { it.year?.toString() },
                itemRating = seriesItemRating,
                toHeroContent = { sh -> heroMap[sh.id] ?: HeroContent(title = sh.name, backdrop = null) },
                onItemFocused = vm::onSeriesFocused,
                onPlayHero = playHero,
                onOpenDetails = openDetails,
                onLongPressItem = { show -> contextSeries = show; contextSeriesIndex = -1 },
                onRequestCategoryPreview = hubVm::requestSeriesCategoryPreview,
                onOpenCategoryPicker = openPicker,
                onOpenGrid = openGrid,
                modifier = modifier,
            )
        }
    }

    if (pickerOpen) {
        val targetKey = (currentLevel as? MonoBrowseLevel.Grid)?.key ?: selectedKey
        MonoVodCategoryPicker(
            railItems = railItems,
            selectedKey = targetKey,
            allLabelRes = R.string.content_category_all_series,
            categoryCounts = categoryCounts,
            onSelect = { item ->
                pickerOpen = false
                if (item.sealed) lockVm.open(MediaType.SERIES, item.key)
                if (currentLevel is MonoBrowseLevel.Grid) {
                    vm.select(item.key)
                    hubVm.clearSeriesRestore()
                } else {
                    openGrid(item.key, null, HUB_ROW_CATEGORIES, item.key.toString())
                }
            },
            onLongPress = { item -> if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) contextCategory = item },
            onDismiss = { pickerOpen = false },
        )
    }

    if (sortOpen) {
        MonoVodSortMenu(
            series = true,
            current = sortMode,
            onPick = vm::setSort,
            onDismiss = { sortOpen = false },
        )
    }

    if (searchDialogOpen) {
        TextInputDialog(
            title = stringResource(R.string.content_search_in, categoryLabel),
            initial = searchQuery,
            confirmLabel = stringResource(R.string.common_search),
            allowBlank = true,
            onConfirm = { vm.setSearchQuery(it); searchDialogOpen = false },
            onDismiss = { searchDialogOpen = false },
        )
    }

    contextSeries?.let { show ->
        MonoSeriesOptionsHost(
            vm = vm,
            series = show,
            index = contextSeriesIndex,
            selectedKey = selectedKey,
            railItems = railItems,
            favoriteIds = favoriteIds,
            selectedSeriesMeta = selectedSeriesMeta,
            metadataMode = metadataMode,
            posterUrl = posterOf(show),
            toast = toast,
            onOpenDetails = { _ -> openDetails(show, "__menu__", show.id) },
            onPlayTrailer = { title, key -> trailerTarget = title to key },
            onMoveToCategory = { originKey, originName ->
                moveOriginKey = originKey; moveOriginName = originName; moveItem = show
            },
            onSetTmdbName = { setTmdbNameSeries = show },
            onDismiss = { contextSeries = null },
        )
    }

    MonoSeriesAuxiliaryOverlays(
        vm = vm,
        lockVm = lockVm,
        toast = toast,
        moveItem = moveItem,
        moveOriginKey = moveOriginKey,
        moveOriginName = moveOriginName,
        creatingCategory = creatingCategory,
        setTmdbNameSeries = setTmdbNameSeries,
        trailerTarget = trailerTarget,
        moveState = moveState,
        categoryMoveState = categoryMoveState,
        contextCategory = contextCategory,
        onCreatingCategory = { creatingCategory = it },
        onClearMoveItem = { moveItem = null },
        onClearTmdbName = { setTmdbNameSeries = null },
        onClearTrailer = { trailerTarget = null },
        onCloseContextCategory = { contextCategory = null },
    )
    SeriesBulkDownloadConfirmHost(vm)
    InAppToast(toast)
}

@Composable
internal fun buildSeriesHeroInfo(
    series: SeriesEntity,
    meta: SeriesViewModel.SeriesMeta?,
    posterUrl: String?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
): MonoVodHeroInfo {
    val cache = meta?.cache
    val tmdbWins = metadataMode == tv.own.owntv.core.metadata.MetadataMode.TMDB_ONLY
    val title = tv.own.owntv.ui.shared.details.resolveDetailsTitle(
        tmdbTitle = cache?.title,
        cleanedProviderTitle = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name),
        rawName = series.name,
        tmdbWins = tmdbWins,
    )
    val (rating, ratingSource) = resolveRatingForDisplay(
        localImdbRating = meta?.localImdbRating,
        providerRating = series.rating,
        tmdbRating = cache?.rating,
        mode = metadataMode,
    )
    val year = (if (tmdbWins) cache?.year ?: series.year else series.year ?: cache?.year)?.toString()
    val genres = remember(cache?.genresJson) { parseJsonArray(cache?.genresJson).take(3).joinToString(" · ") }
    val providerPlot = series.plot?.takeIf { it.isNotBlank() }
    return MonoVodHeroInfo(
        id = series.id,
        title = title,
        backdropUrl = MetadataImages.backdrop(cache?.backdropPath, size = "w1280")
            ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        posterFallbackUrl = posterUrl ?: MetadataImages.poster(cache?.posterPath),
        logoUrl = MetadataImages.logo(cache?.logoPath),
        year = year,
        rating = rating?.takeIf { it > 0.0 && it <= 10.0 },
        ratingSource = ratingSource,
        details = listOfNotNull(genres.takeIf { it.isNotBlank() }),
        overview = if (tmdbWins) cache?.overview ?: providerPlot else providerPlot ?: cache?.overview,
    )
}

/** Level 1 `HeroContent` for a series: cache-only TMDB artwork over the provider's own data. */
internal fun seriesHubHeroContent(
    series: SeriesEntity,
    art: tv.own.owntv.core.metadata.CachedArtwork?,
): HeroContent {
    val rating = monoValidRating(series.effectiveRatingX10, series.rating)
    return HeroContent(
        title = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name).ifBlank { series.name },
        backdrop = art?.heroBackdropUrl ?: art?.backdropUrl ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        description = series.plot?.takeIf { it.isNotBlank() },
        year = series.year?.toString(),
        rating = rating,
        ratingSource = RatingSource.PROVIDER,
        details = emptyList(),
        logo = art?.logoUrl,
        posterFallback = series.posterUrl?.takeIf { it.isNotBlank() },
    )
}

/** `HeroContent` per hub item, keyed by id. */
@Composable
internal fun seriesHubHeroMap(
    items: List<SeriesEntity>,
    artwork: Map<Long, tv.own.owntv.core.metadata.CachedArtwork>,
): Map<Long, HeroContent> {
    val out = HashMap<Long, HeroContent>(items.size)
    for (sh in items) out[sh.id] = seriesHubHeroContent(sh, artwork[sh.id])
    return out
}
