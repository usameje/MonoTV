package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.BackdropHero
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.HeroLayout
import tv.own.owntv.ui.components.mono.HeroMode
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.heroLayoutUnderBar
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.rememberRestedTitle
import tv.own.owntv.ui.components.mono.rowTop
import tv.own.owntv.ui.shared.components.MonoCountBadge
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.formatRatingThreshold
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What Level 2 shows. */
internal class MonoGridUi<T : Any>(
    val series: Boolean,
    /** The list is My List: empty, it says how to fill it. */
    val myList: Boolean,
    val categoryLabel: CategoryLabel,
    /** The list's size, shown in a badge by the section title; null hides it (a locked category). */
    val count: Int?,
    val sealed: Boolean,
    val searchQuery: String,
    val ratingFilter: RatingFilterOption,
    val gridState: LazyGridState,
    val restore: MonoVodRestore.Grid?,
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

    /** The place whose card takes focus back as soon as it is on screen (Back from Details or the player). */
    var returnTo by mutableStateOf<Int?>(null)

    /** The card with focus. It outlives a card that left the list, which is how the grid knows it lost it. */
    var card: MonoVodRestore.Grid? = null

    /** A focused card that left the list or moved out of view: focus goes to it, or to the one nearest its place. */
    var lost by mutableStateOf<MonoVodRestore.Grid?>(null)

    /** The focused pill's centre, in window pixels. */
    var pillCenterX: Float? = null

    /** Set by the loaded grid: focus the card under a window x in the first row on screen. */
    var cardUnder: ((Float) -> Boolean)? = null

    /** Down from a pill: the card right below it, else the first card. */
    fun toCardBelow(): Boolean {
        val x = pillCenterX
        val under = cardUnder
        if (x != null && under != null && under(x)) return true
        return toGridOrToolbar()
    }

    /**
     * Up from the first card row: the pill nearest above [column] of [columns]. The start half sits under
     * the category pill, the last column under Search, the rest of the end half under Filter & sort.
     */
    fun toPillAbove(column: Int, columns: Int): Boolean {
        val target = when {
            columns > 1 && column == columns - 1 -> search
            column >= columns / 2 && columns > 1 -> filterSort
            else -> category
        }
        if (runCatching { target.requestFocus() }.getOrDefault(false)) return true
        return toToolbar()
    }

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
 * The hub's own page: its full-bleed `BackdropHero` in the card-focus state (same picture, scrims, text,
 * rest before it follows focus), with no hero buttons. Under it the always-visible `TabBar` on top, then,
 * where the hub's first row starts, the section title with a count badge, one start-aligned pill row
 * (category picker, `Filter & sort`, `Search`) and a paged grid of the hub's poster cards.
 *
 * D-pad: Up from the grid's first row lands on the toolbar; Up from the toolbar goes to the top
 * `TabBar`; Down from the toolbar enters the grid. Back (no modal open) unwinds to the Level 1 hub.
 */
@Composable
internal fun <T : Any> MonoVodCategoryGridScreen(
    monoBrowse: MonoBrowseHost,
    ui: MonoGridUi<T>,
    /** The focused title's header; read by the hero alone, so a focus step redraws no card. */
    hero: @Composable () -> MonoVodHeroInfo?,
    cards: MonoCardTraits<T>,
    actions: MonoGridActions<T>,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    var contentFocused by remember { mutableStateOf(false) }
    val focus = remember { MonoGridFocus() }
    val hints = remember { MonoHintState() }
    GridFocusEffects(ui, cards, actions, focus, onEntryHook)

    // Back unwinds: modal -> grid -> hub (the modals close themselves first through their own handlers).
    BackHandler(enabled = contentFocused && !ui.hasAnyModal) { actions.onBackToHub() }

    val spacing = MonoThemeTokens.spacing
    val items = ui.items
    val hasTitles = items.itemCount > 0 && !ui.sealed
    // Empty, locked or failed: no hero, so the empty state gets the room under the bar.
    val noHero = ui.sealed || (items.itemCount == 0 && items.loadState.refresh !is LoadState.Loading)
    BoxWithConstraints(modifier.fillMaxSize()) {
        val lines = rememberHeroLines()
        // Cards fill the width between the hub rows' start and end padding, at about the grid's own card size.
        val fit = remember(maxWidth) {
            gridFit(
                available = (maxWidth - spacing.tvSafeHorizontal * 2).value,
                wanted = CardSizes.gridPosterWidth.value,
                gap = spacing.lg.value,
            )
        }
        val layout = remember(maxHeight, lines, fit) {
            heroLayoutUnderBar(maxHeight.value, lines, gridBelowHeroDp(lines, fit.cardHeight))
        }
        val contentTop = if (noHero) heroBarHeight(lines) + spacing.sm.value else layout.rowTop(HeroMode.Browse)
        GridHero(hero, hasTitles, layout)
        // The shell's bar stays over this page (the hub sends it away).
        Column(
            Modifier
                .fillMaxSize()
                .padding(top = contentTop.dp, bottom = rememberHintRoom())
                .onFocusChanged { contentFocused = it.hasFocus },
        ) {
            // One row: the category pill is the page title, Filter & sort and Search at the end.
            MonoVodGridToolbar(ui, actions, focus, onUpToTopBar = monoBrowse.onFocusBar)
            // The grid's own top padding (xl) is the gap from the pills to the cards.
            CompositionLocalProvider(LocalMonoHint provides hints) {
                MonoVodPosterGrid(ui, cards, actions, focus, fit, Modifier.weight(1f))
            }
        }
        MonoHintBar(hints.hint.takeUnless { ui.hasAnyModal }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
}

/** The focused title's picture and text follow the card after the hub's rest. */
@Composable
private fun GridHero(hero: @Composable () -> MonoVodHeroInfo?, hasTitles: Boolean, layout: HeroLayout) {
    // The first title, a cleared one and new facts of the title shown at once.
    val info = if (hasTitles) hero() else null
    val shown = rememberRestedTitle(info?.id, info, firstAtOnce = true)
    val content = remember(shown) { shown?.toHeroContent() ?: NO_HERO }
    BackdropHero(content = content, layout = layout, mode = HeroMode.Browse, modifier = Modifier.fillMaxSize())
}

/** No title to describe: the page colour only, never the last category's picture. */
private val NO_HERO = HeroContent(title = String(), backdrop = null)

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
    // Back from Details or the player: scroll the card into the grid; it takes focus itself when it is placed
    // (restoreFocusWhenPlaced in the grid). If it is gone (unfavourited, filtered out) the one now nearest to
    // its place does. A place not loaded yet is scrolled to, which reads it. One timer ends the wait.
    val pending = ui.restore ?: focus.lost
    LaunchedEffect(pending, items) {
        focus.returnTo = null
        val target = pending ?: return@LaunchedEffect
        snapshotFlow { items.itemSnapshotList.run { gridPlace(target, this.items.map(cards.id), placeholdersBefore, size) } }
            .filterNotNull()
            .distinctUntilChanged()
            .collect { place ->
                runCatching { ui.gridState.scrollToItem(place.index) }
                focus.returnTo = place.index.takeIf { place.loaded }
            }
    }
    FollowFocusedCard(ui, cards, focus)
    RestoreGiveUp(pending = pending != null) {
        focus.lost = null
        focus.card = null
        if (focus.cardUnder?.invoke(0f) != true) runCatching { focus.firstItem.requestFocus() }
        actions.onConsumedRestore()
    }
}

/**
 * The grid's one header row. At the start, the category pill is the page title: `☰ [Category] [count] ⌄`
 * (the name ellipsizes, the badge never does). At the end, `Filter & sort` and `Search`. All three share the
 * tallest pill's height. Left/Right cross the empty space between the two groups; Up goes to the `TabBar`;
 * Down enters the grid.
 */
@Composable
private fun <T : Any> MonoVodGridToolbar(
    ui: MonoGridUi<T>,
    actions: MonoGridActions<T>,
    focus: MonoGridFocus,
    onUpToTopBar: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .padding(horizontal = spacing.tvSafeHorizontal)
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpToTopBar(); true }
                    Key.DirectionDown -> { focus.toCardBelow(); true }
                    else -> false
                }
            }
            .focusGroup(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoVodToolbarPill(
            label = ui.categoryLabel.name,
            badge = ui.categoryLabel.detail,
            icon = OwnTVIcon.LIST,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            count = ui.count,
            onClick = actions.onOpenCategoryPicker,
            onLongClick = actions.onLongPressCategory,
            // Measured after the end pills, so a long name gives way to them, never the other way round.
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxHeight()
                .focusRequester(focus.category)
                .pillAnchor(focus)
                .focusProperties { end = focus.filterSort },
        )
        Spacer(Modifier.width(spacing.lg))
        Row(Modifier.fillMaxHeight(), horizontalArrangement = Arrangement.spacedBy(spacing.sm)) {
            MonoVodToolbarPill(
                label = filterSortLabel(ui.ratingFilter),
                icon = OwnTVIcon.FILTER,
                onClick = actions.onOpenFilterSort,
                modifier = Modifier
                    .fillMaxHeight()
                    .focusRequester(focus.filterSort)
                    .pillAnchor(focus)
                    .focusProperties { start = focus.category },
            )
            MonoVodToolbarPill(
                label = stringResource(R.string.common_search),
                icon = OwnTVIcon.SEARCH,
                onClick = actions.onOpenSearch,
                modifier = Modifier.fillMaxHeight().focusRequester(focus.search).pillAnchor(focus),
            )
        }
    }
}

/** Keeps [MonoGridFocus.pillCenterX] on this pill's centre while it has focus. */
private fun Modifier.pillAnchor(focus: MonoGridFocus): Modifier = composed {
    val anchor = remember { PillAnchor() }
    onGloballyPositioned {
        anchor.centerX = it.boundsInWindow().center.x
        if (anchor.focused) focus.pillCenterX = anchor.centerX
    }.onFocusChanged {
        anchor.focused = it.hasFocus
        if (it.hasFocus) focus.pillCenterX = anchor.centerX
    }
}

private class PillAnchor {
    var centerX = 0f
    var focused = false
}

/** `Filter & sort`, or `Filter & sort · 7.0+` while a minimum rating is on, so a hidden filter never surprises. */
@Composable
private fun filterSortLabel(rating: RatingFilterOption): String {
    val minimum = rating.minimumRatingX10 ?: return stringResource(R.string.browse_filter_sort)
    return stringResource(R.string.browse_filter_sort_active, formatRatingThreshold(minimum).westernDigits())
}

/** Wider than any name but the longest; those end in an ellipsis. */
private val PILL_MAX_WIDTH = 480.dp

/**
 * The pill of a page's toolbar row: the grid's, the Live page's, and the series page's season and sort pickers.
 * [marked] is the one whose list is on show: its fill is a little lighter. No outline and no colour of its own,
 * so it is never taken for the focused one.
 */
@Composable
internal fun MonoVodToolbarPill(
    label: String,
    icon: OwnTVIcon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailingIcon: OwnTVIcon? = null,
    /** What tells the category apart from an equal name, right after the label. */
    badge: String? = null,
    /** The list's size in a `MonoCountBadge` after the label; it is never cut, the label ellipsizes first. */
    count: Int? = null,
    onLongClick: (() -> Unit)? = null,
    marked: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else if (marked) colors.buttonFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        modifier
            // In a row that scrolls the width has no end, and the label would get none of it.
            .widthIn(max = PILL_MAX_WIDTH)
            .background(bg, MonoThemeTokens.shapes.medium)
            .then(if (marked) Modifier.semantics { selected = true } else Modifier)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, fg, Modifier.size(15.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button.control(),
            color = fg,
            modifier = Modifier.weight(1f, fill = false),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        if (badge != null) MonoTechBadge(badge, onFocusFill = focused)
        if (count != null) MonoCountBadge(count, focused)
        if (trailingIcon != null) OwnTVIcon(trailingIcon, fg, Modifier.size(13.dp))
    }
}
