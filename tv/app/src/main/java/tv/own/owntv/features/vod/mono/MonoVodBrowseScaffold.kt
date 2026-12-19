package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.hasFixedOrder
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/**
 * Shared Prime TV browse scaffold for Movies and Series inside `MonoShell`:
 * full-bleed debounced backdrop + top focused-item info strip + auto-hiding `TabBar` +
 * 216dp start-side category rail + IMDb/Sort filter bar + 5-column paged `PosterCard` grid.
 */
@Composable
internal fun <T : Any> MonoVodBrowseScaffold(
    monoBrowse: MonoBrowseHost,
    series: Boolean,
    allLabelRes: Int,
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    categoryLabel: String,
    countText: String,
    sealed: Boolean,
    searchQuery: String,
    ratingFilter: RatingFilterOption,
    sortMode: SortMode,
    hero: MonoVodHeroInfo?,
    items: LazyPagingItems<T>,
    gridState: LazyGridState,
    railListState: LazyListState,
    railFocus: FocusRequester,
    filterBarFocus: FocusRequester,
    sortFocus: FocusRequester,
    firstItemFocus: FocusRequester,
    restoreItemId: Long?,
    restoreItemIndex: Int,
    restoreFocusRequester: FocusRequester,
    hasAnyModal: Boolean,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    itemId: (T) -> Long,
    itemTitle: (T) -> String,
    itemPoster: (T) -> String?,
    itemYear: (T) -> String?,
    itemRating: (T) -> Pair<Double?, RatingSource>,
    onFocused: (T, Int) -> Unit,
    onClick: (T, Int) -> Unit,
    onLongClick: (T, Int) -> Unit,
    onOpenSearch: () -> Unit,
    onSelectCategory: (LiveRailItem) -> Unit,
    onLongPressCategory: (LiveRailItem) -> Unit,
    onSelectRating: (RatingFilterOption) -> Unit,
    onOpenSortMenu: () -> Unit,
    onUnlockSealed: () -> Unit,
    onResetRatingFilter: () -> Unit,
    onClearSearch: () -> Unit,
    onRestoreConsumed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    var contentFocused by remember { mutableStateOf(false) }
    val topBarAlpha by animateFloatAsState(
        targetValue = if (contentFocused) 0f else 1f,
        animationSpec = ownTvTween(MonoBrowseMetrics.TopBarFadeMs),
        label = "mono_vod_top_bar",
    )
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing

    fun focusGridOrEmpty() {
        val focused = runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)
        if (!focused) runCatching { filterBarFocus.requestFocus() }
    }

    DisposableEffect(onEntryHook, items.itemCount, sealed) {
        onEntryHook?.invoke {
            if (items.itemCount > 0 || sealed) {
                runCatching { firstItemFocus.requestFocus() }.getOrDefault(false) ||
                    runCatching { filterBarFocus.requestFocus() }.getOrDefault(false)
            } else {
                runCatching { filterBarFocus.requestFocus() }.getOrDefault(false) ||
                    runCatching { railFocus.requestFocus() }.getOrDefault(false)
            }
        }
        onDispose { onEntryHook?.invoke(null) }
    }

    LaunchedEffect(restoreItemId, items.itemCount) {
        val targetId = restoreItemId ?: return@LaunchedEffect
        if (items.itemCount == 0) return@LaunchedEffect
        if (restoreItemIndex in 0 until items.itemCount) {
            runCatching { gridState.scrollToItem(restoreItemIndex) }
        }
        repeat(6) {
            withFrameNanos { }
            val hit = items.itemSnapshotList.items.any { itemId(it) == targetId }
            if (hit && runCatching { restoreFocusRequester.requestFocus() }.getOrDefault(false)) {
                onRestoreConsumed()
                return@LaunchedEffect
            }
            delay(40)
        }
        runCatching { firstItemFocus.requestFocus() }
        onRestoreConsumed()
    }

    BackHandler(enabled = contentFocused && !hasAnyModal) {
        monoBrowse.onFocusBar()
    }

    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val heroHeight = (maxHeight * 0.30f).coerceIn(144.dp, 174.dp)
        val topPadding = if (contentFocused) spacing.tvSafeVertical else spacing.tvSafeVertical + 40.dp

        MonoVodHeroBackdrop(
            hero = hero,
            topBarVisible = !contentFocused,
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.fillMaxSize()) {
            MonoVodHeroStrip(
                hero = hero,
                categoryLabel = categoryLabel,
                countText = countText,
                topPadding = topPadding,
                height = heroHeight,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(
                        start = spacing.tvSafeHorizontal,
                        end = spacing.tvSafeHorizontal,
                        bottom = spacing.tvSafeVertical,
                    )
                    .onFocusChanged { contentFocused = it.hasFocus },
            ) {
                Row(
                    Modifier.fillMaxWidth().weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    MonoVodCategoryRail(
                        railItems = railItems,
                        selectedKey = selectedKey,
                        allLabelRes = allLabelRes,
                        searchQuery = searchQuery,
                        listState = railListState,
                        railFocus = railFocus,
                        chNavEnabled = chNavEnabled,
                        chNavUpSkip = chNavUpSkip,
                        chNavDownSkip = chNavDownSkip,
                        onOpenSearch = onOpenSearch,
                        onSelectCategory = { item ->
                            onSelectCategory(item)
                            scope.launch {
                                withFrameNanos { }
                                focusGridOrEmpty()
                            }
                        },
                        onLongPressCategory = onLongPressCategory,
                        onNavigateToGrid = ::focusGridOrEmpty,
                        onRequestTopBar = monoBrowse.onFocusBar,
                    )
                    Column(Modifier.weight(1f).fillMaxSize()) {
                        MonoVodFilterBar(
                            ratingFilter = ratingFilter,
                            sortMode = sortMode,
                            fixedOrder = selectedKey.hasFixedOrder,
                            onSelectRating = onSelectRating,
                            onOpenSortMenu = onOpenSortMenu,
                            onUpToTopBar = monoBrowse.onFocusBar,
                            onDownToGrid = ::focusGridOrEmpty,
                            filterBarFocus = filterBarFocus,
                            sortFocus = sortFocus,
                        )
                        Spacer(Modifier.height(spacing.sm))
                        MonoVodPosterGrid(
                            items = items,
                            series = series,
                            sealed = sealed,
                            searchQuery = searchQuery,
                            ratingFilter = ratingFilter,
                            gridState = gridState,
                            firstItemFocus = firstItemFocus,
                            restoreItemId = restoreItemId,
                            restoreFocusRequester = restoreFocusRequester,
                            chNavEnabled = chNavEnabled,
                            chNavUpSkip = chNavUpSkip,
                            chNavDownSkip = chNavDownSkip,
                            itemId = itemId,
                            itemTitle = itemTitle,
                            itemPoster = itemPoster,
                            itemYear = itemYear,
                            itemRating = itemRating,
                            onFocused = onFocused,
                            onClick = onClick,
                            onLongClick = onLongClick,
                            onUnlockSealed = onUnlockSealed,
                            onResetRatingFilter = {
                                onResetRatingFilter()
                                scope.launch {
                                    delay(80)
                                    focusGridOrEmpty()
                                }
                            },
                            onClearSearch = {
                                onClearSearch()
                                scope.launch {
                                    delay(80)
                                    focusGridOrEmpty()
                                }
                            },
                            onUpToFilterBar = { runCatching { filterBarFocus.requestFocus() } },
                            onBackToRail = { runCatching { railFocus.requestFocus() } },
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
                MonoText(
                    text = stringResource(R.string.live_hold_ok_hint),
                    style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = colors.onSurfaceMuted.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.align(Alignment.Start).padding(top = 4.dp),
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = spacing.tvSafeVertical)
                .graphicsLayer { alpha = topBarAlpha },
        ) {
            monoBrowse.topBar()
        }
    }
}
