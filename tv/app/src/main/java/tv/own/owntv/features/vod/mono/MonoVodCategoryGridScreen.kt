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
import androidx.paging.compose.LazyPagingItems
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
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoLogoContrastHalo
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingFilterRow
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/** What Level 2 shows. */
internal class MonoGridUi<T : Any>(
    val series: Boolean,
    val categoryLabel: String,
    val countText: String,
    val sealed: Boolean,
    val searchQuery: String,
    val ratingFilter: RatingFilterOption,
    val sortMode: SortMode,
    val fixedOrder: Boolean,
    val hero: MonoVodHeroInfo?,
    val gridState: LazyGridState,
    val restoreCardId: Long?,
    val hasAnyModal: Boolean,
    val chNavEnabled: Boolean,
    val chNavUpSkip: Int,
    val chNavDownSkip: Int,
    val items: LazyPagingItems<T>,
    val focusSort: Boolean,
)

/** What Level 2 can ask for. */
internal class MonoGridActions<T>(
    val onFocused: (T) -> Unit,
    val onClick: (T) -> Unit,
    val onLongClick: (T) -> Unit,
    val onConsumedRestore: () -> Unit,
    val onOpenCategoryPicker: () -> Unit,
    val onLongPressCategory: () -> Unit,
    val onOpenSearch: () -> Unit,
    val onSelectRating: (RatingFilterOption) -> Unit,
    val onOpenSortMenu: () -> Unit,
    val onUnlockSealed: () -> Unit,
    val onResetRatingFilter: () -> Unit,
    val onClearSearch: () -> Unit,
    val onBackToHub: () -> Unit,
    val onConsumedFocusSort: () -> Unit,
)

/** Where focus can go inside Level 2. */
internal class MonoGridFocus {
    val category = FocusRequester()
    val filterBar = FocusRequester()
    val sort = FocusRequester()
    val search = FocusRequester()
    val firstItem = FocusRequester()
    val restore = FocusRequester()

    fun toToolbar(): Boolean {
        if (runCatching { category.requestFocus() }.getOrDefault(false)) return true
        return runCatching { filterBar.requestFocus() }.getOrDefault(false)
    }

    fun toGridOrToolbar(): Boolean {
        if (runCatching { firstItem.requestFocus() }.getOrDefault(false)) return true
        return toToolbar()
    }
}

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
    ui: MonoGridUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var contentFocused by remember { mutableStateOf(false) }
    val focus = remember { MonoGridFocus() }
    GridFocusEffects(ui, cards, actions, focus, onEntryHook)

    // Back unwinds: modal -> grid -> hub (the modals close themselves first through their own handlers).
    BackHandler(enabled = contentFocused && !ui.hasAnyModal) { actions.onBackToHub() }

    BoxWithConstraints(modifier.fillMaxSize().background(MonoThemeTokens.colors.background)) {
        val headerHeight = (maxHeight * 0.32f).coerceIn(150.dp, 196.dp)
        MonoVodHeroBackdrop(hero = ui.hero, topBarVisible = !contentFocused, modifier = Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize()) {
            val safeTop = MonoThemeTokens.spacing.tvSafeVertical
            MonoVodGridHeader(
                hero = ui.hero,
                categoryLabel = ui.categoryLabel,
                countText = ui.countText,
                height = headerHeight,
                topPadding = if (contentFocused) safeTop else safeTop + 40.dp,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = MonoThemeTokens.spacing.tvSafeHorizontal)
                    .onFocusChanged { contentFocused = it.hasFocus },
            ) {
                MonoVodGridToolbar(ui, actions, focus, onUpToTopBar = monoBrowse.onFocusBar)
                Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
                MonoVodPosterGrid(ui, cards, actions, focus, Modifier.weight(1f))
            }
        }
        GridTopBar(monoBrowse, visible = !contentFocused)
    }
}

@Composable
private fun GridTopBar(monoBrowse: MonoBrowseHost, visible: Boolean) {
    val alpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = ownTvTween(MonoBrowseMetrics.TopBarFadeMs),
        label = "mono_vod_grid_top_bar",
    )
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = MonoThemeTokens.spacing.tvSafeVertical)
            .graphicsLayer { this.alpha = alpha },
    ) {
        monoBrowse.topBar()
    }
}

/** The tab-bar entry hook, and focus back on the card Details or the player was opened from. */
@Composable
private fun <T : Any> GridFocusEffects(
    ui: MonoGridUi<T>,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
) {
    val items = ui.items
    LaunchedEffect(ui.focusSort, ui.hasAnyModal) {
        if (!ui.focusSort || ui.hasAnyModal) return@LaunchedEffect
        repeat(10) {
            withFrameNanos { }
            if (runCatching { focus.sort.requestFocus() }.getOrDefault(false)) {
                actions.onConsumedFocusSort()
                return@LaunchedEffect
            }
        }
        actions.onConsumedFocusSort()
    }
    DisposableEffect(onEntryHook, items.itemCount, ui.sealed) {
        onEntryHook?.invoke { focus.toGridOrToolbar() }
        onDispose { onEntryHook?.invoke(null) }
    }
    LaunchedEffect(ui.restoreCardId, items.itemCount) {
        val targetId = ui.restoreCardId ?: return@LaunchedEffect
        if (items.itemCount == 0) return@LaunchedEffect
        val idx = items.itemSnapshotList.items.indexOfFirst { cards.id(it) == targetId }
        if (idx >= 0) runCatching { ui.gridState.scrollToItem(idx) }
        repeat(10) {
            withFrameNanos { }
            if (runCatching { focus.restore.requestFocus() }.getOrDefault(false)) {
                actions.onConsumedRestore()
                return@LaunchedEffect
            }
            delay(40)
        }
        runCatching { focus.firstItem.requestFocus() }
        actions.onConsumedRestore()
    }
}

/** Compact horizontal Level 2 toolbar: `☰ [Category] ⌄`, IMDb rating filter, sort pill, `🔍`. */
@Composable
private fun <T : Any> MonoVodGridToolbar(
    ui: MonoGridUi<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    onUpToTopBar: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpToTopBar(); true }
                    Key.DirectionDown -> { focus.toGridOrToolbar(); true }
                    else -> false
                }
            }
            .focusGroup(),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoVodToolbarPill(
            label = ui.categoryLabel,
            icon = OwnTVIcon.LIST,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = actions.onOpenCategoryPicker,
            onLongClick = actions.onLongPressCategory,
            modifier = Modifier.focusRequester(focus.category),
        )
        MonoText(
            text = stringResource(R.string.browse_filter_label),
            style = MonoThemeTokens.typography.meta,
            color = MonoThemeTokens.colors.onSurfaceMuted,
            maxLines = 1,
        )
        RatingFilterRow(
            selected = ui.ratingFilter,
            onSelected = actions.onSelectRating,
            modifier = Modifier.focusRequester(focus.filterBar),
        )
        Spacer(Modifier.weight(1f))
        MonoVodToolbarTail(
            sortMode = ui.sortMode,
            fixedOrder = ui.fixedOrder,
            sortFocus = focus.sort,
            searchFocus = focus.search,
            onOpenSortMenu = actions.onOpenSortMenu,
            onOpenSearch = actions.onOpenSearch,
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
                label = stringResource(R.string.browse_sort_label, monoVodSortLabel(sortMode)),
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
            if (active != null) MonoVodGridFacts(active)
        }
    }
}

/** Title or logo, the facts, a two-line synopsis, then the rating. */
@Composable
private fun MonoVodGridFacts(info: MonoVodHeroInfo) {
    val colors = MonoThemeTokens.colors
    Spacer(Modifier.height(MonoThemeTokens.spacing.xs))
    MonoVodGridTitle(info)
    Spacer(Modifier.height(4.dp))
    MonoVodGridMetaRow(info)
    val plot = info.overview?.trim()?.takeIf { it.isNotEmpty() }
    if (plot != null) {
        Spacer(Modifier.height(4.dp))
        MonoText(
            text = plot,
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            maxLines = 2,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
    if (info.rating != null) {
        Spacer(Modifier.height(4.dp))
        RatingLabel(year = null, rating = info.rating, source = info.ratingSource, contentColor = colors.onBackground)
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
    val line = remember(info.details) { info.details.joinToString("  ·  ").westernDigits() }
    MonoText(
        text = line,
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDirection = TextDirection.Content,
    )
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
