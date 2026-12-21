package tv.own.owntv.features.vod.mono

import androidx.compose.ui.composed
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.PosterSkeleton
import tv.own.owntv.ui.components.mono.restoreFocusWhenPlaced
import tv.own.owntv.ui.shared.components.RatingFilterEmptyState
import tv.own.owntv.ui.shared.components.RatingFilterOption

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
    modifier: Modifier = Modifier,
) {
    val columns = MonoBrowseMetrics.GridColumns
    val items = ui.items
    val isInitialLoading = items.itemCount == 0 && items.loadState.refresh is LoadState.Loading && !ui.sealed

    BoxWithConstraints(modifier.fillMaxSize()) {
        val (cardW, cardH) = monoBrowsePosterSize(maxWidth, columns)
        when {
            ui.sealed -> SealedState(actions, focus)
            isInitialLoading -> SkeletonGrid(columns)
            items.itemCount == 0 && ui.ratingFilter != RatingFilterOption.ALL && ui.searchQuery.isBlank() ->
                NoRatingMatchState(ui.series, actions, focus)
            items.itemCount == 0 -> NoItemsState(ui.series, ui.searchQuery, actions, focus)
            else -> LoadedGrid(ui, cards, actions, focus, cardW, cardH)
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

@Composable
private fun SkeletonGrid(columns: Int) {
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        userScrollEnabled = false,
        horizontalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridVerticalGap),
        contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize(),
    ) {
        items(columns * 2, contentType = { "mono_vod_skeleton" }) { PosterSkeleton() }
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

@Composable
private fun <T> NoItemsState(series: Boolean, searchQuery: String, actions: MonoGridActions<T>, focus: MonoGridFocus) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val hasSearch = searchQuery.isNotBlank()
        EmptyState(
            title = stringResource(if (series) R.string.common_nav_series else R.string.common_nav_movies),
            message = when {
                hasSearch && series -> stringResource(R.string.content_no_series_found, searchQuery.trim())
                hasSearch -> stringResource(R.string.content_no_movies_found, searchQuery.trim())
                series -> stringResource(R.string.content_no_series_here)
                else -> stringResource(R.string.content_no_movies_here)
            },
            icon = if (series) OwnTVIcon.SERIES else OwnTVIcon.MOVIES,
            actionLabel = if (hasSearch) stringResource(R.string.live_clear_filter) else null,
            onAction = actions.onClearSearch,
            buttonModifier = Modifier.focusRequester(focus.firstItem).toolbarExit(focus),
        )
    }
}

/** The card focus last sat on, and a requester per index for `CH±` jumps. */
private class GridCursor {
    var index by mutableIntStateOf(0)
    var gridFocused by mutableStateOf(false)
    private val requesters = HashMap<Int, FocusRequester>()
    fun requesterAt(at: Int): FocusRequester = requesters.getOrPut(at) { FocusRequester() }
}

@Composable
private fun <T : Any> LoadedGrid(
    ui: MonoGridUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    cardW: Dp,
    cardH: Dp,
) {
    val columns = MonoBrowseMetrics.GridColumns
    val cursor = remember { GridCursor() }
    val items = ui.items
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        state = ui.gridState,
        horizontalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridHorizontalGap),
        verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridVerticalGap),
        contentPadding = PaddingValues(top = 6.dp, bottom = 18.dp, start = 4.dp, end = 4.dp),
        modifier = Modifier
            .fillMaxSize()
            .onFocusChanged { cursor.gridFocused = it.hasFocus }
            .channelPaging(ui, cursor),
    ) {
        items(
            count = items.itemCount,
            key = items.itemKey { cards.id(it) },
            contentType = items.itemContentType { "mono_vod_poster" },
        ) { index ->
            val item = items[index]
            if (item == null) {
                PosterSkeleton()
            } else {
                GridCard(GridSlot(ui, cards, actions, focus, cursor), item, index, cardW, cardH)
            }
        }
    }
}

/** What every card of the grid needs. */
private class GridSlot<T : Any>(
    val ui: MonoGridUi<T>,
    val cards: MonoCardTraits<T>,
    val actions: MonoGridActions<T>,
    val focus: MonoGridFocus,
    val cursor: GridCursor,
)

@Composable
private fun <T : Any> GridCard(slot: GridSlot<T>, item: T, index: Int, cardW: Dp, cardH: Dp) {
    val ui = slot.ui
    val cards = slot.cards
    val actions = slot.actions
    val focus = slot.focus
    val cursor = slot.cursor
    val (rating, ratingSource) = cards.rating(item)
    val layoutDirection = LocalLayoutDirection.current
    val isRestore = ui.restoreCardId != null && cards.id(item) == ui.restoreCardId
    val poster = cards.poster(item)
    var focused by remember { mutableStateOf(false) }
    MonoArtworkRequest(cards, item, needed = poster == null)
    Box {
        PosterCard(
            title = cards.title(item),
            image = poster,
            fallbackImage = cards.posterFallback(item),
            onImageError = { cards.requestArtwork(item) },
            year = cards.year(item),
            rating = rating,
            ratingSource = ratingSource,
            showCaption = true,
            width = cardW,
            height = cardH,
            onClick = { actions.onClick(item) },
            onLongClick = { actions.onLongClick(item) },
            modifier = Modifier
                .then(if (index == 0) Modifier.focusRequester(focus.firstItem) else Modifier)
                
                .restoreFocusWhenPlaced(isRestore, focus.restore, actions.onConsumedRestore)
                .focusRequester(cursor.requesterAt(index))
                .onFocusChanged {
                    focused = it.isFocused
                    if (it.isFocused) {
                        cursor.index = index
                        actions.onFocused(item)
                    }
                }
                .cardKeys(index, layoutDirection, focus) { actions.onLongClick(item) },
        )
        MonoHoldHint(focused, cards.claimHint, Modifier.align(Alignment.TopCenter))
    }
}

private fun <T : Any> Modifier.channelPaging(ui: MonoGridUi<T>, cursor: GridCursor): Modifier = composed {
    val columns = MonoBrowseMetrics.GridColumns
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

/** Up from the first row and Start from the first column go to the toolbar; Menu opens the options. */
private fun Modifier.cardKeys(
    index: Int,
    layoutDirection: LayoutDirection,
    focus: MonoGridFocus,
    onMenu: () -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
    val columns = MonoBrowseMetrics.GridColumns
    val leaves = (e.key == Key.DirectionUp && index < columns) ||
        (e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START && index % columns == 0)
    when {
        leaves -> { focus.toToolbar(); true }
        e.key == Key.Menu -> { onMenu(); true }
        else -> false
    }
}
