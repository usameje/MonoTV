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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.paging.compose.LazyPagingItems
import androidx.compose.ui.draw.clipToBounds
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
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.monoLogoContrastHalo
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.formatRatingThreshold
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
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
    val hero: MonoVodHeroInfo?,
    val gridState: LazyGridState,
    val restoreCardId: Long?,
    val hasAnyModal: Boolean,
    val chNavEnabled: Boolean,
    val chNavUpSkip: Int,
    val chNavDownSkip: Int,
    val items: LazyPagingItems<T>,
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
    val onOpenFilterSort: () -> Unit,
    val onUnlockSealed: () -> Unit,
    val onResetRatingFilter: () -> Unit,
    val onClearSearch: () -> Unit,
    val onBackToHub: () -> Unit,
)

/** Where focus can go inside Level 2. */
internal class MonoGridFocus {
    val category = FocusRequester()
    val filterSort = FocusRequester()
    val search = FocusRequester()
    val firstItem = FocusRequester()
    val restore = FocusRequester()

    fun toToolbar(): Boolean {
        if (runCatching { category.requestFocus() }.getOrDefault(false)) return true
        return runCatching { filterSort.requestFocus() }.getOrDefault(false)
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
        val headerHeight = (maxHeight * 0.32f).coerceIn(180.dp, 212.dp)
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
    DisposableEffect(onEntryHook, items.itemCount, ui.sealed) {
        onEntryHook?.invoke { focus.toGridOrToolbar() }
        onDispose { onEntryHook?.invoke(null) }
    }
    // Back from Details or the player: scroll the card into the grid once; it takes focus itself when it is
    // placed (restoreFocusWhenPlaced in the grid). If it is gone (unfavourited, filtered out) one timer
    // hands focus to the first card.
    LaunchedEffect(ui.restoreCardId, items.itemCount) {
        val targetId = ui.restoreCardId ?: return@LaunchedEffect
        if (items.itemCount == 0) return@LaunchedEffect
        val idx = items.itemSnapshotList.items.indexOfFirst { cards.id(it) == targetId }
        if (idx >= 0) runCatching { ui.gridState.scrollToItem(idx) }
    }
    RestoreGiveUp(pending = ui.restoreCardId != null) {
        runCatching { focus.firstItem.requestFocus() }
        actions.onConsumedRestore()
    }
}

/** Compact horizontal Level 2 toolbar: `☰ [Category] ⌄` at the start, `Filter & sort` and `🔍` at the end. */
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
        Spacer(Modifier.weight(1f))
        MonoVodToolbarPill(
            label = filterSortLabel(ui.ratingFilter),
            icon = OwnTVIcon.FILTER,
            onClick = actions.onOpenFilterSort,
            modifier = Modifier.focusRequester(focus.filterSort),
        )
        MonoVodToolbarPill(
            label = stringResource(R.string.common_search),
            icon = OwnTVIcon.SEARCH,
            onClick = actions.onOpenSearch,
            modifier = Modifier.focusRequester(focus.search),
        )
    }
}

/** `Filter & sort`, or `Filter & sort · 7.0+` while a minimum rating is on, so a hidden filter never surprises. */
@Composable
private fun filterSortLabel(rating: RatingFilterOption): String {
    val minimum = rating.minimumRatingX10 ?: return stringResource(R.string.browse_filter_sort)
    return stringResource(R.string.browse_filter_sort_active, formatRatingThreshold(minimum).westernDigits())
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
            style = MonoThemeTokens.typography.button.control(),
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

    // What fits between the tab bar and the toolbar sets how much overview shows; the clip is the backstop,
    // as MonoText paints past its bounds.
    val overviewLines = gridHeaderOverviewLines((height - topPadding - spacing.sm).value)
    Box(
        Modifier
            .fillMaxWidth()
            .height(height)
            .clipToBounds()
            .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = topPadding, bottom = spacing.sm),
        contentAlignment = Alignment.BottomStart,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 560.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Bottom,
        ) {
            MonoVodEyebrowRow(categoryLabel, countText)
            if (active != null) MonoVodGridFacts(active, overviewLines)
        }
    }
}

/** Title or logo, the facts, a two-line synopsis, then the rating. */
@Composable
private fun MonoVodGridFacts(info: MonoVodHeroInfo, overviewLines: Int) {
    val colors = MonoThemeTokens.colors
    Spacer(Modifier.height(MonoThemeTokens.spacing.xs))
    MonoVodGridTitle(info)
    HeroFacts(info.rating, info.ratingSource, info.details, ageRating = info.ageRating)
    val plot = info.overview?.trim()?.takeIf { it.isNotEmpty() }
    if (plot != null && overviewLines > 0) {
        Spacer(Modifier.height(MonoThemeTokens.spacing.heroFactsToOverview))
        MonoText(
            text = plot,
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            maxLines = overviewLines,
            minLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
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
