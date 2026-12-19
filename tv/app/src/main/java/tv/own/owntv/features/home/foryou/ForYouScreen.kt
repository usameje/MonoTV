package tv.own.owntv.features.home.foryou

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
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
import tv.own.owntv.core.home.MAX_NEW_ROW_ITEMS
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.features.home.HomeUiState
import tv.own.owntv.features.home.HomeViewModel
import tv.own.owntv.features.shell.mono.MonoHomeHost
import tv.own.owntv.ui.components.mono.BackdropHero
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.HeroCarousel
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroPage
import tv.own.owntv.ui.components.mono.HeroSkeleton
import tv.own.owntv.ui.components.mono.LocalHeroLayout
import tv.own.owntv.ui.components.mono.LocalHeroMode
import tv.own.owntv.ui.components.mono.SEE_ALL_FOCUS_KEY
import tv.own.owntv.ui.components.mono.rowTop
import tv.own.owntv.ui.components.mono.textBottom
import tv.own.owntv.ui.components.mono.textLines
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
    onPlayEpisode: (seriesId: Long, episodeId: Long, positionMs: Long) -> Unit,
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

    LaunchedEffect(monoHome.activeProfileId, monoHome.activePlaylistId) {
        forYouVm.refresh(monoHome.activeProfileId)
    }
    val continueItems = remember(homeState.config, homeState.continueMovies, homeState.continueSeries) {
        mergeContinueItems(homeState.config, homeState.continueMovies, homeState.continueSeries)
    }
    LaunchedEffect(continueItems) { forYouVm.loadContinueCachedArtwork(continueItems) }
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

    var focusedCard by remember { mutableStateOf<FocusedCardTarget?>(null) }
    PanelRestEffect(focusedCard, forYouVm, monoHome, homeState.trendingExtras, cachedArtwork, panelMeta)

    var activeSlideIndex by remember { mutableIntStateOf(0) }
    val activeTrending = (slides.getOrNull(activeSlideIndex) as? HeroSlide.Trending)?.item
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

    val initialLoading = homeState.isLoading && newMoviesState.loading && newSeriesState.loading
    val isEmpty = !initialLoading && !newMoviesState.loading && !newSeriesState.loading &&
        slides.isEmpty() && visibleRows.isEmpty()

    ForYouFocusEffects(
        monoHome = monoHome,
        forYouVm = forYouVm,
        slides = slides,
        visibleRows = visibleRows,
        isEmpty = isEmpty,
        initialLoading = initialLoading,
        restoreFocus = restoreFocus,
        emptyActionFocus = emptyActionFocus,
        heroListState = heroListState,
        rowListStates = rowListStates,
        rowCardRequesters = rowCardRequesters,
        continueItems = continueItems,
        newMovies = newMoviesState.items,
        newSeries = newSeriesState.items,
        trendingItems = homeState.trendingItems,
        favoriteChannels = homeState.favoriteLive,
        heroEntry = heroEntry,
        heroEntered = heroEntered,
        onRestored = onRestored,
        onEntryHook = onEntryHook,
    )

    when {
        initialLoading -> ForYouLoadingView(monoHome, modifier)
        isEmpty -> ForYouEmptyView(monoHome, emptyActionFocus, onSeeAllLive, modifier)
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
                scope = scope,
                onPlayMovie = onPlayMovie,
                onPlayEpisode = onPlayEpisode,
                onPlayChannel = onPlayChannel,
                onOpenMovie = onOpenMovie,
                onOpenSeries = onOpenSeries,
                onSeeAllMovies = onSeeAllMovies,
                onSeeAllSeries = onSeeAllSeries,
                onSeeAllLive = onSeeAllLive,
                onChildFocused = onChildFocused,
                onFocusedCardChanged = { focusedCard = it },
                modifier = modifier,
            )
        }
    }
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
    heroListState: LazyListState,
    rowListStates: Map<ForYouRowId, LazyListState>,
    rowCardRequesters: Map<ForYouRowId, FocusRequester>,
    continueItems: List<LauncherContinuationItem>,
    newMovies: List<MovieEntity>,
    newSeries: List<SeriesEntity>,
    trendingItems: List<TrendingHomeItem>,
    favoriteChannels: List<ChannelEntity>,
    heroEntry: () -> Boolean,
    heroEntered: Boolean,
    onRestored: () -> Unit,
    onEntryHook: ((() -> Boolean)?) -> Unit,
) {
    DisposableEffect(Unit) { onDispose { onEntryHook(null) } }
    // The hook the shell's top-tab Down key calls. On the initial launch focus rests on the top
    // bar and the hero stays compact; a Down from the bar lands on Play and expands it.
    LaunchedEffect(slides.isNotEmpty(), visibleRows.isNotEmpty(), isEmpty) {
        onEntryHook {
            when {
                slides.isNotEmpty() -> heroEntry()
                visibleRows.isNotEmpty() -> runCatching { monoHome.heroState.firstRow.requestFocus() }.getOrDefault(false)
                isEmpty -> runCatching { emptyActionFocus.requestFocus() }.getOrDefault(false)
                else -> false
            }
        }
    }
    LaunchedEffect(restoreFocus, visibleRows, slides, heroEntered) {
        if (!restoreFocus || initialLoading) return@LaunchedEffect
        val target = forYouVm.lastFocus
        when {
            target is ForYouFocusTarget.Card -> {
                val rowIdx = visibleRows.indexOf(target.rowId)
                if (rowIdx >= 0) {
                    heroListState.scrollToItem(rowIdx)
                    val cardIdx = rowCardIndex(
                        target.rowId, target.cardKey,
                        continueItems, newMovies, newSeries, trendingItems, favoriteChannels,
                    )
                    if (cardIdx >= 0) rowListStates[target.rowId]?.scrollToItem(cardIdx)
                    withFrameNanos { }
                    repeat(4) {
                        if (runCatching { rowCardRequesters.getValue(target.rowId).requestFocus() }.getOrDefault(false)) {
                            onRestored()
                            return@LaunchedEffect
                        }
                        withFrameNanos { }
                    }
                }
            }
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
private fun ForYouLoadingView(monoHome: MonoHomeHost, modifier: Modifier) {
    Box(modifier.fillMaxSize()) {
        HeroSkeleton()
        Box(Modifier.padding(top = MonoThemeTokens.spacing.tvSafeVertical)) { monoHome.topBar() }
    }
}

@Composable
private fun ForYouEmptyView(
    monoHome: MonoHomeHost,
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
        Box(Modifier.padding(top = MonoThemeTokens.spacing.tvSafeVertical)) { monoHome.topBar() }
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
    scope: CoroutineScope,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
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
    HeroPage(
        state = monoHome.heroState,
        topBar = monoHome.topBar,
        listState = heroListState,
        rowAreaKey = visibleRows.firstOrNull()?.name,
        onBackFromRows = monoHome.onFocusBar,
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
                    onRowFocus, onPlayMovie, onPlayEpisode, onPlayChannel, onOpenMovie, onOpenSeries,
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
            textBottom = layout.textBottom(mode).dp,
            textTop = if (mode == tv.own.owntv.ui.components.mono.HeroMode.Browse) layout.textTopBrowse.dp else null,
            rowTop = layout.rowTop(mode).dp,
            titleLines = layout.textLines(mode).first,
            descriptionLines = layout.textLines(mode).second,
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
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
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
            onSeeAllFocus, { k, h, t -> onRowFocus(k, h, t) }, onPlayMovie, onPlayEpisode,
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

private fun rowCardIndex(
    rowId: ForYouRowId,
    cardKey: Any,
    continueItems: List<LauncherContinuationItem>,
    newMovies: List<MovieEntity>,
    newSeries: List<SeriesEntity>,
    trendingItems: List<TrendingHomeItem>,
    channels: List<ChannelEntity>,
): Int = when (rowId) {
    ForYouRowId.CONTINUE -> continueItems.indexOfFirst { it.stableKey == cardKey }
    ForYouRowId.NEW_MOVIES -> if (cardKey == SEE_ALL_FOCUS_KEY) minOf(newMovies.size, MAX_NEW_ROW_ITEMS) else newMovies.indexOfFirst { it.id == cardKey }
    ForYouRowId.NEW_SERIES -> if (cardKey == SEE_ALL_FOCUS_KEY) minOf(newSeries.size, MAX_NEW_ROW_ITEMS) else newSeries.indexOfFirst { it.id == cardKey }
    ForYouRowId.TRENDING -> trendingItems.indexOfFirst { it.stableKey == cardKey }
    ForYouRowId.FAVORITE_CHANNELS -> if (cardKey == SEE_ALL_FOCUS_KEY) minOf(channels.size, MAX_NEW_ROW_ITEMS) else channels.indexOfFirst { it.id == cardKey }
}
