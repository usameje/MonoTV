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
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.model.MediaType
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
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource

/**
 * Redesigned Series Browse screen for `MonoShell`:
 * inspired by `MonoLiveScreen` and `ForYouScreen` with zero OwnTV Stage menus/components.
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
    var returnToShowId by remember { mutableStateOf<Long?>(null) }
    var returnToIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(openedSeries) { openedSeries?.let { returnToShowId = it.id } }

    if (openedSeries != null) {
        SeriesDetailsScreen(
            series = openedSeries,
            vm = vm,
            onFullscreen = onFullscreen,
            onChildFocused = onChildFocused,
            restoreFocus = restoreFocus,
            onRestored = onRestored,
            onClose = { vm.closeSeries() },
            modifier = modifier,
        )
    } else {
        if (restoreFocus) onRestored()
        MonoSeriesBrowseContent(
            vm = vm,
            monoBrowse = monoBrowse,
            restoreShowId = returnToShowId,
            restoreShowIndex = returnToIndex,
            onOpenAt = { returnToIndex = it },
            onRestoredShow = { returnToShowId = null; returnToIndex = -1 },
            onEntryHook = onEntryHook,
            modifier = modifier,
        )
    }
    SeriesBulkDownloadConfirmHost(vm)
}

@Composable
private fun MonoSeriesBrowseContent(
    vm: SeriesViewModel,
    monoBrowse: MonoBrowseHost,
    restoreShowId: Long?,
    restoreShowIndex: Int,
    onOpenAt: (Int) -> Unit,
    onRestoredShow: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val lockVm: CategoryLockViewModel = koinViewModel()
    val settingsVm: SettingsViewModel = koinViewModel()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val sortMode by vm.sortMode.collectAsStateWithLifecycle()
    val ratingFilter by vm.ratingFilter.collectAsStateWithLifecycle()
    val selectedSeries by vm.selectedSeries.collectAsStateWithLifecycle()
    val selectedSeriesMeta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    val moveState by vm.moveState.collectAsStateWithLifecycle()
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberSeries by settingsVm.rememberLastSeries.collectAsStateWithLifecycle()
    val series = vm.series.collectAsLazyPagingItems()

    val gridState = rememberLazyGridState()
    val perCategoryGrid = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val effectiveGridState = if (rememberSeries) perCategoryGrid.getOrPut(selectedKey) { LazyGridState() } else gridState
    val railListState = rememberLazyListState()
    LaunchedEffect(selectedKey, rememberSeries) {
        if (!rememberSeries) runCatching { gridState.scrollToItem(0) }
    }

    LaunchedEffect(effectiveGridState, series) {
        snapshotFlow {
            effectiveGridState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> series.peek(info.index) }
                .filter { it.posterUrl.isNullOrBlank() }
        }.distinctUntilChanged().collect { vm.onPosterlessVisible(it) }
    }

    val railFocus = remember { FocusRequester() }
    val filterBarFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }
    val toast = rememberInAppToast()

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

    val selectedItem = railItems.firstOrNull { it.key == selectedKey }
    val sealed = selectedItem?.sealed == true
    val categoryLabel = selectedItem?.let { monoVodCategoryLabel(it, R.string.content_category_all_series) }
        ?: stringResource(R.string.content_category_all_series)
    val countText = if (sealed) "" else vodCount(true, count)
    val posterOf: (SeriesEntity) -> String? = { it.posterUrl?.takeIf { u -> u.isNotBlank() } ?: cachedPosters[it.id] }
    val activeHeroSeries = selectedSeries ?: series.itemSnapshotList.items.firstOrNull()
    val heroInfo = activeHeroSeries?.let { show ->
        buildSeriesHeroInfo(
            series = show,
            meta = selectedSeriesMeta?.takeIf { it.seriesId == show.id },
            posterUrl = posterOf(show),
            metadataMode = metadataMode,
        )
    }

    val hasAnyModal = sortOpen || searchDialogOpen || contextSeries != null || contextCategory != null ||
        moveItem != null || creatingCategory || setTmdbNameSeries != null || trailerTarget != null ||
        moveState != null || categoryMoveState != null

    MonoVodBrowseScaffold(
        monoBrowse = monoBrowse,
        series = true,
        allLabelRes = R.string.content_category_all_series,
        railItems = railItems,
        selectedKey = selectedKey,
        categoryLabel = categoryLabel,
        countText = countText,
        sealed = sealed,
        searchQuery = searchQuery,
        ratingFilter = ratingFilter,
        sortMode = sortMode,
        hero = heroInfo,
        items = series,
        gridState = effectiveGridState,
        railListState = railListState,
        railFocus = railFocus,
        filterBarFocus = filterBarFocus,
        sortFocus = sortFocus,
        firstItemFocus = firstItemFocus,
        restoreItemId = restoreShowId,
        restoreItemIndex = restoreShowIndex,
        restoreFocusRequester = restoreFocusRequester,
        hasAnyModal = hasAnyModal,
        chNavEnabled = chNavEnabled,
        chNavUpSkip = chNavUpSkip,
        chNavDownSkip = chNavDownSkip,
        onEntryHook = onEntryHook,
        itemId = { it.id },
        itemTitle = { TitleNormalizer.cleanTitle(it.canonicalTitle, it.name).ifBlank { it.name } },
        itemPoster = posterOf,
        itemYear = { it.year?.toString() },
        itemRating = { s ->
            val r = s.effectiveRatingX10?.takeIf { it in 1..100 }?.div(10.0)
                ?: s.rating?.takeIf { it > 0.0 && it <= 10.0 }
            r to if (ratingFilter != RatingFilterOption.ALL) RatingSource.IMDB else RatingSource.PROVIDER
        },
        onFocused = { show, _ -> vm.onSeriesFocused(show) },
        onClick = { show, index -> onOpenAt(index); vm.openSeries(show) },
        onLongClick = { show, index -> contextSeries = show; contextSeriesIndex = index },
        onOpenSearch = { searchDialogOpen = true },
        onSelectCategory = { item ->
            vm.select(item.key)
            if (item.sealed) lockVm.open(MediaType.SERIES, item.key)
        },
        onLongPressCategory = { item ->
            if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) contextCategory = item
        },
        onSelectRating = vm::setRatingFilter,
        onOpenSortMenu = { sortOpen = true },
        onUnlockSealed = { lockVm.open(MediaType.SERIES, selectedKey) },
        onResetRatingFilter = { vm.setRatingFilter(RatingFilterOption.ALL) },
        onClearSearch = { vm.setSearchQuery("") },
        onRestoreConsumed = onRestoredShow,
        modifier = modifier,
    )

    if (sortOpen) {
        MonoVodSortMenu(
            series = true,
            current = sortMode,
            onPick = vm::setSort,
            onDismiss = { sortOpen = false; runCatching { sortFocus.requestFocus() } },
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
            onOpenDetails = { idx -> onOpenAt(idx); vm.openSeries(show) },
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
    InAppToast(toast)
}

@Composable
private fun buildSeriesHeroInfo(
    series: SeriesEntity,
    meta: SeriesViewModel.SeriesMeta?,
    posterUrl: String?,
    metadataMode: MetadataMode,
): MonoVodHeroInfo {
    val cache = meta?.cache
    val tmdbWins = metadataMode == MetadataMode.TMDB_ONLY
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

@Composable
private fun MonoSeriesOptionsHost(
    vm: SeriesViewModel,
    series: SeriesEntity,
    index: Int,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
    favoriteIds: Set<Long>,
    selectedSeriesMeta: SeriesViewModel.SeriesMeta?,
    metadataMode: MetadataMode,
    posterUrl: String?,
    toast: tv.own.owntv.ui.components.InAppToastState,
    onOpenDetails: (Int) -> Unit,
    onPlayTrailer: (String, String) -> Unit,
    onMoveToCategory: (String?, String?) -> Unit,
    onSetTmdbName: () -> Unit,
    onDismiss: () -> Unit,
) {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    val cache = selectedSeriesMeta?.takeIf { it.seriesId == series.id }?.cache
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, series.id) { value = vm.isInHistory(series) }
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites

    val actions = buildList {
        add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let { onDismiss(); onPlayTrailer(series.name, it) }
        })
        add(MenuAction("favourite", stringResource(if (series.id in favoriteIds) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(series); onDismiss()
        })
        add(MenuAction("download", stringResource(R.string.content_download_all_episodes), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            vm.askBulkDownload(series, null); onDismiss()
        })
        add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(series.id); onDismiss()
        })
        if (canMove) {
            add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
                onDismiss(); vm.enterMoveMode(series, selectedKey)
            })
            add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = VodGroupOrganise) {
                val originKey = when (val k = selectedKey) {
                    is LiveKey.Folder -> vm.folderKey(k.id)
                    is LiveKey.Custom -> k.id
                    LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                    else -> null
                }
                val originName = railItems.firstOrNull { it.key == selectedKey }?.title
                onDismiss(); onMoveToCategory(originKey, originName)
            })
        }
        add(MenuAction("hide", stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF, group = VodGroupOrganise) {
            vm.hideSeries(series); onDismiss()
        })
        add(MenuAction("tmdb_details", stringResource(R.string.content_series_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            onDismiss(); onOpenDetails(index)
        })
        if (metadataMode.enrich) {
            add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchSeriesMeta(series)
            })
            add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onDismiss(); onSetTmdbName()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.series(series)
        })
    }

    MonoVodOptionsMenu(
        title = series.name,
        subtitle = series.year?.toString(),
        posterUrl = posterUrl,
        menu = ContentMenu.SERIES,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
        ),
        onDismiss = onDismiss,
    )
}

@Composable
private fun MonoSeriesAuxiliaryOverlays(
    vm: SeriesViewModel,
    lockVm: CategoryLockViewModel,
    toast: tv.own.owntv.ui.components.InAppToastState,
    moveItem: SeriesEntity?,
    moveOriginKey: String?,
    moveOriginName: String?,
    creatingCategory: Boolean,
    setTmdbNameSeries: SeriesEntity?,
    trailerTarget: Pair<String, String>?,
    moveState: SeriesViewModel.SeriesMoveState?,
    categoryMoveState: tv.own.owntv.core.customize.CategoryMove?,
    contextCategory: LiveRailItem?,
    onCreatingCategory: (Boolean) -> Unit,
    onClearMoveItem: () -> Unit,
    onClearTmdbName: () -> Unit,
    onClearTrailer: () -> Unit,
    onCloseContextCategory: () -> Unit,
) {
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    val researchingMsg = stringResource(R.string.content_researching_tmdb)

    if (creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); onCreatingCategory(false) },
            onDismiss = { onCreatingCategory(false) },
        )
    } else if (moveItem != null && moveOriginKey != null) {
        MoveToCategoryDialog(
            moveTargets = moveTargets.filterNot { it.id == moveOriginKey },
            originName = moveOriginName ?: stringResource(R.string.settings_customize_this_category),
            onNewCategory = { onCreatingCategory(true) },
            onMove = { targetId, keepInOrigin ->
                vm.moveToCategory(CustomizeKeys.series(moveItem), moveItem.id, moveOriginKey, targetId, keepInOrigin)
                onClearMoveItem()
            },
            onDismiss = onClearMoveItem,
        )
    }

    setTmdbNameSeries?.let { s ->
        var prefill by remember(s.id) { mutableStateOf<SeriesViewModel.TmdbNamePrefill?>(null) }
        LaunchedEffect(s.id) { prefill = vm.seriesTmdbNamePrefill(s) }
        prefill?.let { p ->
            SetTmdbNameDialog(
                initialTitle = p.title,
                initialYear = p.year,
                hasOverride = p.hasOverride,
                onSave = { title, year -> onClearTmdbName(); vm.setSeriesTmdbName(s, title, year); toast.show(researchingMsg) },
                onClear = { onClearTmdbName(); vm.clearSeriesTmdbName(s); toast.show(researchingMsg) },
                onDismiss = onClearTmdbName,
            )
        }
    }

    trailerTarget?.let { (title, key) ->
        TrailerPlayerScreen(videoKey = key, title = title, onExit = onClearTrailer)
    }

    moveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_series),
            itemNames = ms.items.map { it.name },
            activeIndex = ms.activeIndex,
            onMove = vm::move,
            onCommit = vm::commitMove,
            onCancel = vm::cancelMove,
        )
    }

    categoryMoveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = ms.items,
            activeIndex = ms.activeIndex,
            onMove = vm::moveCategory,
            onCommit = vm::commitCategoryMove,
            onCancel = vm::cancelCategoryMove,
        )
    }

    contextCategory?.takeIf { categoryMoveState == null }?.let { item ->
        RailCategoryMenu(
            item = item,
            name = item.displayLabel(R.string.content_category_all_series),
            restorePlan = vm::categoryRestorePlan,
            onHide = vm::hideCategory,
            onMove = vm::enterCategoryMoveMode,
            onRestore = vm::restoreCategory,
            onToggleLock = { lockVm.toggleLock(MediaType.SERIES, it) },
            onSealedAction = { key, action -> lockVm.open(MediaType.SERIES, key, action) },
            onClose = onCloseContextCategory,
        )
    }

    CategoryLockPrompts(
        MediaType.SERIES,
        onAction = { key, action -> action.run(key, vm::hideCategory, vm::enterCategoryMoveMode, vm::restoreCategory) },
    ) { _, _ -> }
}
