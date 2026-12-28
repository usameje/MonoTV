package tv.own.owntv.features.home.foryou

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.features.home.HomeUiState
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.shell.mono.BarAwayEffect
import tv.own.owntv.features.shell.mono.MonoHomeHost
import tv.own.owntv.ui.components.mono.BackdropHero
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.HeroSkeleton
import tv.own.owntv.ui.components.mono.LocalHeroLayout
import tv.own.owntv.ui.components.mono.LocalHeroMode
import tv.own.owntv.ui.components.mono.FirstScreenGate
import tv.own.owntv.ui.components.mono.FirstScreenGatePage
import tv.own.owntv.ui.components.mono.LocalFirstScreenGate
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.components.mono.SEE_ALL_FOCUS_KEY
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.rememberInAppToast
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.rememberUpdatedState

private const val PANEL_REST_MS = 300L

private data class FocusedCardTarget(
    val rowId: ForYouRowId,
    val cardKey: Any,
    val resolveTarget: ForYouResolveTarget?,
)

@Composable
internal fun ForYouScreen(
    homeVm: HomeViewModel,
    monoHome: MonoHomeHost,
    trailerAllowed: Boolean = true,
    onPlayMovie: (movieId: Long, positionMs: Long) -> Unit,
    onPlayChannel: (channelId: Long, zapChannels: List<ChannelEntity>) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onSeeAllMovies: () -> Unit,
    onSeeAllSeries: () -> Unit,
    onSeeAllLive: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val forYouVm = koinViewModel<ForYouViewModel>()
    val homeState by homeVm.uiState.collectAsStateWithLifecycle()
    val newMoviesState by forYouVm.newMovies.collectAsStateWithLifecycle()
    val newSeriesState by forYouVm.newSeries.collectAsStateWithLifecycle()
    val cachedArtwork by forYouVm.cachedArtwork.collectAsStateWithLifecycle()
    val cachedPosters by forYouVm.cachedPosters.collectAsStateWithLifecycle()
    val continueArtKeys by forYouVm.continueArtKeys.collectAsStateWithLifecycle()
    val panelMeta by forYouVm.panelMeta.collectAsStateWithLifecycle()
    val fallbackGuide by forYouVm.fallbackGuide.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var heroEntered by remember { mutableStateOf(false) }
    // The entry hook's way in: focus the hero's Play (expanding it). The top-bar Down key goes
    // straight here, so the first Down from the bar lands on Play and expands the hero. The initial
    // launch does NOT call it: the shell leaves focus on the top bar and the hero starts compact.
    val heroEntry: () -> Boolean = {
        heroEntered = true
        forYouVm.lastFocus = ForYouFocusTarget.Hero
        runCatching { monoHome.heroState.play.requestFocus() }.getOrDefault(false)
    }

    val homeLoadedForScope = !homeState.isLoading &&
        homeState.loadedProfileId == monoHome.activeProfileId &&
        (homeState.loadedPlaylistId == null || homeState.loadedPlaylistId == monoHome.activePlaylistId)
    LaunchedEffect(monoHome.activeProfileId, monoHome.activePlaylistId) {
        forYouVm.refresh(monoHome.activeProfileId, monoHome.activePlaylistId)
    }
    val continueItems = remember(homeState.config, homeState.continueMovies, homeState.continueSeries) {
        mergeContinueItems(homeState.config, homeState.continueMovies, homeState.continueSeries)
    }
    LaunchedEffect(homeLoadedForScope, monoHome.activeProfileId, monoHome.activePlaylistId, continueItems) {
        if (homeLoadedForScope) forYouVm.loadContinueCachedArtwork(continueItems)
    }
    LaunchedEffect(homeState.favoriteLive, homeState.favoriteGuide) {
        if (homeState.favoriteLive.isNotEmpty() && homeState.favoriteGuide.programmes.isEmpty()) {
            forYouVm.ensureFavoriteGuide(homeState.favoriteLive)
        }
    }

    val trendingEnabled = heroTrendingEnabled(homeState.config)
    val slides = remember(homeState.trendingItems, trendingEnabled, newMoviesState.items, cachedArtwork) {
        buildHeroSlides(homeState.trendingItems, trendingEnabled, newMoviesState.items, cachedArtwork)
    }
    val visibleRows = remember(
        homeState.config, continueItems, newMoviesState.items,
        newSeriesState.items, homeState.trendingItems, homeState.favoriteLive,
    ) {
        visibleForYouRows(
            homeState.config, continueItems, newMoviesState.items,
            newSeriesState.items, homeState.trendingItems, homeState.favoriteLive,
        )
    }

    val toast = rememberInAppToast()
    val resources = LocalContext.current.resources
    val openSeries by rememberUpdatedState(onOpenSeries)
    val host by rememberUpdatedState(monoHome)
    val continueWatching = remember { ForYouContinue({ host }, { openSeries(it) }, { toast.show(resources.getString(it), kind = ToastKind.ERROR) }) }
    continueWatching.rowFocus.OnRowGone(continueItems.isEmpty()) {
        if (slides.isNotEmpty()) heroEntry() else runCatching { monoHome.heroState.firstRow.requestFocus() }
    }

    var focusedCard by remember { mutableStateOf<FocusedCardTarget?>(null) }
    PanelRestEffect(focusedCard, forYouVm, monoHome, homeState.trendingExtras, cachedArtwork, panelMeta)

    var activeSlideIndex by remember { mutableIntStateOf(0) }
    val activeTrending = (slides.getOrNull(activeSlideIndex) as? HeroSlide.Trending)?.item
    val firstSlideTarget = remember(slides) {
        when (val first = slides.firstOrNull()) {
            is HeroSlide.Trending -> ForYouResolveTarget.Trending(first.item)
            is HeroSlide.FallbackMovie -> ForYouResolveTarget.Movie(first.movie)
            else -> null
        }
    }
    LaunchedEffect(homeLoadedForScope, monoHome.activeProfileId, monoHome.activePlaylistId, firstSlideTarget) {
        if (homeLoadedForScope) firstSlideTarget?.let(forYouVm::resolveHeroSlide)
    }
    LaunchedEffect(activeTrending?.stableKey) {
        if (activeTrending != null) {
            val idx = homeState.trendingItems.indexOfFirst { it.stableKey == activeTrending.stableKey }
            if (idx >= 0) homeVm.navigateTrending(idx)
        }
    }

    val heroListState = rememberLazyListState()
    val rowListStates = remember { ForYouRowId.entries.associateWith { LazyListState() } }
    val rowCardRequesters = remember { ForYouRowId.entries.associateWith { FocusRequester() } }
    val emptyActionFocus = remember { FocusRequester() }

    val initialLoading = !homeLoadedForScope || newMoviesState.loading || newSeriesState.loading
    val continueKeys = remember(continueItems) { continueItems.map { it.stableKey } }
    val continueArtReady = continueKeys.isEmpty() || continueArtKeys == continueKeys
    val heroDetailsReady = firstSlideTarget?.let { !needsFullPanelMetadata(panelMeta, it.metaKey) } ?: true
    val pageReady = !initialLoading && continueArtReady && heroDetailsReady
    val isEmpty = !initialLoading && slides.isEmpty() && visibleRows.isEmpty()

    // Back from Details or the player to a card: HeroPage scrolls its row in, the card takes focus when placed.
    val restoreCard = (forYouVm.lastFocus as? ForYouFocusTarget.Card)?.takeIf { restoreFocus && !initialLoading }
    val rowRestore = restoreCard?.let { target ->
        RowRestore(
            rowKey = target.rowId.name,
            rowIndex = visibleRows.indexOf(target.rowId),
            cardKey = target.cardKey,
            onRestored = onRestored,
            onGiveUp = {
                if (slides.isNotEmpty()) heroEntry() else runCatching { monoHome.heroState.firstRow.requestFocus() }
                onRestored()
            },
        )
    }

    FirstScreenGate(
        contentReady = !initialLoading,
        dataReady = pageReady,
        memory = forYouVm.firstScreenGate,
        scopeKey = monoHome.activeProfileId to monoHome.activePlaylistId,
        pageKey = FirstScreenGatePage.FOR_YOU,
        skeleton = { ForYouLoadingView(Modifier) },
        modifier = modifier,
    ) {
        ForYouFocusEffects(
            monoHome = monoHome,
            forYouVm = forYouVm,
            slides = slides,
            visibleRows = visibleRows,
            isEmpty = isEmpty,
            initialLoading = initialLoading,
            restoreFocus = restoreFocus,
            emptyActionFocus = emptyActionFocus,
            heroEntry = heroEntry,
            heroEntered = heroEntered,
            onRestored = onRestored,
            onEntryHook = onEntryHook,
        )
        when {
            initialLoading && slides.isEmpty() && visibleRows.isEmpty() -> ForYouLoadingView(Modifier)
            isEmpty -> ForYouEmptyView(emptyActionFocus, onSeeAllLive, Modifier)
            else -> {
                val guide = if (homeState.favoriteGuide.channels.isNotEmpty()) homeState.favoriteGuide else fallbackGuide
                ForYouPopulatedView(
                    monoHome = monoHome,
                    homeVm = homeVm,
                    forYouVm = forYouVm,
                    homeState = homeState,
                    trailerAllowed = trailerAllowed,
                    slides = slides,
                    activeSlideIndex = activeSlideIndex,
                    onSlideChanged = { activeSlideIndex = it },
                    visibleRows = visibleRows,
                    continueItems = continueItems,
                    newMovies = newMoviesState.items,
                    newSeries = newSeriesState.items,
                    guide = guide,
                    cachedArtwork = cachedArtwork,
                    cachedPosters = cachedPosters,
                    panelMeta = panelMeta,
                    heroListState = heroListState,
                    rowListStates = rowListStates,
                    rowCardRequesters = rowCardRequesters,
                    restore = rowRestore,
                    scope = scope,
                    onPlayMovie = onPlayMovie,
                    continueWatching = continueWatching,
                    onPlayChannel = onPlayChannel,
                    onOpenMovie = onOpenMovie,
                    onOpenSeries = onOpenSeries,
                    onSeeAllMovies = onSeeAllMovies,
                    onSeeAllSeries = onSeeAllSeries,
                    onSeeAllLive = onSeeAllLive,
                    onChildFocused = onChildFocused,
                    onFocusedCardChanged = { focusedCard = it },
                    modifier = Modifier,
                )
            }
        }
    }
    continueWatching.Panel()
}

@Composable
private fun PanelRestEffect(
    focusedCard: FocusedCardTarget?,
    forYouVm: ForYouViewModel,
    monoHome: MonoHomeHost,
    trendingExtras: Map<String, tv.own.owntv.features.home.TrendingExtras>,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
) {
    LaunchedEffect(focusedCard) {
        val target = focusedCard?.resolveTarget ?: return@LaunchedEffect
        delay(PANEL_REST_MS)
        forYouVm.onCardRested(target)
    }
    val activeHeroCard = focusedCard?.let { card ->
        when (val rt = card.resolveTarget) {
            is ForYouResolveTarget.Movie -> movieHeroContent(rt.movie, cachedArtwork, panelMeta)
            is ForYouResolveTarget.Series -> seriesHeroContent(rt.series, cachedArtwork, panelMeta)
            is ForYouResolveTarget.Continue -> continueHeroContent(rt.item, cachedArtwork, panelMeta)
            is ForYouResolveTarget.Trending -> trendingHeroContent(
                rt.item, trendingExtras[rt.item.stableKey], cachedArtwork, panelMeta,
            )
            null -> null
        }
    }
    LaunchedEffect(activeHeroCard) {
        if (activeHeroCard != null) monoHome.heroState.onCardFocused(activeHeroCard)
    }
}

@Composable
private fun ForYouFocusEffects(
    monoHome: MonoHomeHost,
    forYouVm: ForYouViewModel,
    slides: List<HeroSlide>,
    visibleRows: List<ForYouRowId>,
    isEmpty: Boolean,
    initialLoading: Boolean,
    restoreFocus: Boolean,
    emptyActionFocus: FocusRequester,
    heroEntry: () -> Boolean,
    heroEntered: Boolean,
    onRestored: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
) {
    val gate = LocalFirstScreenGate.current
    DisposableEffect(Unit) { onDispose { onEntryHook(null) } }
    // The hook the shell's top-tab Down key calls. On the initial launch focus rests on the top
    // bar and the hero stays compact; a Down from the bar lands on Play and expands it.
    LaunchedEffect(slides.isNotEmpty(), visibleRows.isNotEmpty(), isEmpty, gate) {
        onEntryHook {
            if (gate?.isCovered == true) return@onEntryHook false
            when {
                slides.isNotEmpty() -> heroEntry()
                visibleRows.isNotEmpty() -> runCatching { monoHome.heroState.firstRow.requestFocus(FocusDirection.Down) }.getOrDefault(false)
                isEmpty -> runCatching { emptyActionFocus.requestFocus() }.getOrDefault(false)
                else -> false
            }
        }
    }
    LaunchedEffect(restoreFocus, visibleRows, slides, heroEntered) {
        if (!restoreFocus || initialLoading) return@LaunchedEffect
        val target = forYouVm.lastFocus
        when {
            // A card: the page's RowRestore brings it back and ends the restore.
            target is ForYouFocusTarget.Card -> return@LaunchedEffect
            slides.isNotEmpty() && heroEntered -> {
                // Returning to the hero after Details or the player: it was expanded, keep it.
                withFrameNanos { }
                runCatching { monoHome.heroState.play.requestFocus() }
            }
            visibleRows.isNotEmpty() -> {
                withFrameNanos { }
                runCatching { monoHome.heroState.firstRow.requestFocus() }
            }
        }
        onRestored()
    }
}

@Composable
private fun ForYouLoadingView(modifier: Modifier) {
    Box(modifier.fillMaxSize()) {
        HeroSkeleton()
    }
}

@Composable
private fun ForYouEmptyView(
    emptyActionFocus: FocusRequester,
    onGoToLiveTv: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier.fillMaxSize()) {
        EmptyState(
            title = stringResource(R.string.home_empty_library_title),
            message = stringResource(R.string.home_empty_library_message),
            actionLabel = stringResource(R.string.home_go_to_live_tv),
            onAction = onGoToLiveTv,
            buttonModifier = Modifier.focusRequester(emptyActionFocus),
            modifier = Modifier.align(Alignment.Center),
        )
    }
}

@Composable
private fun ForYouPopulatedView(
    monoHome: MonoHomeHost,
    homeVm: HomeViewModel,
    forYouVm: ForYouViewModel,
    homeState: HomeUiState,
    trailerAllowed: Boolean,
    slides: List<HeroSlide>,
    activeSlideIndex: Int,
    onSlideChanged: (Int) -> Unit,
    visibleRows: List<ForYouRowId>,
    continueItems: List<LauncherContinuationItem>,
    newMovies: List<MovieEntity>,
    newSeries: List<SeriesEntity>,
    guide: GuideSliceState,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    heroListState: LazyListState,
    rowListStates: Map<ForYouRowId, LazyListState>,
    rowCardRequesters: Map<ForYouRowId, FocusRequester>,
    restore: RowRestore?,
    scope: CoroutineScope,
    onPlayMovie: (Long, Long) -> Unit,
    continueWatching: ForYouContinue,
    onPlayChannel: (Long, List<ChannelEntity>) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onSeeAllMovies: () -> Unit,
    onSeeAllSeries: () -> Unit,
    onSeeAllLive: () -> Unit,
    onChildFocused: () -> Unit,
    onFocusedCardChanged: (FocusedCardTarget) -> Unit,
    modifier: Modifier,
) {
    val slideContents = slides.map { slideHeroContent(it, homeState.trendingExtras, cachedArtwork, panelMeta) }
    val rememberedCard = forYouVm.lastFocus as? ForYouFocusTarget.Card
    BarAwayEffect(monoHome.barFade) { monoHome.heroState.browsing }
    HeroPage(
        state = monoHome.heroState,
        listState = heroListState,
        rowAreaKey = visibleRows.firstOrNull()?.name,
        restore = restore,
        onBackFromRows = monoHome.onFocusBar,
        hintHidden = continueWatching.panelOpen,
        modifier = modifier,
        hero = { heroMod ->
            val trailerKeys = slides.map { slide ->
                when (slide) {
                    is HeroSlide.Trending -> slide.item.snapshot.trailerKey
                    is HeroSlide.FallbackMovie -> panelMeta[movieMetaKey(slide.movie.id)]?.trailerKey
                }
            }
            ForYouHero(
                monoHome = monoHome,
                homeVm = homeVm,
                forYouVm = forYouVm,
                trailerAllowed = trailerAllowed,
                slides = slides,
                slideContents = slideContents,
                trailerKeys = trailerKeys,
                activeSlideIndex = activeSlideIndex,
                onSlideChanged = onSlideChanged,
                scope = scope,
                onPlayMovie = onPlayMovie,
                onOpenMovie = onOpenMovie,
                onOpenSeries = onOpenSeries,
                modifier = heroMod,
            )
        },
    ) {
        visibleRows.forEach { rowId ->
            row(rowId.name) {
                val initialKey = rememberedCard?.takeIf { it.rowId == rowId }?.cardKey
                val requester = rowCardRequesters.getValue(rowId)
                val rListState = rowListStates.getValue(rowId)
                val onRowFocus: (Any, HeroContent, ForYouResolveTarget?) -> Unit = { key, heroContent, target ->
                    onChildFocused()
                    forYouVm.lastFocus = ForYouFocusTarget.Card(rowId, key)
                    onFocusedCardChanged(FocusedCardTarget(rowId, key, target))
                    monoHome.heroState.onCardFocused(heroContent)
                }
                val onSeeAllFocus: (Any) -> Unit = { key ->
                    if (key == SEE_ALL_FOCUS_KEY) {
                        onChildFocused()
                        forYouVm.lastFocus = ForYouFocusTarget.Card(rowId, key)
                    }
                }
                ForYouRowContent(
                    rowId, continueItems, newMovies, newSeries, homeState.trendingItems,
                    homeState.trendingExtras, homeState.favoriteLive, guide,
                    cachedArtwork, cachedPosters, panelMeta, rListState, initialKey, requester, onSeeAllFocus,
                    onRowFocus, continueWatching, onPlayChannel, onOpenMovie, onOpenSeries,
                    onSeeAllMovies, onSeeAllSeries, onSeeAllLive,
                )
            }
        }
    }
}

@Composable
private fun ForYouHero(
    monoHome: MonoHomeHost,
    homeVm: HomeViewModel,
    forYouVm: ForYouViewModel,
    trailerAllowed: Boolean,
    slides: List<HeroSlide>,
    slideContents: List<HeroContent>,
    trailerKeys: List<String?>,
    activeSlideIndex: Int,
    onSlideChanged: (Int) -> Unit,
    scope: CoroutineScope,
    onPlayMovie: (Long, Long) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    modifier: Modifier,
) {
    if (slideContents.isNotEmpty()) {
        HeroCarousel(
            slides = slideContents,
            state = monoHome.heroState,
            playLabel = stringResource(R.string.hero_watch_now),
            onPlay = { shown ->
                val slide = slides.getOrNull(slideContents.indexOf(shown))
                    ?: slides.getOrNull(activeSlideIndex) ?: return@HeroCarousel
                forYouVm.lastFocus = ForYouFocusTarget.Hero
                scope.launch {
                    when (slide) {
                        is HeroSlide.Trending -> when (val current = homeVm.revalidateTrendingItem(slide.item)) {
                            is TrendingHomeItem.Movie -> onPlayMovie(current.movie.id, forYouVm.savedMoviePositionMs(current.movie.id))
                            is TrendingHomeItem.Series -> onOpenSeries(current.series)
                            null -> Unit
                        }
                        is HeroSlide.FallbackMovie -> onPlayMovie(slide.movie.id, forYouVm.savedMoviePositionMs(slide.movie.id))
                    }
                }
            },
            detailsLabel = stringResource(R.string.details_more_details),
            onDetails = { shown ->
                val slide = slides.getOrNull(slideContents.indexOf(shown))
                    ?: slides.getOrNull(activeSlideIndex) ?: return@HeroCarousel
                forYouVm.lastFocus = ForYouFocusTarget.Hero
                scope.launch {
                    when (slide) {
                        is HeroSlide.Trending -> when (val current = homeVm.revalidateTrendingItem(slide.item)) {
                            is TrendingHomeItem.Movie -> onOpenMovie(current.movie)
                            is TrendingHomeItem.Series -> onOpenSeries(current.series)
                            null -> Unit
                        }
                        is HeroSlide.FallbackMovie -> onOpenMovie(slide.movie)
                    }
                }
            },
            onSlideChanged = onSlideChanged,
            trailerKeys = trailerKeys,
            trailerAllowed = trailerAllowed,
            modifier = modifier,
        )
    } else {
        val layout = LocalHeroLayout.current
        val mode = LocalHeroMode.current
        BackdropHero(
            content = monoHome.heroState.card ?: HeroContent(
                title = stringResource(R.string.common_nav_for_you),
                backdrop = null,
            ),
            layout = layout,
            mode = mode,
            showProgress = monoHome.heroState.browsing,
            modifier = modifier,
        )
    }
}

@Composable
private fun ForYouRowContent(
    rowId: ForYouRowId,
    continueItems: List<LauncherContinuationItem>,
    newMovies: List<MovieEntity>,
    newSeries: List<SeriesEntity>,
    trendingItems: List<TrendingHomeItem>,
    trendingExtras: Map<String, tv.own.owntv.features.home.TrendingExtras>,
    favoriteChannels: List<ChannelEntity>,
    guide: GuideSliceState,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialKey: Any?,
    requester: FocusRequester,
    onSeeAllFocus: (Any) -> Unit,
    onRowFocus: (Any, HeroContent, ForYouResolveTarget?) -> Unit,
    continueWatching: ForYouContinue,
    onPlayChannel: (Long, List<ChannelEntity>) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onSeeAllMovies: () -> Unit,
    onSeeAllSeries: () -> Unit,
    onSeeAllLive: () -> Unit,
) {
    when (rowId) {
        ForYouRowId.CONTINUE -> ContinueWatchingRow(
            continueItems, cachedArtwork, panelMeta, listState, initialKey, requester,
            onSeeAllFocus, { k, h, t -> onRowFocus(k, h, t) }, continueWatching,
        )
        ForYouRowId.NEW_MOVIES -> NewMoviesRow(
            newMovies, cachedArtwork, cachedPosters, panelMeta, listState, initialKey, requester,
            onSeeAllFocus, { k, h, t -> onRowFocus(k, h, t) }, onOpenMovie, onSeeAllMovies,
        )
        ForYouRowId.NEW_SERIES -> NewSeriesRow(
            newSeries, cachedArtwork, cachedPosters, panelMeta, listState, initialKey, requester,
            onSeeAllFocus, { k, h, t -> onRowFocus(k, h, t) }, onOpenSeries, onSeeAllSeries,
        )
        ForYouRowId.TRENDING -> TrendingRow(
            trendingItems, trendingExtras, cachedArtwork, panelMeta, listState, initialKey, requester,
            onSeeAllFocus, { k, h, t -> onRowFocus(k, h, t) }, onOpenMovie, onOpenSeries,
        )
        ForYouRowId.FAVORITE_CHANNELS -> FavoriteChannelsRow(
            favoriteChannels, guide, listState, initialKey, requester,
            onSeeAllFocus, { k, h -> onRowFocus(k, h, null) }, onPlayChannel, onSeeAllLive,
        )
    }
}
