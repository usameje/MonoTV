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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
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
import tv.own.owntv.features.shell.components.vodRuntime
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
 * Movies tab of `MonoShell`: the approved 2-Level Prime Video Browse.
 *
 * Level 1 ([MonoVodHubScreen]) — `For You`'s `HeroPage` + `BackdropHero` + `HeroCarousel` +
 * `HeroTrailer` over 2:3 portrait rows (`Continue watching`, `Top rated`, `Recently added`,
 * `Categories` strip, viewport-lazy provider category previews).
 *
 * Level 2 ([MonoVodCategoryGridScreen]) — full-width focused category grid with a live preview
 * header, compact toolbar (category pill, IMDb rating filter, sort, search) and a 6-column 2:3
 * paged grid. Zero permanent side rail.
 *
 * Details always open detached through `ShellDetailsHost` (no tab flash); Back unwinds
 * popup/picker -> grid -> hub, restoring the exact row/card focus.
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
    val hubVm: MonoVodHubViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()
    val level by hubVm.movieLevel.collectAsStateWithLifecycle()
    val currentLevel = level

    // Level 1 hub data.
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    val sortMode by vm.sortMode.collectAsStateWithLifecycle()
    val ratingFilter by vm.ratingFilter.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val moveState by vm.moveState.collectAsStateWithLifecycle()
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberMovies by settingsVm.rememberLastMovies.collectAsStateWithLifecycle()

    val slides by hubVm.movieSlides.collectAsStateWithLifecycle()
    val topRated by hubVm.movieTopRated.collectAsStateWithLifecycle()
    val recent by hubVm.movieRecent.collectAsStateWithLifecycle()
    val continueItems by hubVm.movieContinue.collectAsStateWithLifecycle()
    val continueProgress by hubVm.movieContinueProgress.collectAsStateWithLifecycle()
    val allCount by hubVm.movieAllCount.collectAsStateWithLifecycle()
    val categoryCounts by hubVm.movieCategoryCounts.collectAsStateWithLifecycle()
    val categoryPreviews by hubVm.movieCatPreviews.collectAsStateWithLifecycle()
    val artwork by hubVm.movieArtwork.collectAsStateWithLifecycle()
    val trailerKeys by hubVm.movieTrailerKeys.collectAsStateWithLifecycle()

    val gridState = rememberLazyGridState()
    val perCategoryGrid = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val effectiveGridState = if (rememberMovies) perCategoryGrid.getOrPut(selectedKey) { LazyGridState() } else gridState
    val railListState = rememberLazyListState()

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
    var pickerOpen by remember { mutableStateOf(false) }
    val toast = rememberInAppToast()

    // Coming back from the player or Details: where the user was.
    // Coming back from Details or the player the screen recomposes with the target still set:
    // the hub's and grid's own effects re-focus the exact row/card. Hero restores land on Play.
    val restore by hubVm.movieRestore.collectAsStateWithLifecycle()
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
    val categoryLabel = selectedItem?.let { monoVodCategoryLabel(it, R.string.content_category_all_movies) }
        ?: stringResource(R.string.content_category_all_movies)
    val countText = if (sealed) "" else vodCount(false, count)
    val posterOf: (MovieEntity) -> String? = { it.posterUrl?.takeIf { u -> u.isNotBlank() } ?: cachedPosters[it.id] }

    val hasAnyModal = sortOpen || searchDialogOpen || contextMovie != null || contextCategory != null ||
        moveItem != null || creatingCategory || setTmdbNameMovie != null || trailerTarget != null ||
        pickerOpen

    // Focused-item hero info (Level 2 header + Level 1 browse panel).
    val selectedMovie by vm.selectedMovie.collectAsStateWithLifecycle()
    val selectedMovieMeta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val moviesPager = vm.movies.collectAsLazyPagingItems()
    val activeHeroMovie = selectedMovie ?: moviesPager.itemSnapshotList.items.firstOrNull()
    val heroInfo = activeHeroMovie?.let { movie ->
        buildMovieHeroInfo(
            movie = movie,
            meta = selectedMovieMeta?.takeIf { it.movieId == movie.id },
            posterUrl = posterOf(movie),
            metadataMode = metadataMode,
        )
    }

    LaunchedEffect(effectiveGridState, moviesPager) {
        snapshotFlow {
            effectiveGridState.layoutInfo.visibleItemsInfo
                .mapNotNull { info -> moviesPager.peek(info.index) }
                .filter { it.posterUrl.isNullOrBlank() }
        }.distinctUntilChanged().collect { vm.onPosterlessVisible(it) }
    }

    // Level 2: pick the category in the browse VM.
    LaunchedEffect(currentLevel) {
        (currentLevel as? MonoBrowseLevel.Grid)?.let { grid -> vm.select(grid.key) }
    }

    val openGrid: (LiveKey, SettingsRepository.SortMode?, String, Any) -> Unit = { key, sort, rowKey, cardKey ->
        sort?.let(vm::setSort)
        hubVm.setMovieRestore(MonoVodRestore.Hub(rowKey, cardKey))
        hubVm.openMovieGrid(key, rowKey, cardKey)
    }
    val openPicker: (String, Any) -> Unit = { rowKey, cardKey ->
        hubVm.setMovieRestore(MonoVodRestore.Hub(rowKey, cardKey))
        pickerOpen = true
    }
    val openDetails: (MovieEntity, String, Any) -> Unit = { movie, rowKey, cardKey ->
        hubVm.setMovieRestore(
            when {
                rowKey == "hero" -> MonoVodRestore.Hero
                currentLevel is MonoBrowseLevel.Grid -> MonoVodRestore.Grid(movie.id)
                else -> MonoVodRestore.Hub(rowKey, cardKey)
            },
        )
        vm.openMovie(movie)
    }
    val playHero: (MovieEntity) -> Unit = { movie ->
        hubVm.setMovieRestore(if (currentLevel is MonoBrowseLevel.Grid) MonoVodRestore.Grid(movie.id) else MonoVodRestore.Hero)
        vm.openMovie(movie)
    }

    val movieItemRating: (MovieEntity) -> Pair<Double?, RatingSource> = { m ->
        val r = monoValidRating(m.effectiveRatingX10, m.rating)
        r to if (ratingFilter != RatingFilterOption.ALL) RatingSource.IMDB else RatingSource.PROVIDER
    }
    val heroMap = movieHubHeroMap(slides + continueItems + topRated + recent + categoryPreviews.values.flatten(), artwork)
    val heroSlides = remember(slides, heroMap) {
        slides.map { m -> m to (heroMap[m.id] ?: movieHubHeroContent(m, artwork[m.id], null)) }
    }
    val heroTrailerKeys = remember(slides, trailerKeys) {
        slides.map { trailerKeys[it.id] }
    }
    // Focused item: cache-only TMDB lookup (trailer key) after the standard 300 ms rest.
    LaunchedEffect(currentLevel, selectedMovie) {
        val m = selectedMovie ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        if (selectedMovie?.id != m.id) return@LaunchedEffect
        if (currentLevel is MonoBrowseLevel.Grid) hubVm.noteMovieTrailer(m.id, hubVm.movieDetailCache(m)?.trailerKey)
    }
    LaunchedEffect(heroSlides.size) {
        val first = heroSlides.firstOrNull()?.first ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        if (heroSlides.firstOrNull()?.first?.id == first.id) {
            hubVm.noteMovieTrailer(first.id, hubVm.movieDetailCache(first)?.trailerKey)
        }
    }

    when (currentLevel) {
        is MonoBrowseLevel.Grid -> {
            val grid = currentLevel
            MonoVodCategoryGridScreen(
                monoBrowse = monoBrowse,
                series = false,
                allLabelRes = R.string.content_category_all_movies,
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
                items = moviesPager,
                itemId = { it.id },
                itemTitle = { TitleNormalizer.cleanTitle(it.canonicalTitle, it.name).ifBlank { it.name } },
                itemPoster = posterOf,
                itemYear = { it.year?.toString() },
                itemRating = movieItemRating,
                onFocused = { movie, _ -> vm.onMovieFocused(movie) },
                onClick = { movie, _ -> openDetails(movie, "__grid__", movie.id) },
                onLongClick = { movie, index -> contextMovie = movie; contextMovieIndex = index },
                onConsumedRestore = { hubVm.clearMovieRestore() },
                onOpenCategoryPicker = { pickerOpen = true },
                onLongPressCategory = { contextCategory = selectedItem },
                onOpenSearch = { searchDialogOpen = true },
                onSelectRating = vm::setRatingFilter,
                onOpenSortMenu = { sortOpen = true },
                onUnlockSealed = { lockVm.open(MediaType.MOVIE, grid.key) },
                onResetRatingFilter = { vm.setRatingFilter(RatingFilterOption.ALL) },
                onClearSearch = { vm.setSearchQuery("") },
                onBackToHub = {
                    val g = level as MonoBrowseLevel.Grid
                    hubVm.setMovieRestore(
                        MonoVodRestore.Hub(g.returnRowKey ?: HUB_ROW_CATEGORIES, g.returnCardKey),
                    )
                    hubVm.closeMovieGrid()
                },
                modifier = modifier,
            )
        }
        MonoBrowseLevel.Hub -> {
            val hub = restore as? MonoVodRestore.Hub
            MonoVodHubScreen(
                monoBrowse = monoBrowse,
                allLabelRes = R.string.content_category_all_movies,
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
                onConsumedReturnTarget = { _, _ -> hubVm.clearMovieRestore() },
                onEntryHook = onEntryHook,
                itemId = { it.id },
                itemTitle = { TitleNormalizer.cleanTitle(it.canonicalTitle, it.name).ifBlank { it.name } },
                itemPoster = posterOf,
                itemYear = { it.year?.toString() },
                itemRating = movieItemRating,
                toHeroContent = { m -> heroMap[m.id] ?: HeroContent(title = m.name, backdrop = null) },
                onItemFocused = vm::onMovieFocused,
                onPlayHero = playHero,
                onOpenDetails = openDetails,
                onLongPressItem = { movie -> contextMovie = movie; contextMovieIndex = -1 },
                onRequestCategoryPreview = hubVm::requestMovieCategoryPreview,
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
            allLabelRes = R.string.content_category_all_movies,
            categoryCounts = categoryCounts,
            onSelect = { item ->
                pickerOpen = false
                if (item.sealed) lockVm.open(MediaType.MOVIE, item.key)
                if (currentLevel is MonoBrowseLevel.Grid) {
                    vm.select(item.key)
                    hubVm.clearMovieRestore()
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
            series = false,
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

    var contextSubs by remember(contextMovie?.id) {
        mutableStateOf(emptyList<tv.own.owntv.core.database.dao.LinkedSubtitle>())
    }
    LaunchedEffect(contextMovie?.id) {
        contextMovie?.let { contextSubs = runCatching { vm.downloadedSubtitles(it) }.getOrDefault(emptyList()) }
            ?: run { contextSubs = emptyList() }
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
            onOpenDetails = { openDetails(movie, "__menu__", movie.id) },
            onPlayTrailer = { title, key -> trailerTarget = title to key },
            onMoveToCategory = { originKey, originName ->
                moveOriginKey = originKey; moveOriginName = originName; moveItem = movie
            },
            onSetTmdbName = { setTmdbNameMovie = movie },
            onDeleteSubs = {},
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
        moveState = moveState,
        categoryMoveState = categoryMoveState,
        contextCategory = contextCategory,
        onCreatingCategory = { creatingCategory = it },
        onClearMoveItem = { moveItem = null },
        onClearTmdbName = { setTmdbNameMovie = null },
        onClearTrailer = { trailerTarget = null },
        onCloseContextCategory = { contextCategory = null },
    )
    InAppToast(toast)
}

/** Reads the option host's subtitle list for the currently open title (cache-only, no network). */
@Composable
internal fun buildMovieHeroInfo(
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
    val duration = movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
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

/**
 * Level 1 `HeroContent` for a movie: cache-only TMDB artwork over the provider's own data.
 * [durationLabel] is precomputed by the composable caller (string resources are not callable here).
 */
internal fun movieHubHeroContent(
    movie: MovieEntity,
    art: tv.own.owntv.core.metadata.CachedArtwork?,
    durationLabel: String?,
): HeroContent {
    val rating = monoValidRating(movie.effectiveRatingX10, movie.rating)
    return HeroContent(
        title = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name).ifBlank { movie.name },
        backdrop = art?.heroBackdropUrl ?: art?.backdropUrl ?: movie.backdropUrl?.takeIf { it.isNotBlank() },
        description = movie.plot?.takeIf { it.isNotBlank() },
        year = movie.year?.toString(),
        rating = rating,
        ratingSource = RatingSource.PROVIDER,
        details = listOfNotNull(durationLabel),
        logo = art?.logoUrl,
        posterFallback = movie.posterUrl?.takeIf { it.isNotBlank() },
    )
}

/** `HeroContent` per hub item, keyed by id: everything the panel, carousel and rows show. */
@Composable
internal fun movieHubHeroMap(
    items: List<MovieEntity>,
    artwork: Map<Long, tv.own.owntv.core.metadata.CachedArtwork>,
): Map<Long, HeroContent> {
    val out = HashMap<Long, HeroContent>(items.size)
    for (m in items) {
        out[m.id] = movieHubHeroContent(
            m,
            artwork[m.id],
            m.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) },
        )
    }
    return out
}

internal fun parseJsonArray(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }.getOrDefault(emptyList())
}
