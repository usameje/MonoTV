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
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.details.MovieDetailsScreen
import tv.own.owntv.features.details.resolveRatingForDisplay
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.features.shell.components.vodCount
import tv.own.owntv.features.subtitles.SubtitleDeletePopup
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
 * Redesigned Movies Browse screen for `MonoShell`:
 * inspired by `MonoLiveScreen` and `ForYouScreen` with zero OwnTV Stage menus/components.
 */
@Composable
internal fun MonoMoviesBrowseScreen(
    monoBrowse: MonoBrowseHost,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    openedMovie: MovieEntity? = null,
    modifier: Modifier = Modifier,
) {
    val vm: MovieViewModel = koinViewModel()
    var returnToMovieId by remember { mutableStateOf<Long?>(null) }
    var returnToIndex by remember { mutableIntStateOf(-1) }
    LaunchedEffect(openedMovie) { openedMovie?.let { returnToMovieId = it.id } }

    if (openedMovie != null) {
        MovieDetailsScreen(
            movie = openedMovie,
            vm = vm,
            onFullscreen = onFullscreen,
            onChildFocused = onChildFocused,
            restoreFocus = restoreFocus,
            onRestored = onRestored,
            onClose = { vm.closeMovie() },
            modifier = modifier,
        )
    } else {
        if (restoreFocus) onRestored()
        MonoMoviesBrowseContent(
            vm = vm,
            monoBrowse = monoBrowse,
            restoreMovieId = returnToMovieId,
            restoreMovieIndex = returnToIndex,
            onOpenAt = { returnToIndex = it },
            onRestoredMovie = { returnToMovieId = null; returnToIndex = -1 },
            onEntryHook = onEntryHook,
            modifier = modifier,
        )
    }
}

@Composable
private fun MonoMoviesBrowseContent(
    vm: MovieViewModel,
    monoBrowse: MonoBrowseHost,
    restoreMovieId: Long?,
    restoreMovieIndex: Int,
    onOpenAt: (Int) -> Unit,
    onRestoredMovie: () -> Unit,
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
    val selectedMovie by vm.selectedMovie.collectAsStateWithLifecycle()
    val selectedMovieMeta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val moveState by vm.moveState.collectAsStateWithLifecycle()
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberMovies by settingsVm.rememberLastMovies.collectAsStateWithLifecycle()
    val movies = vm.movies.collectAsLazyPagingItems()

    val gridState = rememberLazyGridState()
    val perCategoryGrid = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val effectiveGridState = if (rememberMovies) perCategoryGrid.getOrPut(selectedKey) { LazyGridState() } else gridState
    val railListState = rememberLazyListState()
    LaunchedEffect(selectedKey, rememberMovies) {
        if (!rememberMovies) runCatching { gridState.scrollToItem(0) }
    }

    LaunchedEffect(effectiveGridState, movies) {
        snapshotFlow {
            effectiveGridState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> movies.peek(info.index) }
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
    var contextMovie by remember { mutableStateOf<MovieEntity?>(null) }
    var contextMovieIndex by remember { mutableIntStateOf(-1) }
    var contextCategory by remember { mutableStateOf<LiveRailItem?>(null) }
    var moveItem by remember { mutableStateOf<MovieEntity?>(null) }
    var moveOriginKey by remember { mutableStateOf<String?>(null) }
    var moveOriginName by remember { mutableStateOf<String?>(null) }
    var creatingCategory by remember { mutableStateOf(false) }
    var setTmdbNameMovie by remember { mutableStateOf<MovieEntity?>(null) }
    var trailerTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var contextSubs by remember { mutableStateOf<List<LinkedSubtitle>>(emptyList()) }
    var showDeleteSubs by remember { mutableStateOf(false) }

    val selectedItem = railItems.firstOrNull { it.key == selectedKey }
    val sealed = selectedItem?.sealed == true
    val categoryLabel = selectedItem?.let { monoVodCategoryLabel(it, R.string.content_category_all_movies) }
        ?: stringResource(R.string.content_category_all_movies)
    val countText = if (sealed) "" else vodCount(false, count)
    val posterOf: (MovieEntity) -> String? = { it.posterUrl?.takeIf { u -> u.isNotBlank() } ?: cachedPosters[it.id] }
    val activeHeroMovie = selectedMovie ?: movies.itemSnapshotList.items.firstOrNull()
    val heroInfo = activeHeroMovie?.let { movie ->
        buildMovieHeroInfo(
            movie = movie,
            meta = selectedMovieMeta?.takeIf { it.movieId == movie.id },
            posterUrl = posterOf(movie),
            metadataMode = metadataMode,
        )
    }

    val hasAnyModal = sortOpen || searchDialogOpen || contextMovie != null || contextCategory != null ||
        moveItem != null || creatingCategory || setTmdbNameMovie != null || trailerTarget != null ||
        showDeleteSubs || moveState != null || categoryMoveState != null

    MonoVodBrowseScaffold(
        monoBrowse = monoBrowse,
        series = false,
        allLabelRes = R.string.content_category_all_movies,
        railItems = railItems,
        selectedKey = selectedKey,
        categoryLabel = categoryLabel,
        countText = countText,
        sealed = sealed,
        searchQuery = searchQuery,
        ratingFilter = ratingFilter,
        sortMode = sortMode,
        hero = heroInfo,
        items = movies,
        gridState = effectiveGridState,
        railListState = railListState,
        railFocus = railFocus,
        filterBarFocus = filterBarFocus,
        sortFocus = sortFocus,
        firstItemFocus = firstItemFocus,
        restoreItemId = restoreMovieId,
        restoreItemIndex = restoreMovieIndex,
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
        itemRating = { m ->
            val r = m.effectiveRatingX10?.takeIf { it in 1..100 }?.div(10.0)
                ?: m.rating?.takeIf { it > 0.0 && it <= 10.0 }
            r to if (ratingFilter != RatingFilterOption.ALL) RatingSource.IMDB else RatingSource.PROVIDER
        },
        onFocused = { movie, _ -> vm.onMovieFocused(movie) },
        onClick = { movie, index -> onOpenAt(index); vm.openMovie(movie) },
        onLongClick = { movie, index -> contextMovie = movie; contextMovieIndex = index },
        onOpenSearch = { searchDialogOpen = true },
        onSelectCategory = { item ->
            vm.select(item.key)
            if (item.sealed) lockVm.open(MediaType.MOVIE, item.key)
        },
        onLongPressCategory = { item ->
            if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) contextCategory = item
        },
        onSelectRating = vm::setRatingFilter,
        onOpenSortMenu = { sortOpen = true },
        onUnlockSealed = { lockVm.open(MediaType.MOVIE, selectedKey) },
        onResetRatingFilter = { vm.setRatingFilter(RatingFilterOption.ALL) },
        onClearSearch = { vm.setSearchQuery("") },
        onRestoreConsumed = onRestoredMovie,
        modifier = modifier,
    )

    if (sortOpen) {
        MonoVodSortMenu(
            series = false,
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

    LaunchedEffect(contextMovie?.id) {
        contextSubs = contextMovie?.let { runCatching { vm.downloadedSubtitles(it) }.getOrDefault(emptyList()) } ?: emptyList()
    }

    contextMovie?.let { movie ->
        MonoMovieOptionsHost(
            vm = vm,
            movie = movie,
            index = contextMovieIndex,
            selectedKey = selectedKey,
            railItems = railItems,
            favoriteIds = favoriteIds,
            downloadStates = downloadStates,
            selectedMovie = selectedMovie,
            selectedMovieMeta = selectedMovieMeta,
            selectedProgress = selectedProgress,
            metadataMode = metadataMode,
            posterUrl = posterOf(movie),
            subs = contextSubs,
            toast = toast,
            onOpenDetails = { idx -> onOpenAt(idx); vm.openMovie(movie) },
            onPlayTrailer = { title, key -> trailerTarget = title to key },
            onMoveToCategory = { originKey, originName ->
                moveOriginKey = originKey; moveOriginName = originName; moveItem = movie
            },
            onSetTmdbName = { setTmdbNameMovie = movie },
            onDeleteSubs = { showDeleteSubs = true },
            onDismiss = { contextMovie = null },
        )
    }

    MonoMovieAuxiliaryOverlays(
        vm = vm,
        lockVm = lockVm,
        toast = toast,
        moveItem = moveItem,
        moveOriginKey = moveOriginKey,
        moveOriginName = moveOriginName,
        creatingCategory = creatingCategory,
        setTmdbNameMovie = setTmdbNameMovie,
        trailerTarget = trailerTarget,
        showDeleteSubs = showDeleteSubs,
        contextMovie = contextMovie,
        contextSubs = contextSubs,
        moveState = moveState,
        categoryMoveState = categoryMoveState,
        contextCategory = contextCategory,
        onCreatingCategory = { creatingCategory = it },
        onClearMoveItem = { moveItem = null },
        onClearTmdbName = { setTmdbNameMovie = null },
        onClearTrailer = { trailerTarget = null },
        onUpdateSubs = { contextSubs = it },
        onCloseDeleteSubs = { closeMenu -> showDeleteSubs = false; if (closeMenu) contextMovie = null },
        onCloseContextCategory = { contextCategory = null },
    )
    InAppToast(toast)
}

@Composable
private fun buildMovieHeroInfo(
    movie: MovieEntity,
    meta: MovieViewModel.MovieMeta?,
    posterUrl: String?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
): MonoVodHeroInfo {
    val cache = meta?.cache
    val tmdbWins = metadataMode == tv.own.owntv.core.metadata.MetadataMode.TMDB_ONLY
    val title = tv.own.owntv.ui.shared.details.resolveDetailsTitle(
        tmdbTitle = cache?.title,
        cleanedProviderTitle = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name),
        rawName = movie.name,
        tmdbWins = tmdbWins,
    )
    val (rating, ratingSource) = resolveRatingForDisplay(
        localImdbRating = meta?.localImdbRating,
        providerRating = movie.rating,
        tmdbRating = cache?.rating,
        mode = metadataMode,
    )
    val year = (if (tmdbWins) cache?.year ?: movie.year else movie.year ?: cache?.year)?.toString()
    val duration = movie.durationSecs?.takeIf { it > 0 }?.let { secs ->
        val mins = (secs / 60).coerceAtLeast(1)
        val h = mins / 60
        val m = mins % 60
        if (h > 0) stringResource(R.string.home_duration_hours_minutes, h, m)
        else stringResource(R.string.player_duration_minutes, m)
    }
    val genres = remember(cache?.genresJson) { parseJsonArray(cache?.genresJson).take(3).joinToString(" · ") }
    val providerPlot = movie.plot?.takeIf { it.isNotBlank() }
    return MonoVodHeroInfo(
        id = movie.id,
        title = title,
        backdropUrl = MetadataImages.backdrop(cache?.backdropPath, size = "w1280")
            ?: movie.backdropUrl?.takeIf { it.isNotBlank() },
        posterFallbackUrl = posterUrl ?: MetadataImages.poster(cache?.posterPath),
        logoUrl = MetadataImages.logo(cache?.logoPath),
        year = year,
        rating = rating?.takeIf { it > 0.0 && it <= 10.0 },
        ratingSource = ratingSource,
        details = listOfNotNull(duration, genres.takeIf { it.isNotBlank() }),
        overview = if (tmdbWins) cache?.overview ?: providerPlot else providerPlot ?: cache?.overview,
    )
}

@Composable
private fun MonoMovieOptionsHost(
    vm: MovieViewModel,
    movie: MovieEntity,
    index: Int,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
    favoriteIds: Set<Long>,
    downloadStates: Map<Long, tv.own.owntv.core.database.entity.DownloadEntity>,
    selectedMovie: MovieEntity?,
    selectedMovieMeta: MovieViewModel.MovieMeta?,
    selectedProgress: tv.own.owntv.core.database.entity.PlaybackProgressEntity?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    posterUrl: String?,
    subs: List<LinkedSubtitle>,
    toast: tv.own.owntv.ui.components.InAppToastState,
    onOpenDetails: (Int) -> Unit,
    onPlayTrailer: (String, String) -> Unit,
    onMoveToCategory: (String?, String?) -> Unit,
    onSetTmdbName: () -> Unit,
    onDeleteSubs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val alreadyDownloadedMsg = stringResource(R.string.content_already_downloaded)
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    val cache = selectedMovieMeta?.takeIf { it.movieId == movie.id }?.cache
    val watched = selectedProgress?.takeIf { selectedMovie?.id == movie.id }?.let { vm.isMovieCompleted(it) } == true
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, movie.id) { value = vm.isInHistory(movie) }
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites

    val actions = buildList {
        add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let { onDismiss(); onPlayTrailer(movie.name, it) }
        })
        if (!isJellyfinCatalogItem(movie.streamUrl)) {
            add(MenuAction("play_external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = VodGroupWatch) {
                onDismiss(); vm.playExternal(movie)
            })
        }
        add(MenuAction("favourite", stringResource(if (movie.id in favoriteIds) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(movie); onDismiss()
        })
        add(MenuAction("mark_watched", stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), OwnTVIcon.CHECK, group = VodGroupLibrary) {
            if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie); onDismiss()
        })
        add(MenuAction("download", stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            onDismiss()
            if (downloadStates[movie.id] != null) toast.show(alreadyDownloadedMsg) else vm.download(movie)
        })
        add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(movie.id); onDismiss()
        })
        if (canMove) {
            add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
                onDismiss(); vm.enterMoveMode(movie, selectedKey)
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
            vm.hideMovie(movie); onDismiss()
        })
        add(MenuAction("tmdb_details", stringResource(R.string.content_movie_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            onDismiss(); onOpenDetails(index)
        })
        if (metadataMode.enrich) {
            add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchMovieMeta(movie)
            })
            add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onDismiss(); onSetTmdbName()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.movie(movie)
        })
        add(MenuAction("delete_subtitles", stringResource(R.string.content_delete_subtitles), OwnTVIcon.SUBTITLE, group = VodGroupDetails) {
            if (subs.isNotEmpty()) onDeleteSubs()
        })
    }

    MonoVodOptionsMenu(
        title = movie.name,
        subtitle = movie.year?.toString(),
        posterUrl = posterUrl,
        menu = ContentMenu.MOVIE,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
            "delete_subtitles".takeIf { subs.isEmpty() },
        ),
        onDismiss = onDismiss,
    )
}

@Composable
private fun MonoMovieAuxiliaryOverlays(
    vm: MovieViewModel,
    lockVm: CategoryLockViewModel,
    toast: tv.own.owntv.ui.components.InAppToastState,
    moveItem: MovieEntity?,
    moveOriginKey: String?,
    moveOriginName: String?,
    creatingCategory: Boolean,
    setTmdbNameMovie: MovieEntity?,
    trailerTarget: Pair<String, String>?,
    showDeleteSubs: Boolean,
    contextMovie: MovieEntity?,
    contextSubs: List<LinkedSubtitle>,
    moveState: MovieViewModel.MovieMoveState?,
    categoryMoveState: tv.own.owntv.core.customize.CategoryMove?,
    contextCategory: LiveRailItem?,
    onCreatingCategory: (Boolean) -> Unit,
    onClearMoveItem: () -> Unit,
    onClearTmdbName: () -> Unit,
    onClearTrailer: () -> Unit,
    onUpdateSubs: (List<LinkedSubtitle>) -> Unit,
    onCloseDeleteSubs: (Boolean) -> Unit,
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
                vm.moveToCategory(CustomizeKeys.movie(moveItem), moveItem.id, moveOriginKey, targetId, keepInOrigin)
                onClearMoveItem()
            },
            onDismiss = onClearMoveItem,
        )
    }

    if (showDeleteSubs && contextMovie != null && contextSubs.isNotEmpty()) {
        SubtitleDeletePopup(
            contentTitle = contextMovie.name,
            items = contextSubs,
            onDelete = { sub ->
                vm.deleteSubtitle(sub.cacheId)
                val left = contextSubs.filterNot { it.cacheId == sub.cacheId }
                onUpdateSubs(left)
                if (left.isEmpty()) onCloseDeleteSubs(true)
            },
            onDismiss = { onCloseDeleteSubs(false) },
        )
    }

    setTmdbNameMovie?.let { m ->
        var prefill by remember(m.id) { mutableStateOf<MovieViewModel.TmdbNamePrefill?>(null) }
        LaunchedEffect(m.id) { prefill = vm.movieTmdbNamePrefill(m) }
        prefill?.let { p ->
            SetTmdbNameDialog(
                initialTitle = p.title,
                initialYear = p.year,
                hasOverride = p.hasOverride,
                onSave = { title, year -> onClearTmdbName(); vm.setMovieTmdbName(m, title, year); toast.show(researchingMsg) },
                onClear = { onClearTmdbName(); vm.clearMovieTmdbName(m); toast.show(researchingMsg) },
                onDismiss = onClearTmdbName,
            )
        }
    }

    trailerTarget?.let { (title, key) ->
        TrailerPlayerScreen(videoKey = key, title = title, onExit = onClearTrailer)
    }

    moveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_movie),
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
            name = item.displayLabel(R.string.content_category_all_movies),
            restorePlan = vm::categoryRestorePlan,
            onHide = vm::hideCategory,
            onMove = vm::enterCategoryMoveMode,
            onRestore = vm::restoreCategory,
            onToggleLock = { lockVm.toggleLock(MediaType.MOVIE, it) },
            onSealedAction = { key, action -> lockVm.open(MediaType.MOVIE, key, action) },
            onClose = onCloseContextCategory,
        )
    }

    CategoryLockPrompts(
        MediaType.MOVIE,
        onAction = { key, action -> action.run(key, vm::hideCategory, vm::enterCategoryMoveMode, vm::restoreCategory) },
    ) { _, _ -> }
}

internal fun parseJsonArray(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }.getOrDefault(emptyList())
}
