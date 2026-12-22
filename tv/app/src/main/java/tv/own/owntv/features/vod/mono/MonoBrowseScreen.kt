package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.collectRowsOf
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.R
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.mono.rememberFocusedBounds
import tv.own.owntv.ui.components.mono.trackFocusedBounds
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.RESTORE_GIVE_UP_MS
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.features.shell.ContinueCallbacks
import androidx.compose.ui.platform.LocalContext

/** What one composition of the browse tab works with. */
internal class MonoBrowseContext<T : Any>(
    val model: MonoVodModel<T>,
    val host: MonoBrowseHost,
    val dialogs: MonoBrowseDialogs<T>,
    val lockVm: CategoryLockViewModel,
    val pager: LazyPagingItems<T>,
    val railItems: List<LiveRailItem>,
    val selectedKey: LiveKey,
    val cards: MonoCardTraits<T>,
    val onEntryHook: (((() -> Boolean)?) -> Unit)?,
) {
    val selectedItem: LiveRailItem? = railItems.firstOrNull { it.key == selectedKey }

    fun openDetails(item: T, rowKey: String, cardKey: Any) {
        val inGrid = model.nav.level.value is MonoBrowseLevel.Grid
        model.nav.setRestore(detailsRestore(rowKey, inGrid, model.id(item), cardKey))
        model.open(item)
    }

    /** OK on a Continue watching card: the player, then back to this card; Details when only the show is left. */
    fun resume(item: T, toast: (Int) -> Unit) {
        val id = model.id(item)
        val card = model.continueCards.value[id] ?: return openDetails(item, HUB_ROW_CONTINUE, id)
        host.continueActions.resume(
            card,
            ContinueCallbacks(
                beforePlayer = { model.nav.setRestore(MonoVodRestore.Hub(HUB_ROW_CONTINUE, id)) },
                openShow = { openDetails(item, HUB_ROW_CONTINUE, id) },
                message = toast,
            ),
        )
    }

    /** Opens the grid of [key] from a hub row; a "See all" of Top rated or Recently added borrows that row's sort. */
    fun openGrid(key: LiveKey, rowKey: String, cardKey: Any) {
        model.showSort(seeAllSort(rowKey).takeIf { key == LiveKey.All })
        model.nav.open(key, rowKey, cardKey)
    }

    fun pickCategory(item: LiveRailItem) {
        dialogs.pickerOpen = false
        if (item.sealed) lockVm.open(model.mediaType, item.key)
        if (model.nav.level.value is MonoBrowseLevel.Grid) {
            model.showSort(null)
            model.nav.moveTo(item.key)
            model.select(item.key)
        } else {
            openGrid(item.key, HUB_ROW_CATEGORIES, item.key.toString())
        }
    }
}

/**
 * The 2-level browse of the Movies and Series tabs.
 *
 * Level 1 ([MonoVodHubScreen]) is For You's hero page over poster rows; Level 2
 * ([MonoVodCategoryGridScreen]) is a full-width grid of one category. Details open detached through
 * `ShellDetailsHost`; Back unwinds popup -> grid -> hub and restores the exact row or card.
 */
@Composable
internal fun <T : Any> MonoBrowseScreen(
    model: MonoVodModel<T>,
    host: MonoBrowseHost,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val railItems by model.railItems.collectAsStateWithLifecycle()
    val selectedKey by model.selectedKey.collectAsStateWithLifecycle()
    val level by model.nav.level.collectAsStateWithLifecycle()
    val toast = rememberInAppToast()
    val focused = rememberFocusedBounds()
    val context = MonoBrowseContext(
        model = model,
        host = host,
        dialogs = remember(model.series) { MonoBrowseDialogs() },
        lockVm = koinViewModel(),
        pager = model.pager.collectRowsOf((level as? MonoBrowseLevel.Grid)?.key ?: selectedKey),
        railItems = railItems,
        selectedKey = selectedKey,
        cards = monoCardTraits(model),
        onEntryHook = onEntryHook,
    )
    val gridState = rememberBrowseGridState(model.series, selectedKey)

    RestoreHeroFocus(context, restoreFocus, onRestored)
    BrowseEffects(context, level, gridState)
    when (val current = level) {
        is MonoBrowseLevel.Grid -> MonoBrowseGrid(context, current, gridState, modifier.trackFocusedBounds(focused))
        MonoBrowseLevel.Hub -> {
            val resources = LocalContext.current.resources
            MonoBrowseHub(context, { toast.show(resources.getString(it)) }, modifier.trackFocusedBounds(focused))
        }
    }
    MonoBrowseOverlays(context, toast)
    model.Extras()
    MonoToast(toast, avoid = focused)
}

@Composable
private fun <T : Any> monoCardTraits(model: MonoVodModel<T>): MonoCardTraits<T> {
    val cachedPosters by model.cachedPosters.collectAsStateWithLifecycle()
    val artwork by model.artwork.collectAsStateWithLifecycle()
    fun images(item: T) = monoCardImages(
        model.providerPoster(item),
        artwork[model.id(item)]?.posterUrl ?: cachedPosters[model.id(item)],
    )
    return MonoCardTraits(
        id = model::id,
        title = model::title,
        poster = { images(it).first },
        year = { model.year(it)?.toString() },
        rating = model::rating,
        posterFallback = { images(it).second },
        providerBackdrop = model::providerBackdrop,
        art = { artwork[model.id(it)] },
        requestArtwork = model::requestFacts,
        claimHint = model::claimHoldHint,
    )
}

@Composable
private fun rememberBrowseGridState(series: Boolean, selectedKey: LiveKey): LazyGridState {
    val settings: SettingsViewModel = koinViewModel()
    val remembersMovies by settings.rememberLastMovies.collectAsStateWithLifecycle()
    val remembersSeries by settings.rememberLastSeries.collectAsStateWithLifecycle()
    val shared = rememberLazyGridState()
    val perCategory = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val remembers = if (series) remembersSeries else remembersMovies
    return if (remembers) perCategory.getOrPut(selectedKey) { LazyGridState() } else shared
}

/** Returning from Details or the player: a hero restore lands on Play; rows and grid restore themselves. */
@Composable
private fun <T : Any> RestoreHeroFocus(context: MonoBrowseContext<T>, restoreFocus: Boolean, onRestored: () -> Unit) {
    val restore by context.model.nav.restore.collectAsStateWithLifecycle()
    LaunchedEffect(restoreFocus) {
        if (!restoreFocus) return@LaunchedEffect
        if (restore is MonoVodRestore.Hero) {
            // Wait for the Play button to be placed (one state, one timeout), then ask once.
            val state = context.host.heroState
            withTimeoutOrNull(RESTORE_GIVE_UP_MS) { snapshotFlow { state.playPlaced }.first { it } }
            withFrameNanos { }
            runCatching { state.play.requestFocus() }
        }
        onRestored()
    }
}

@Composable
private fun <T : Any> BrowseEffects(context: MonoBrowseContext<T>, level: MonoBrowseLevel, gridState: LazyGridState) {
    val model = context.model
    val pager = context.pager
    LaunchedEffect(gridState, pager) {
        snapshotFlow {
            visibleLoadedItems(gridState.layoutInfo.visibleItemsInfo.map { it.index }, pager.itemCount, pager::peek)
                .filter { model.providerPoster(it).isNullOrBlank() }
        }.distinctUntilChanged().collect { model.posterlessVisible(it) }
    }
    // A rating filter lasts one visit to the grid: it starts empty and ends with the grid. The visit
    // survives Details opened from the grid, not the hub (nothing to keep there).
    DisposableEffect(model) {
        model.beginRatingVisit()
        onDispose { if (model.nav.level.value is MonoBrowseLevel.Hub) model.setSessionRatingFilter(null) }
    }
    LaunchedEffect(level) {
        val grid = level as? MonoBrowseLevel.Grid
        if (grid == null) {
            model.showSort(null)
            model.setSessionRatingFilter(RatingFilterOption.ALL)
            model.refreshFavorites()
        } else {
            model.select(grid.key)
        }
    }
    // The old screens can leave History selected; Movies and Series here have no History list.
    LaunchedEffect(context.selectedKey) {
        if (context.selectedKey == LiveKey.History) model.select(LiveKey.All)
    }
}

@Composable
private fun <T : Any> MonoBrowseGrid(
    context: MonoBrowseContext<T>,
    grid: MonoBrowseLevel.Grid,
    gridState: LazyGridState,
    modifier: Modifier,
) {
    val model = context.model
    val selected by model.selected.collectAsStateWithLifecycle()
    // The focused title's trailer key, from the cache, after the usual focus rest.
    LaunchedEffect(selected) {
        val item = selected ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        model.noteTrailer(item)
    }
    MonoVodCategoryGridScreen(
        monoBrowse = context.host,
        ui = gridUi(context, grid, gridState, selected),
        cards = context.cards,
        actions = gridActions(context, grid),
        onEntryHook = context.onEntryHook,
        modifier = modifier,
    )
}

@Composable
private fun <T : Any> gridUi(
    context: MonoBrowseContext<T>,
    grid: MonoBrowseLevel.Grid,
    gridState: LazyGridState,
    selected: T?,
): MonoGridUi<T> {
    val model = context.model
    val settings: SettingsViewModel = koinViewModel()
    val chNavEnabled by settings.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by settings.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by settings.chNavDownSkip.collectAsStateWithLifecycle()
    val count by model.count.collectAsStateWithLifecycle()
    val searchQuery by model.searchQuery.collectAsStateWithLifecycle()
    val ratingFilter by model.ratingFilter.collectAsStateWithLifecycle()
    val metadataMode by model.metadataMode.collectAsStateWithLifecycle()
    val seasonCounts by model.seasonCounts.collectAsStateWithLifecycle()
    // A page of titles at a time, in one query.
    LaunchedEffect(context.pager.itemCount) { model.requestSeasonCounts(context.pager.itemSnapshotList.items.map(model::id)) }
    val restore by model.nav.restore.collectAsStateWithLifecycle()
    val sealed = context.selectedItem?.sealed == true
    val focused = selected ?: context.pager.itemSnapshotList.items.firstOrNull()
    return MonoGridUi(
        series = model.series,
        categoryLabel = categoryLabel(context, grid.key),
        count = if (sealed) null else count,
        sealed = sealed,
        searchQuery = searchQuery,
        ratingFilter = ratingFilter,
        hero = focused?.let { model.heroInfo(it, context.cards.poster(it), MonoHeaderTexts(metadataMode, currentMetadataLanguage(), seasonCounts)) },
        gridState = gridState,
        restoreCardId = (restore as? MonoVodRestore.Grid)?.cardId,
        hasAnyModal = context.dialogs.anyOpen,
        chNavEnabled = chNavEnabled,
        chNavUpSkip = upSkip,
        chNavDownSkip = downSkip,
        items = context.pager,
    )
}

@Composable
private fun <T : Any> categoryLabel(context: MonoBrowseContext<T>, key: LiveKey): String =
    if (key == LiveKey.Favorites) stringResource(R.string.browse_row_my_list)
    else context.selectedItem?.let { monoVodCategoryLabel(it, context.model.allLabelRes) }
        ?: stringResource(context.model.allLabelRes)

private fun <T : Any> gridActions(context: MonoBrowseContext<T>, grid: MonoBrowseLevel.Grid): MonoGridActions<T> {
    val model = context.model
    val dialogs = context.dialogs
    return MonoGridActions(
        onFocused = {
            model.focused(it)
            model.focusFacts(it)
        },
        onClick = { context.openDetails(it, "__grid__", model.id(it)) },
        onLongClick = dialogs::showMenu,
        onConsumedRestore = { model.nav.setRestore(null) },
        onOpenCategoryPicker = { dialogs.pickerOpen = true },
        onLongPressCategory = { dialogs.contextCategory = context.selectedItem },
        onOpenSearch = { dialogs.searchOpen = true },
        onOpenFilterSort = { dialogs.filterSortOpen = true },
        onUnlockSealed = { context.lockVm.open(model.mediaType, grid.key) },
        onResetRatingFilter = { model.setSessionRatingFilter(RatingFilterOption.ALL) },
        onClearSearch = { model.setSearchQuery("") },
        onBackToHub = { model.nav.close() },
    )
}

@Composable
private fun <T : Any> MonoBrowseHub(context: MonoBrowseContext<T>, toast: (Int) -> Unit, modifier: Modifier) {
    val model = context.model
    val slides by model.slides.collectAsStateWithLifecycle()
    val topRated by model.topRated.collectAsStateWithLifecycle()
    val recent by model.recent.collectAsStateWithLifecycle()
    val continueItems by model.continueItems.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val previews by model.categoryPreviews.collectAsStateWithLifecycle()
    val artwork by model.artwork.collectAsStateWithLifecycle()
    val facts by model.facts.collectAsStateWithLifecycle()
    val metadataMode by model.metadataMode.collectAsStateWithLifecycle()
    val trailerKeys by model.trailerKeys.collectAsStateWithLifecycle()
    val seasonCounts by model.seasonCounts.collectAsStateWithLifecycle()
    val texts = MonoHeaderTexts(metadataMode, currentMetadataLanguage(), seasonCounts)
    val content = HashMap<Long, HeroContent>()
    for (item in slides + continueItems + favorites + topRated + recent + previews.values.flatten()) {
        content[model.id(item)] = model.hubContent(item, artwork[model.id(item)], facts[model.id(item)], texts)
    }
    LaunchedEffect(content.keys.toSet()) { model.requestSeasonCounts(content.keys.toList()) }
    val heroSlides = slides.mapNotNull { item -> content[model.id(item)]?.let { item to it } }
    LaunchedEffect(slides) { slides.forEach(model::requestFacts) }
    LaunchedEffect(heroSlides.size) {
        val first = heroSlides.firstOrNull()?.first ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        model.noteTrailer(first)
    }
    MonoVodHubScreen(
        monoBrowse = context.host,
        ui = hubUi(context, heroSlides, slides.map { trailerKeys[model.id(it)] }),
        cards = context.cards,
        actions = hubActions(context, toast) { item -> content[model.id(item)] },
        onEntryHook = context.onEntryHook,
        modifier = modifier,
    )
}

@Composable
private fun <T : Any> hubUi(
    context: MonoBrowseContext<T>,
    heroSlides: List<Pair<T, HeroContent>>,
    trailerKeys: List<String?>,
): MonoHubUi<T> {
    val model = context.model
    val topRated by model.topRated.collectAsStateWithLifecycle()
    val recent by model.recent.collectAsStateWithLifecycle()
    val continueItems by model.continueItems.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val continueCards by model.continueCards.collectAsStateWithLifecycle()
    val allCount by model.allCount.collectAsStateWithLifecycle()
    val counts by model.categoryCounts.collectAsStateWithLifecycle()
    val previews by model.categoryPreviews.collectAsStateWithLifecycle()
    val restore by model.nav.restore.collectAsStateWithLifecycle()
    val target = restore as? MonoVodRestore.Hub
    return MonoHubUi(
        allLabelRes = model.allLabelRes,
        allCount = allCount,
        heroSlides = heroSlides,
        heroTrailerKeys = trailerKeys,
        trailerAllowed = context.host.trailerAllowed && !context.dialogs.anyOpen,
        continueItems = continueItems,
        favoriteItems = favorites,
        topRatedItems = topRated,
        recentItems = recent,
        railItems = context.railItems,
        categoryCounts = counts,
        categoryPreviews = previews,
        continueCards = continueCards,
        restoreRowKey = target?.rowKey,
        restoreCardKey = target?.cardKey,
    )
}

private fun <T : Any> hubActions(context: MonoBrowseContext<T>, toast: (Int) -> Unit, contentOf: (T) -> HeroContent?): MonoHubActions<T> {
    val model = context.model
    return MonoHubActions(
        toHeroContent = { contentOf(it) ?: HeroContent(title = model.name(it), backdrop = null) },
        onItemFocused = {
            model.focused(it)
            model.focusFacts(it)
        },
        onPlayHero = {
            model.nav.setRestore(MonoVodRestore.Hero)
            model.open(it)
        },
        onOpenDetails = context::openDetails,
        onContinue = { context.resume(it, toast) },
        onLongPressItem = context.dialogs::showMenu,
        onRequestCategoryPreview = model::requestCategoryPreview,
        onOpenCategoryPicker = { rowKey, cardKey ->
            model.nav.setRestore(MonoVodRestore.Hub(rowKey, cardKey))
            context.dialogs.pickerOpen = true
        },
        onOpenGrid = context::openGrid,
        onConsumedReturnTarget = { model.nav.setRestore(null) },
    )
}
