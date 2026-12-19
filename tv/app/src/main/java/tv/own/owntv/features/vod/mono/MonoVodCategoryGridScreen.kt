package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoLogoContrastHalo
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingFilterRow
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/**
 * Level 2 — focused category / filter grid for Movies & Series in `MonoShell`.
 *
 * Full-width, zero side rail: a ~32% live preview header (focused title or TMDB logo with the
 * feathered contrast halo, one metadata line, 2-line `TextDirection.Content` synopsis) over a
 * strong directional scrim, a compact horizontal toolbar (`☰ [Category] ⌄`, IMDb rating filter,
 * sort pill, `🔍`) and a full-width 6-column 2:3 paged poster grid.
 *
 * D-pad: Up from the grid's first row lands on the toolbar; Up from the toolbar goes to the top
 * `TabBar`; Down from the toolbar enters the grid. Back (no modal open) unwinds to the Level 1 hub.
 */
@Composable
internal fun <T : Any> MonoVodCategoryGridScreen(
    monoBrowse: MonoBrowseHost,
    series: Boolean,
    allLabelRes: Int,
    categoryLabel: String,
    countText: String,
    sealed: Boolean,
    searchQuery: String,
    ratingFilter: RatingFilterOption,
    sortMode: SortMode,
    fixedOrder: Boolean,
    hero: MonoVodHeroInfo?,
    gridState: LazyGridState,
    restoreCardId: Long?,
    hasAnyModal: Boolean,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    items: androidx.paging.compose.LazyPagingItems<T>,
    itemId: (T) -> Long,
    itemTitle: (T) -> String,
    itemPoster: (T) -> String?,
    itemYear: (T) -> String?,
    itemRating: (T) -> Pair<Double?, tv.own.owntv.ui.shared.components.RatingSource>,
    onFocused: (T, Int) -> Unit,
    onClick: (T, Int) -> Unit,
    onLongClick: (T, Int) -> Unit,
    onConsumedRestore: (Long) -> Unit,
    onOpenCategoryPicker: () -> Unit,
    onLongPressCategory: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectRating: (RatingFilterOption) -> Unit,
    onOpenSortMenu: () -> Unit,
    onUnlockSealed: () -> Unit,
    onResetRatingFilter: () -> Unit,
    onClearSearch: () -> Unit,
    onBackToHub: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    var contentFocused by remember { mutableStateOf(false) }
    val topBarAlpha by animateFloatAsState(
        targetValue = if (contentFocused) 0f else 1f,
        animationSpec = ownTvTween(MonoBrowseMetrics.TopBarFadeMs),
        label = "mono_vod_grid_top_bar",
    )

    val categoryFocus = remember { FocusRequester() }
    val filterBarFocus = remember { FocusRequester() }
    val sortFocus = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val restoreFocusRequester = remember { FocusRequester() }

    fun focusToolbar(): Boolean {
        if (runCatching { categoryFocus.requestFocus() }.getOrDefault(false)) return true
        return runCatching { filterBarFocus.requestFocus() }.getOrDefault(false)
    }

    fun focusGridOrToolbar(): Boolean {
        if (runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)) return true
        return focusToolbar()
    }

    DisposableEffect(onEntryHook, items.itemCount, sealed) {
        onEntryHook?.invoke {
            focusGridOrToolbar()
        }
        onDispose { onEntryHook?.invoke(null) }
    }

    LaunchedEffect(restoreCardId, items.itemCount) {
        val targetId = restoreCardId ?: return@LaunchedEffect
        if (items.itemCount == 0) return@LaunchedEffect
        val idx = items.itemSnapshotList.items.indexOfFirst { itemId(it) == targetId }
        if (idx >= 0) runCatching { gridState.scrollToItem(idx) }
        repeat(10) {
            withFrameNanos { }
            if (runCatching { restoreFocusRequester.requestFocus() }.getOrDefault(false)) {
                onConsumedRestore(targetId)
                return@LaunchedEffect
            }
            delay(40)
        }
        runCatching { firstItemFocus.requestFocus() }
        onConsumedRestore(targetId)
    }

    // Back unwinds: modal -> grid -> hub (the modals close themselves first through their own handlers).
    BackHandler(enabled = contentFocused && !hasAnyModal) { onBackToHub() }

    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val headerHeight = (maxHeight * 0.32f).coerceIn(150.dp, 196.dp)

        MonoVodHeroBackdrop(
            hero = hero,
            topBarVisible = !contentFocused,
            modifier = Modifier.fillMaxSize(),
        )
        Column(Modifier.fillMaxSize()) {
            MonoVodGridHeader(
                hero = hero,
                categoryLabel = categoryLabel,
                countText = countText,
                height = headerHeight,
                topPadding = if (contentFocused) spacing.tvSafeVertical else spacing.tvSafeVertical + 40.dp,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal)
                    .onFocusChanged { contentFocused = it.hasFocus },
            ) {
                MonoVodGridToolbar(
                    categoryLabel = categoryLabel,
                    ratingFilter = ratingFilter,
                    sortMode = sortMode,
                    fixedOrder = fixedOrder,
                    categoryFocus = categoryFocus,
                    filterBarFocus = filterBarFocus,
                    sortFocus = sortFocus,
                    searchFocus = searchFocus,
                    onOpenCategoryPicker = onOpenCategoryPicker,
                    onLongPressCategory = onLongPressCategory,
                    onOpenSearch = onOpenSearch,
                    onSelectRating = onSelectRating,
                    onOpenSortMenu = onOpenSortMenu,
                    onUpToTopBar = monoBrowse.onFocusBar,
                    onDownToGrid = ::focusGridOrToolbar,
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
                    restoreItemId = restoreCardId,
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
                    onResetRatingFilter = onResetRatingFilter,
                    onClearSearch = onClearSearch,
                    onUpToFilterBar = ::focusToolbar,
                    onBackToRail = ::focusToolbar,
                    modifier = Modifier.weight(1f),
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

/** Compact horizontal Level 2 toolbar: `☰ [Category] ⌄`, IMDb rating filter, sort pill, `🔍`. */
@Composable
private fun MonoVodGridToolbar(
    categoryLabel: String,
    ratingFilter: RatingFilterOption,
    sortMode: SortMode,
    fixedOrder: Boolean,
    categoryFocus: FocusRequester,
    filterBarFocus: FocusRequester,
    sortFocus: FocusRequester,
    searchFocus: FocusRequester,
    onOpenCategoryPicker: () -> Unit,
    onLongPressCategory: () -> Unit,
    onOpenSearch: () -> Unit,
    onSelectRating: (RatingFilterOption) -> Unit,
    onOpenSortMenu: () -> Unit,
    onUpToTopBar: () -> Unit,
    onDownToGrid: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpToTopBar(); true }
                    Key.DirectionDown -> { onDownToGrid(); true }
                    else -> false
                }
            }
            .focusGroup(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoVodToolbarPill(
            label = categoryLabel,
            icon = OwnTVIcon.LIST,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenCategoryPicker,
            onLongClick = onLongPressCategory,
            modifier = Modifier.focusRequester(categoryFocus),
        )
        RatingFilterRow(
            selected = ratingFilter,
            onSelected = onSelectRating,
            modifier = Modifier.focusRequester(filterBarFocus),
        )
        Spacer(Modifier.weight(1f))
        MonoVodToolbarTail(
            sortMode = sortMode,
            fixedOrder = fixedOrder,
            sortFocus = sortFocus,
            searchFocus = searchFocus,
            onOpenSortMenu = onOpenSortMenu,
            onOpenSearch = onOpenSearch,
        )
    }
}

/** The toolbar's trailing half: sort pill (or the fixed-order chip) and the search trigger. */
@Composable
private fun MonoVodToolbarTail(
    sortMode: SortMode,
    fixedOrder: Boolean,
    sortFocus: FocusRequester,
    searchFocus: FocusRequester,
    onOpenSortMenu: () -> Unit,
    onOpenSearch: () -> Unit,
) {
    Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (fixedOrder) {
            MonoVodFixedSortChip(label = stringResource(R.string.content_newest_first))
        } else {
            MonoVodSortChip(
                label = monoVodSortLabel(sortMode),
                onClick = onOpenSortMenu,
                modifier = Modifier.focusRequester(sortFocus),
            )
        }
        MonoVodToolbarPill(
            label = stringResource(R.string.common_search),
            icon = OwnTVIcon.SEARCH,
            onClick = onOpenSearch,
            modifier = Modifier.focusRequester(searchFocus),
        )
    }
}

@Composable
private fun MonoVodToolbarPill(
    label: String,
    icon: OwnTVIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: OwnTVIcon? = null,
    onLongClick: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier
            .background(bg, MonoThemeTokens.shapes.pill)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, fg, Modifier.size(15.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (trailingIcon != null) OwnTVIcon(trailingIcon, fg, Modifier.size(13.dp))
    }
}

/**
 * The Level 2 live preview header: focused title (cleaned) or TMDB logo over the feathered contrast
 * halo, one metadata line and a 2-line `TextDirection.Content` synopsis. Debounced like the strip.
 */
@Composable
private fun MonoVodGridHeader(
    hero: MonoVodHeroInfo?,
    categoryLabel: String,
    countText: String,
    height: Dp,
    topPadding: Dp,
) {
    var shown by remember { mutableStateOf(hero) }
    LaunchedEffect(hero) {
        if (hero == null) {
            shown = null
        } else if (shown == null || shown?.id == hero.id) {
            shown = hero
        } else {
            delay(MonoBrowseMetrics.HeroDebounceMs)
            shown = hero
        }
    }
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val active = shown

    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = topPadding, bottom = spacing.sm),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
        ) {
            MonoVodEyebrowRow(categoryLabel, countText)
            if (active != null) {
                Spacer(Modifier.height(spacing.xs))
                MonoVodGridTitle(active)
                Spacer(Modifier.height(4.dp))
                MonoVodGridMetaRow(active)
                val plot = active.overview?.trim()?.takeIf { it.isNotEmpty() }
                if (plot != null) {
                    Spacer(Modifier.height(4.dp))
                    MonoText(
                        text = plot,
                        style = typography.body,
                        color = colors.onSurfaceMuted,
                        maxLines = 2,
                        minLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textDirection = TextDirection.Content,
                        textAlign = TextAlign.Start,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoVodGridTitle(info: MonoVodHeroInfo) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    var logoFailed by remember(info.logoUrl) { mutableStateOf(false) }
    val showLogo = !info.logoUrl.isNullOrBlank() && !logoFailed
    if (showLogo) {
        Box(
            modifier = Modifier.monoLogoContrastHalo(colors.onBackground),
            contentAlignment = Alignment.CenterStart,
        ) {
            AsyncImage(
                model = info.logoUrl,
                contentDescription = info.title,
                contentScale = ContentScale.Fit,
                alignment = Alignment.CenterStart,
                onError = { logoFailed = true },
                modifier = Modifier.heightIn(max = 40.dp).widthIn(max = 300.dp),
            )
        }
    } else {
        MonoText(
            text = info.title,
            style = typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
}

@Composable
private fun MonoVodGridMetaRow(info: MonoVodHeroInfo) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val trailing = remember(info.details) {
        info.details.filter { it.isNotBlank() }.joinToString("  ·  ").westernDigits()
    }
    Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!info.year.isNullOrBlank() || (info.rating != null && info.rating > 0.0)) {
            RatingLabel(
                year = info.year,
                rating = info.rating,
                source = info.ratingSource,
                contentColor = colors.onBackground,
            )
        }
        if (trailing.isNotBlank()) {
            MonoText(
                text = trailing,
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}

/** `Category · N` eyebrow over the header. */
@Composable
private fun MonoVodEyebrowRow(categoryLabel: String, countText: String) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Row(
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = categoryLabel,
            style = typography.meta,
            color = colors.accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (countText.isNotBlank()) {
            MonoText(
                text = "·  ${countText.westernDigits()}",
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
            )
        }
    }
}
