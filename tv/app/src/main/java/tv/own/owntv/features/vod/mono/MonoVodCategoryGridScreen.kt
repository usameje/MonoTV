package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.grid.LazyGridState
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.formatRatingThreshold
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
 * Full-width, zero side rail, on the dark page with the focused title's picture on its end side: the always-visible `TabBar`, a
 * `Title · N` line, a fixed-height text-only focus info header (title or logo, rating badge, facts,
 * 2-line overview), one start-aligned pill row (category picker, `Filter & sort`, `Search`) and a
 * 6-column 2:3 paged poster grid.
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

    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    // The focused title's picture and text follow the card together, after the usual rest.
    val shown = rememberRestedHero(if (ui.items.itemCount > 0 && !ui.sealed) ui.hero else null)
    Box(modifier.fillMaxSize().background(colors.background)) {
        // The picture sits on the end side of the top of the page and dissolves into MonoTV's own page
        // colour (start-side and bottom scrims), so the text side stays readable.
        MonoVodHeroBackdrop(
            hero = shown,
            topBarVisible = true,
            fadeBottom = true,
            modifier = Modifier.align(Alignment.TopEnd).fillMaxWidth(0.6f).fillMaxHeight(0.62f),
        )
        Column(Modifier.fillMaxSize()) {
            // Always visible on this page (the hub keeps its auto-hiding bar).
            Box(Modifier.fillMaxWidth().padding(top = spacing.tvSafeVertical)) { monoBrowse.topBar() }
            Column(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = spacing.tvSafeHorizontal)
                    .onFocusChanged { contentFocused = it.hasFocus },
            ) {
                MonoGridTitleLine(ui.categoryLabel, ui.countText)
                if (ui.items.itemCount > 0 && !ui.sealed) MonoFocusInfo(shown)
                Spacer(Modifier.height(spacing.sm))
                MonoVodGridToolbar(ui, actions, focus, onUpToTopBar = monoBrowse.onFocusBar)
                Spacer(Modifier.height(spacing.sm))
                MonoVodPosterGrid(ui, cards, actions, focus, Modifier.weight(1f))
            }
        }
    }
}

/** [hero] after it has rested on one title for the debounce (the first one, and a cleared one, at once). */
@Composable
private fun rememberRestedHero(hero: MonoVodHeroInfo?): MonoVodHeroInfo? {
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
    return shown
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
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T : Any> MonoVodGridToolbar(
    ui: MonoGridUi<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    onUpToTopBar: () -> Unit,
) {
    FlowRow(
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
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
    ) {
        MonoVodToolbarPill(
            label = ui.categoryLabel,
            icon = OwnTVIcon.LIST,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = actions.onOpenCategoryPicker,
            onLongClick = actions.onLongPressCategory,
            modifier = Modifier.widthIn(max = 340.dp).focusRequester(focus.category),
        )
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
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (trailingIcon != null) OwnTVIcon(trailingIcon, fg, Modifier.size(13.dp))
    }
}

/**
 * Page title and item count on one small line, start-aligned: `All movies · 69164` (RTL: `كل الأفلام · 69164`).
 * Three separate texts in a row, so the row's direction orders them and the dot never lands at the end.
 */
@Composable
private fun MonoGridTitleLine(title: String, countText: String) {
    val colors = MonoThemeTokens.colors
    val style = MonoThemeTokens.typography.meta
    Row(
        Modifier.fillMaxWidth().padding(top = MonoThemeTokens.spacing.xs, bottom = MonoThemeTokens.spacing.xs),
        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = title,
            style = style,
            color = colors.onBackground,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (countText.isNotBlank()) {
            MonoText("·", style = style, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(
                text = countText.westernDigits(),
                style = style,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
    }
}

/**
 * The focus info header: text only. Title (or logo), rating badge, one facts line, a short overview.
 * Fixed height ([focusInfoHeightDp]) and clipped, so nothing paints outside it at any font scale;
 * it follows the focused card after the usual debounce.
 */
@Composable
private fun MonoFocusInfo(active: MonoVodHeroInfo?) {
    val fontScale = LocalDensity.current.fontScale
    val lines = focusInfoOverviewLines(fontScale)
    val type = MonoThemeTokens.typography
    val spacing = MonoThemeTokens.spacing
    val density = LocalDensity.current
    // Sized from the real line heights, so an overview line (Arabic dots and descenders included) always
    // has its whole line; the clip is only the backstop.
    val height = with(density) {
        fun lineDp(style: androidx.compose.ui.text.TextStyle): Float =
            (if (style.lineHeight.isSp) style.lineHeight.toDp() else (style.fontSize * 1.4f).toDp()).value
        focusInfoHeightDp(
            titleLine = maxOf(lineDp(type.title), 36f),
            metaLine = lineDp(type.meta),
            bodyLine = lineDp(type.body),
            overviewLines = lines,
            gaps = (spacing.heroTitleToRating + spacing.heroRatingToFacts + spacing.heroFactsToOverview).value,
        )
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(height.dp)
            .clipToBounds(),
        contentAlignment = Alignment.TopStart,
    ) {
        if (active != null) {
            Column(Modifier.widthIn(max = 640.dp)) {
                MonoVodGridTitle(active)
                HeroFacts(active.rating, active.ratingSource, active.details, ageRating = active.ageRating)
                val plot = active.overview?.trim()?.takeIf { it.isNotEmpty() }
                if (plot != null && lines > 0) {
                    Spacer(Modifier.height(spacing.heroFactsToOverview))
                    MonoText(
                        text = plot,
                        style = type.body,
                        color = MonoThemeTokens.colors.onSurfaceMuted,
                        maxLines = lines,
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
    var logoFailed by remember(info.logoUrl) { mutableStateOf(false) }
    val showLogo = !info.logoUrl.isNullOrBlank() && !logoFailed
    if (showLogo) {
        AsyncImage(
            model = info.logoUrl,
            contentDescription = info.title,
            contentScale = ContentScale.Fit,
            alignment = Alignment.CenterStart,
            onError = { logoFailed = true },
            modifier = Modifier.heightIn(max = 36.dp).widthIn(max = 280.dp),
        )
    } else {
        MonoText(
            text = info.title,
            style = MonoThemeTokens.typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
}
