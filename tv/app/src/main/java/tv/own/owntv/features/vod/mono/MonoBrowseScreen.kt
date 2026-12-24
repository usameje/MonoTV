package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.collectRowsOf
import tv.own.owntv.R
import tv.own.owntv.features.vod.mono.VodPerf.vodKeyTimes
import tv.own.owntv.ui.components.mono.FirstScreenGatePage
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.RESTORE_GIVE_UP_MS
import tv.own.owntv.ui.components.ToastKind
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
        VodPerf.detailsAsked(model.id(item))
        model.nav.setRestore(detailsRestore(rowKey, inGrid, model.id(item), cardKey, indexInGrid(item)))
        model.open(item)
    }

    /** Where [item] is in the grid's whole list, not only in the loaded part. */
    private fun indexInGrid(item: T): Int = pager.itemSnapshotList.run {
        placeholdersBefore + items.indexOfFirst { model.id(it) == model.id(item) }.coerceAtLeast(0)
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
            // Back returns to the chip that opened the picker: most categories have none of their own.
            openGrid(item.key, HUB_ROW_CATEGORIES, CARD_ALL_CATEGORIES)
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
    remember(model) { VodPerf.pageEntered(model.series, back = model.nav.restore.value != null) }
    val railItems by model.railItems.collectAsStateWithLifecycle()
    val selectedKey by model.selectedKey.collectAsStateWithLifecycle()
    val level by model.nav.level.collectAsStateWithLifecycle()
    val toast = rememberInAppToast()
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
    val gridState = rememberBrowseGridState(model, selectedKey, (level as? MonoBrowseLevel.Grid)?.visit)

    RestoreHeroFocus(context, restoreFocus, onRestored)
    BrowseEffects(context, level, gridState)
    when (val current = level) {
        is MonoBrowseLevel.Grid -> MonoBrowseGrid(context, current, gridState, modifier.vodKeyTimes())
        MonoBrowseLevel.Hub -> {
            val resources = LocalContext.current.resources
            MonoBrowseHub(context, { toast.show(resources.getString(it), kind = ToastKind.ERROR) }, modifier.vodKeyTimes())
        }
    }
    MonoBrowseOverlays(context, toast)
    model.Extras()
}

@Composable
private fun <T : Any> monoCardTraits(model: MonoVodModel<T>): MonoCardTraits<T> {
    val cachedPosters = model.cachedPosters.collectAsStateWithLifecycle()
    val artwork = model.artwork.collectAsStateWithLifecycle()
    val marks = model.marks.collectAsStateWithLifecycle()
    // Kept, with the maps read inside: a picture that arrives redraws its own card, not every card.
    return remember(model, cachedPosters, artwork, marks) {
        fun images(item: T) = monoCardImages(
            model.providerPoster(item),
            artwork.value[model.id(item)]?.posterUrl ?: cachedPosters.value[model.id(item)],
        )
        MonoCardTraits(
            id = model::id,
            title = model::title,
            poster = { images(it).first },
            year = { model.year(it)?.toString() },
            rating = model::rating,
            posterFallback = { images(it).second },
            providerBackdrop = model::providerBackdrop,
            art = { artwork.value[model.id(it)] },
            requestArtwork = model::requestFacts,
            mark = { marks.value[model.id(it)] },
        )
    }
}

@Composable
private fun rememberBrowseGridState(model: MonoVodModel<*>, selectedKey: LiveKey, visit: Int?): LazyGridState {
    val settings = koinInject<MonoBrowseSettings>()
    val remembersMovies by settings.rememberLastMovies.collectAsStateWithLifecycle()
    val remembersSeries by settings.rememberLastSeries.collectAsStateWithLifecycle()
    // Back from Details the grid starts at the card left: started at the top, it would read the first titles
    // and drop the ones around that card from memory.
    val start = remember(visit) { (model.nav.restore.value as? MonoVodRestore.Grid)?.index ?: 0 }
    // One for each visit, so that a newly chosen category never opens at the last one's place.
    val shared = rememberSaveable(visit, saver = LazyGridState.Saver) { LazyGridState(firstVisibleItemIndex = start) }
    val perCategory = remember { mutableStateMapOf<LiveKey, LazyGridState>() }
    val remembers = if (model.series) remembersSeries else remembersMovies
    return if (remembers) perCategory.getOrPut(selectedKey) { LazyGridState(firstVisibleItemIndex = if (perCategory.isEmpty()) start else 0) } else shared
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
        // Every visible title and two rows after them: their cached TMDB posters are read (cache only).
        snapshotFlow {
            val shown = gridState.layoutInfo.visibleItemsInfo
            val firstRowTop = shown.firstOrNull()?.offset?.y
            val columns = shown.count { it.offset.y == firstRowTop }
            visibleLoadedItems(indicesWithRowsAfter(shown.map { it.index }, columns), pager.itemCount, pager::peek)
        }.distinctUntilChanged().collect { model.postersWanted(it) }
    }
    // A rating filter lasts one visit to the grid: it starts empty and ends with the grid. The visit
    // survives Details opened from the grid, not the hub (nothing to keep there).
    DisposableEffect(model) {
        onDispose { if (model.nav.level.value is MonoBrowseLevel.Hub) model.setSessionRatingFilter(null) }
    }
    LaunchedEffect(level) {
        HeldKey.reset()
        val grid = level as? MonoBrowseLevel.Grid
        if (grid == null) {
            model.showSort(null)
            model.setSessionRatingFilter(RatingFilterOption.ALL)
            model.refreshFavorites()
        } else {
            VodPerf.gridAsked(grid.key)
            model.select(grid.key)
        }
    }
    // An earlier version can have left History selected; Movies and Series here have no History list.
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
    // The focused title's trailer key, from the cache, after the usual focus rest. The focused title is
    // never read here: a focus step must not rebuild the page and its cards.
    LaunchedEffect(model) {
        model.selected.collectLatest { item ->
            if (item == null) return@collectLatest
            delay(MonoBrowseMetrics.HeroDebounceMs)
            model.noteTrailer(item)
        }
    }
    GridLoads(context, grid)
    MonoVodCategoryGridScreen(
        monoBrowse = context.host,
        ui = gridUi(context, grid, gridState),
        hero = { gridHero(context) },
        cards = context.cards,
        actions = gridActions(context, grid),
        onEntryHook = context.onEntryHook,
        modifier = modifier,
    )
}

/** What follows the loaded titles; apart, so that a loaded page of titles redraws nothing here. */
@Composable
private fun <T : Any> GridLoads(context: MonoBrowseContext<T>, grid: MonoBrowseLevel.Grid) {
    val pager = context.pager
    LaunchedEffect(grid.key, pager.itemCount > 0) { if (pager.itemCount > 0) VodPerf.gridShown(grid.key, pager.itemCount) }
    LaunchedEffect(pager) {
        snapshotFlow { pager.loadState.run { refresh is LoadState.Loading || append is LoadState.Loading || prepend is LoadState.Loading } }
            .distinctUntilChanged().collect { VodPerf.gridReads(it, pager.itemCount) }
    }
    // A page of titles at a time, in one query.
    LaunchedEffect(pager.itemCount) { context.model.requestSeasonCounts(pager.itemSnapshotList.items.map(context.model::id)) }
}

/** The focused title's header (the first title's before any had focus). Only the hero reads it. */
@Composable
private fun <T : Any> gridHero(context: MonoBrowseContext<T>): MonoVodHeroInfo? {
    val model = context.model
    val selected by model.selected.collectAsStateWithLifecycle()
    val item = selected ?: context.pager.itemSnapshotList.items.firstOrNull() ?: return null
    val texts = headerTexts(model, item)
    return VodPerf.hero { model.heroInfo(item, context.cards.poster(item), texts) }
}

@Composable
private fun <T : Any> headerTexts(model: MonoVodModel<T>, item: T): MonoHeaderTexts {
    val mode by model.metadataMode.collectAsStateWithLifecycle()
    val counts = model.seasonCounts.collectAsStateWithLifecycle()
    val seasons by remember(counts, model.id(item)) { derivedStateOf { counts.value[model.id(item)] } }
    val ratings = model.imdbRatings.collectAsStateWithLifecycle()
    val imdb by remember(ratings, model.id(item)) { derivedStateOf { ratings.value[model.id(item)] } }
    return MonoHeaderTexts(mode, currentMetadataLanguage(), seasons, imdb)
}

@Composable
private fun <T : Any> gridUi(
    context: MonoBrowseContext<T>,
    grid: MonoBrowseLevel.Grid,
    gridState: LazyGridState,
): MonoGridUi<T> {
    val model = context.model
    val settings = koinInject<MonoBrowseSettings>()
    val chNavEnabled by settings.chNavEnabled.collectAsStateWithLifecycle()
    val upSkip by settings.chNavUpSkip.collectAsStateWithLifecycle()
    val downSkip by settings.chNavDownSkip.collectAsStateWithLifecycle()
    val count by model.count.collectAsStateWithLifecycle()
    val searchQuery by model.searchQuery.collectAsStateWithLifecycle()
    val ratingFilter by model.ratingFilter.collectAsStateWithLifecycle()
    val restore by model.nav.restore.collectAsStateWithLifecycle()
    val sealed = context.selectedItem?.sealed == true
    return MonoGridUi(
        series = model.series,
        myList = grid.key == LiveKey.Favorites,
        categoryLabel = categoryLabel(context, grid.key),
        count = if (sealed) null else count,
        sealed = sealed,
        searchQuery = searchQuery,
        ratingFilter = ratingFilter,
        gridState = gridState,
        restore = restore as? MonoVodRestore.Grid,
        hasAnyModal = context.dialogs.anyOpen,
        chNavEnabled = chNavEnabled,
        chNavUpSkip = upSkip,
        chNavDownSkip = downSkip,
        items = context.pager,
    )
}

@Composable
private fun <T : Any> categoryLabel(context: MonoBrowseContext<T>, key: LiveKey): CategoryLabel =
    if (key == LiveKey.Favorites) CategoryLabel(stringResource(R.string.browse_row_my_list))
    else context.selectedItem?.let { monoVodCategory(it, context.model.allLabelRes) }
        ?: CategoryLabel(stringResource(context.model.allLabelRes))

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
        // A built-in list has nothing to change, so holding it opens nothing.
        onLongPressCategory = { dialogs.contextCategory = context.selectedItem?.takeIf { it.canBeManaged } },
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
    val tmdbRows by model.tmdbRows.collectAsStateWithLifecycle()
    val continueItems by model.continueItems.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val trailerKeys by model.trailerKeys.collectAsStateWithLifecycle()
    val readyScope by model.readyScope.collectAsStateWithLifecycle()
    val hubReady = readyScope == HubScope.of(context.host.activeProfileId, context.host.activePlaylistId)
    val factsSettled by model.factsSettled.collectAsStateWithLifecycle()
    LaunchedEffect(slides.isNotEmpty()) { if (slides.isNotEmpty()) VodPerf.page(model.series, "slides", slides.size) }
    LaunchedEffect(topRated.isNotEmpty()) { if (topRated.isNotEmpty()) VodPerf.page(model.series, "highlights", topRated.size) }
    LaunchedEffect(slides, continueItems, favorites, topRated, recent, tmdbRows) {
        model.requestSeasonCounts((slides + continueItems + favorites + topRated + recent + tmdbRows.flatMap { it.items }).map(model::id).distinct())
    }
    LaunchedEffect(slides, hubReady) { slides.forEach(model::requestFacts) }
    LaunchedEffect(slides.size) {
        val first = slides.firstOrNull() ?: return@LaunchedEffect
        delay(MonoBrowseMetrics.HeroDebounceMs)
        model.noteTrailer(first)
    }
    val firstSlide = slides.firstOrNull()
    val firstSlideSettled = firstSlide == null || model.id(firstSlide) in factsSettled
    MonoVodHubScreen(
        monoBrowse = context.host,
        ui = hubUi(context, slides, slides.map { trailerKeys[model.id(it)] }),
        cards = context.cards,
        actions = hubActions(context, toast),
        gateMemory = model.gateMemory,
        dataReady = hubReady && firstSlideSettled,
        gatePage = if (model.series) FirstScreenGatePage.SERIES else FirstScreenGatePage.MOVIES,
        onEntryHook = context.onEntryHook,
        modifier = modifier,
    )
}

/** One title's hub hero text. It follows that title's own artwork and facts, and only the titles shown in the hero ask for it. */
@Composable
private fun <T : Any> hubHeroContent(model: MonoVodModel<T>, item: T): HeroContent {
    val id = model.id(item)
    val artwork = model.artwork.collectAsStateWithLifecycle()
    val known = model.facts.collectAsStateWithLifecycle()
    val art by remember(artwork, id) { derivedStateOf { artwork.value[id] } }
    val facts by remember(known, id) { derivedStateOf { known.value[id] } }
    val texts = headerTexts(model, item)
    return VodPerf.hero { model.hubContent(item, art, facts, texts) }
}

@Composable
private fun <T : Any> hubUi(
    context: MonoBrowseContext<T>,
    heroSlides: List<T>,
    trailerKeys: List<String?>,
): MonoHubUi<T> {
    val model = context.model
    val topRated by model.topRated.collectAsStateWithLifecycle()
    val recent by model.recent.collectAsStateWithLifecycle()
    val tmdbRows by model.tmdbRows.collectAsStateWithLifecycle()
    val continueItems by model.continueItems.collectAsStateWithLifecycle()
    val favorites by model.favorites.collectAsStateWithLifecycle()
    val continueCards by model.continueCards.collectAsStateWithLifecycle()
    val allCount by model.allCount.collectAsStateWithLifecycle()
    val counts by model.categoryCounts.collectAsStateWithLifecycle()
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
        tmdbRows = tmdbRows,
        railItems = context.railItems,
        categoryCounts = counts,
        continueCards = continueCards,
        hasAnyModal = context.dialogs.anyOpen,
        restoreRowKey = target?.rowKey,
        restoreCardKey = target?.cardKey,
    )
}

private fun <T : Any> hubActions(context: MonoBrowseContext<T>, toast: (Int) -> Unit): MonoHubActions<T> {
    val model = context.model
    return MonoHubActions(
        heroContent = { hubHeroContent(model, it) },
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
        onLongPressContinue = context.dialogs::showContinueMenu,
        onOpenCategoryPicker = { rowKey, cardKey ->
            model.nav.setRestore(MonoVodRestore.Hub(rowKey, cardKey))
            context.dialogs.pickerOpen = true
        },
        onOpenGrid = context::openGrid,
        onConsumedReturnTarget = { model.nav.setRestore(null) },
    )
}
