package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.composed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.paging.LoadState
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.CardRoomScrollSpec
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.FOCUS_ROOM
import tv.own.owntv.ui.components.mono.HomePosterSkeleton
import tv.own.owntv.ui.components.mono.restoreFocusWhenPlaced
import tv.own.owntv.ui.components.mono.softGridEdges
import tv.own.owntv.ui.shared.components.RatingFilterEmptyState
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Paged `LazyVerticalGrid` of `PosterCard`s for Movies & Series browse: stable keys/contentTypes,
 * `CH±` paging, Up from the first row to the toolbar, plus Mono empty / sealed / rating-reset /
 * skeleton states.
 */
@Composable
internal fun <T : Any> MonoVodPosterGrid(
    ui: MonoGridUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    fit: GridFit,
    modifier: Modifier = Modifier,
) {
    val items = ui.items
    val isInitialLoading = items.itemCount == 0 && items.loadState.refresh is LoadState.Loading && !ui.sealed

    Box(modifier.fillMaxSize()) {
        when {
            ui.sealed -> SealedState(actions, focus)
            isInitialLoading -> SkeletonGrid(fit)
            items.itemCount == 0 && ui.ratingFilter != RatingFilterOption.ALL && ui.searchQuery.isBlank() ->
                NoRatingMatchState(ui.series, actions, focus)
            items.itemCount == 0 -> NoItemsState(ui, actions, focus)
            else -> LoadedGrid(ui, cards, actions, focus, fit)
        }
    }
}

/** An empty state's button: Up and Start go back to the toolbar. */
@Composable
private fun Modifier.toolbarExit(focus: MonoGridFocus): Modifier {
    val layoutDirection = LocalLayoutDirection.current
    return onPreviewKeyEvent { e ->
        if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        val leaves = e.key == Key.DirectionUp ||
            e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START
        if (leaves) focus.toToolbar()
        leaves
    }
}

@Composable
private fun <T> SealedState(actions: MonoGridActions<T>, focus: MonoGridFocus) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            title = stringResource(R.string.content_category_locked_placeholder),
            message = stringResource(R.string.settings_customize_enter_pin),
            icon = OwnTVIcon.LOCK,
            actionLabel = stringResource(R.string.settings_customize_enter_pin),
            onAction = actions.onUnlockSealed,
            buttonModifier = Modifier.focusRequester(focus.firstItem).toolbarExit(focus),
        )
    }
}

/** The hub rows' gaps and padding: cards 16dp apart, 48dp from the start and the end edge. */
@Composable
private fun gridPadding(): PaddingValues {
    val spacing = MonoThemeTokens.spacing
    // xl from the pill row to the cards (room for the focused card to grow, too); the row gap below the last row.
    return PaddingValues(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = spacing.xl, bottom = spacing.rowGap)
}

@Composable
private fun SkeletonGrid(fit: GridFit) {
    val gap = MonoThemeTokens.spacing.lg
    LazyVerticalGrid(
        columns = GridCells.Fixed(fit.columns),
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(gap),
        verticalArrangement = Arrangement.spacedBy(gap),
        contentPadding = gridPadding(),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(fit.columns * 2, contentType = { "mono_vod_skeleton" }) {
            HomePosterSkeleton(width = fit.cardWidth.dp, height = fit.cardHeight.dp)
        }
    }
}

@Composable
private fun <T> NoRatingMatchState(series: Boolean, actions: MonoGridActions<T>, focus: MonoGridFocus) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        RatingFilterEmptyState(
            series = series,
            focusRequester = focus.firstItem,
            onReset = actions.onResetRatingFilter,
            modifier = Modifier.toolbarExit(focus),
        )
    }
}

/** Nothing to show, and what to do about it: how My List is filled, or how to search better. */
@Composable
private fun <T : Any> NoItemsState(ui: MonoGridUi<T>, actions: MonoGridActions<T>, focus: MonoGridFocus) {
    val series = ui.series
    val query = ui.searchQuery.trim()
    val none = stringResource(if (series) R.string.content_no_series_here else R.string.content_no_movies_here)
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            title = when {
                query.isNotEmpty() -> stringResource(if (series) R.string.content_no_series_found else R.string.content_no_movies_found, query)
                ui.myList -> none
                else -> stringResource(if (series) R.string.common_nav_series else R.string.common_nav_movies)
            },
            message = when {
                query.isNotEmpty() -> stringResource(R.string.search_empty_hint)
                ui.myList -> stringResource(if (series) R.string.browse_empty_my_list_series else R.string.browse_empty_my_list_movies)
                else -> none
            },
            icon = if (series) OwnTVIcon.SERIES else OwnTVIcon.MOVIES,
            actionLabel = if (query.isNotEmpty()) stringResource(R.string.live_clear_filter) else null,
            onAction = actions.onClearSearch,
            buttonModifier = Modifier.focusRequester(focus.firstItem).toolbarExit(focus),
        )
    }
}

/** The card focus last sat on, and a requester per index for `CH±` jumps. */
private class GridCursor(val fit: GridFit) {
    val columns get() = fit.columns
    var index by mutableIntStateOf(0)
    var gridFocused by mutableStateOf(false)
    private val requesters = HashMap<Int, FocusRequester>()
    fun requesterAt(at: Int): FocusRequester = requesters.getOrPut(at) { FocusRequester() }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T : Any> LoadedGrid(
    ui: MonoGridUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    fit: GridFit,
) {
    val cursor = remember(fit) { GridCursor(fit) }
    val items = ui.items
    val gap = MonoThemeTokens.spacing.lg
    val bounds = remember { GridBounds() }
    CardUnderPill(ui, focus, cursor, bounds)
    // One for all cards and kept: a new one would redraw every card.
    val slot = remember(cards, actions, focus, cursor) { GridSlot(cards, actions, focus, cursor) }
    val roomPx = with(LocalDensity.current) { FOCUS_ROOM.toPx() }
    val scrollSpec = remember(roomPx) { CardRoomScrollSpec(roomPx) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides scrollSpec) {
        LazyVerticalGrid(
            columns = GridCells.Fixed(fit.columns),
            state = ui.gridState,
            horizontalArrangement = Arrangement.spacedBy(gap),
            verticalArrangement = Arrangement.spacedBy(gap),
            contentPadding = gridPadding(),
            modifier = Modifier
                .fillMaxSize()
                .softGridEdges(ui.gridState, MonoThemeTokens.colors.background, clearTop = MonoThemeTokens.spacing.md) {
                    cursor.index.takeIf { cursor.gridFocused }
                }
                .onFocusChanged {
                    cursor.gridFocused = it.hasFocus
                    if (!it.hasFocus) focus.onGridLeft { id -> items.itemSnapshotList.items.any { item -> cards.id(item) == id } }
                }
                .onGloballyPositioned { bounds.left = it.boundsInWindow().left; bounds.width = it.size.width.toFloat() }
                .channelPaging(ui, cursor),
        ) {
            items(
                count = items.itemCount,
                key = items.itemKey { cards.id(it) },
                contentType = items.itemContentType { "mono_vod_poster" },
            ) { index ->
                val item = items[index]
                if (item == null) {
                    HomePosterSkeleton(width = fit.cardWidth.dp, height = fit.cardHeight.dp)
                } else {
                    GridCard(slot, item, index)
                }
            }
        }
    }
}

/** Where the grid sits in the window, in pixels. */
private class GridBounds {
    var left = 0f
    var width = 0f
}

/** Down from a pill lands on the card under it, in the first row on screen. */
@Composable
private fun <T : Any> CardUnderPill(ui: MonoGridUi<T>, focus: MonoGridFocus, cursor: GridCursor, bounds: GridBounds) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val spacing = MonoThemeTokens.spacing
    val startPad = with(density) { spacing.tvSafeHorizontal.toPx() }
    val gap = with(density) { spacing.lg.toPx() }
    val cardWidth = with(density) { cursor.fit.cardWidth.dp.toPx() }
    val gridState = ui.gridState
    val items = ui.items
    DisposableEffect(focus, cursor, rtl, startPad, gap, cardWidth, gridState, items) {
        focus.cardUnder = under@{ x ->
            if (bounds.width <= 0f) return@under false
            val column = gridColumnUnder(x, bounds.left, bounds.width, startPad, cardWidth, gap, cursor.columns, rtl)
            val target = cardBelowIndex(gridState.firstVisibleItemIndex, column, cursor.columns, items.itemCount)
                ?: return@under false
            runCatching { cursor.requesterAt(target).requestFocus() }.getOrDefault(false)
        }
        onDispose { focus.cardUnder = null }
    }
}

/** What every card of the grid needs. */
private class GridSlot<T : Any>(
    val cards: MonoCardTraits<T>,
    val actions: MonoGridActions<T>,
    val focus: MonoGridFocus,
    val cursor: GridCursor,
)

@Composable
private fun <T : Any> GridCard(slot: GridSlot<T>, item: T, index: Int) {
    val cards = slot.cards
    val actions = slot.actions
    val focus = slot.focus
    val cursor = slot.cursor
    val layoutDirection = LocalLayoutDirection.current
    val isRestore by remember(focus, index) { derivedStateOf { focus.returnTo == index } }
    MonoVodPosterCard(
        cards = cards,
        item = item,
        onClick = { actions.onClick(item) },
        onLongClick = { actions.onLongClick(item) },
        width = cursor.fit.cardWidth.dp,
        height = cursor.fit.cardHeight.dp,
        showMark = true,
        modifier = Modifier
            .then(if (index == 0) Modifier.focusRequester(focus.firstItem) else Modifier)
            .restoreFocusWhenPlaced(isRestore, focus.restore) { focus.lost = null; actions.onConsumedRestore() }
            .focusRequester(cursor.requesterAt(index))
            .onFocusChanged {
                if (it.isFocused) {
                    cursor.index = index
                    focus.card = MonoVodRestore.Grid(cards.id(item), index)
                    actions.onFocused(item)
                    VodPerf.focused("grid", index, cards.id(item))
                }
            }
            .cardKeys(index, cursor.columns, layoutDirection, focus) { actions.onLongClick(item) },
    )
}

private fun <T : Any> Modifier.channelPaging(ui: MonoGridUi<T>, cursor: GridCursor): Modifier = composed {
    val columns = cursor.columns
    val scope = rememberCoroutineScope()
    chNavPaging(
        enabled = ui.chNavEnabled,
        upSkip = ui.chNavUpSkip * columns,
        downSkip = ui.chNavDownSkip * columns,
        isFocused = { cursor.gridFocused },
        lastIndex = { ui.items.itemCount - 1 },
        currentTargetIndex = { cursor.index },
        onJumpToIndex = { target ->
            cursor.index = target
            scope.launch {
                runCatching { ui.gridState.scrollToItem(target) }
                runCatching { cursor.requesterAt(target).requestFocus() }
            }
        },
    )
}

/** Up from the first row goes to the pill above; Start from the first column to the category pill; Menu opens the options. */
private fun Modifier.cardKeys(
    index: Int,
    columns: Int,
    layoutDirection: LayoutDirection,
    focus: MonoGridFocus,
    onMenu: () -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val up = e.key == Key.DirectionUp && index < columns
    val start = e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START && index % columns == 0
    when {
        up -> { focus.toPillAbove(index, columns); true }
        start -> { focus.toToolbar(); true }
        e.key == Key.Menu -> { onMenu(); true }
        else -> false
    }
}
