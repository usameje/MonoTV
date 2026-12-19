package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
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
import androidx.paging.compose.LazyPagingItems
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
import tv.own.owntv.ui.shared.components.RatingFilterEmptyState
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource

/**
 * Paged 5-column `LazyVerticalGrid` of `PosterCard`s for Movies & Series browse:
 * stable keys/contentTypes, `CH±` paging, Up-from-first-row -> filter bar, Start-from-first-col -> rail,
 * plus Mono empty / sealed / rating-reset / skeleton states.
 */
@Composable
internal fun <T : Any> MonoVodPosterGrid(
    items: LazyPagingItems<T>,
    series: Boolean,
    sealed: Boolean,
    searchQuery: String,
    ratingFilter: RatingFilterOption,
    gridState: LazyGridState,
    firstItemFocus: FocusRequester,
    restoreItemId: Long?,
    restoreFocusRequester: FocusRequester,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    itemId: (T) -> Long,
    itemTitle: (T) -> String,
    itemPoster: (T) -> String?,
    itemYear: (T) -> String?,
    itemRating: (T) -> Pair<Double?, RatingSource>,
    onFocused: (T, Int) -> Unit,
    onClick: (T, Int) -> Unit,
    onLongClick: (T, Int) -> Unit,
    onUnlockSealed: () -> Unit,
    onResetRatingFilter: () -> Unit,
    onClearSearch: () -> Unit,
    onUpToFilterBar: () -> Unit,
    onBackToRail: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val columns = MonoBrowseMetrics.GridColumns
    val scope = rememberCoroutineScope()
    val layoutDirection = LocalLayoutDirection.current
    var focusedIndex by remember { mutableIntStateOf(0) }
    var gridFocused by remember { mutableStateOf(false) }
    val itemRequesters = remember { HashMap<Int, FocusRequester>() }
    fun requesterAt(index: Int): FocusRequester = itemRequesters.getOrPut(index) { FocusRequester() }

    val isInitialLoading = items.itemCount == 0 && items.loadState.refresh is LoadState.Loading && !sealed

    BoxWithConstraints(modifier.fillMaxSize()) {
        val (cardW, cardH) = monoBrowsePosterSize(maxWidth, columns)
        when {
            sealed -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                EmptyState(
                    title = stringResource(R.string.content_category_locked_placeholder),
                    message = stringResource(R.string.settings_customize_enter_pin),
                    icon = OwnTVIcon.LOCK,
                    actionLabel = stringResource(R.string.settings_customize_enter_pin),
                    onAction = onUnlockSealed,
                    buttonModifier = Modifier
                        .focusRequester(firstItemFocus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                e.key == Key.DirectionUp -> { onUpToFilterBar(); true }
                                e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START -> { onBackToRail(); true }
                                else -> false
                            }
                        },
                )
            }
            isInitialLoading -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                userScrollEnabled = false,
                horizontalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridHorizontalGap),
                verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridVerticalGap),
                contentPadding = PaddingValues(top = 6.dp, bottom = 16.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                items(columns * 2, contentType = { "mono_vod_skeleton" }) { PosterSkeleton() }
            }
            items.itemCount == 0 && ratingFilter != RatingFilterOption.ALL && searchQuery.isBlank() -> {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    RatingFilterEmptyState(
                        series = series,
                        focusRequester = firstItemFocus,
                        onReset = onResetRatingFilter,
                        modifier = Modifier.onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                e.key == Key.DirectionUp -> { onUpToFilterBar(); true }
                                e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START -> { onBackToRail(); true }
                                else -> false
                            }
                        },
                    )
                }
            }
            items.itemCount == 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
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
                    onAction = onClearSearch,
                    buttonModifier = Modifier
                        .focusRequester(firstItemFocus)
                        .onPreviewKeyEvent { e ->
                            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                e.key == Key.DirectionUp -> { onUpToFilterBar(); true }
                                e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START -> { onBackToRail(); true }
                                else -> false
                            }
                        },
                )
            }
            else -> LazyVerticalGrid(
                columns = GridCells.Fixed(columns),
                state = gridState,
                horizontalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridHorizontalGap),
                verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.GridVerticalGap),
                contentPadding = PaddingValues(top = 6.dp, bottom = 18.dp, start = 4.dp, end = 4.dp),
                modifier = Modifier
                    .fillMaxSize()
                    .onFocusChanged { gridFocused = it.hasFocus }
                    .chNavPaging(
                        enabled = chNavEnabled,
                        upSkip = chNavUpSkip * columns,
                        downSkip = chNavDownSkip * columns,
                        isFocused = { gridFocused },
                        lastIndex = { items.itemCount - 1 },
                        currentTargetIndex = { focusedIndex },
                        onJumpToIndex = { target ->
                            focusedIndex = target
                            scope.launch {
                                runCatching { gridState.scrollToItem(target) }
                                runCatching { requesterAt(target).requestFocus() }
                            }
                        },
                    ),
            ) {
                items(
                    count = items.itemCount,
                    key = items.itemKey { itemId(it) },
                    contentType = items.itemContentType { "mono_vod_poster" },
                ) { index ->
                    val item = items[index]
                    if (item == null) {
                        PosterSkeleton()
                    } else {
                        val id = itemId(item)
                        val (rating, ratingSource) = itemRating(item)
                        PosterCard(
                            title = itemTitle(item),
                            image = itemPoster(item),
                            year = itemYear(item),
                            rating = rating,
                            ratingSource = ratingSource,
                            showCaption = true,
                            width = cardW,
                            height = cardH,
                            onClick = { onClick(item, index) },
                            onLongClick = { onLongClick(item, index) },
                            modifier = Modifier
                                .then(if (index == 0) Modifier.focusRequester(firstItemFocus) else Modifier)
                                .then(if (restoreItemId != null && id == restoreItemId) Modifier.focusRequester(restoreFocusRequester) else Modifier)
                                .focusRequester(requesterAt(index))
                                .onFocusChanged { if (it.isFocused) { focusedIndex = index; onFocused(item, index) } }
                                .onPreviewKeyEvent { e ->
                                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        e.key == Key.DirectionUp && index < columns -> { onUpToFilterBar(); true }
                                        e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START && index % columns == 0 -> {
                                            onBackToRail(); true
                                        }
                                        e.key == Key.Menu -> { onLongClick(item, index); true }
                                        else -> false
                                    }
                                },
                        )
                    }
                }
            }
        }
    }
}
