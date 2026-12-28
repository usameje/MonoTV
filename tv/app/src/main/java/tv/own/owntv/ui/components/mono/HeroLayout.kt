package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal val HERO_PROGRESS_HEIGHT = 4.dp
internal val HERO_PROGRESS_TOP_GAP = 12.dp

/** How long focus rests on a card before the hero describes it (hub rows and the Level 2 grid). */
internal const val HERO_FOCUS_REST_MS = 300L

/** The hero image is this much of the screen's height in states 1 and 2; the first row title starts just below it. */
internal const val HERO_HEIGHT_FRACTION = 0.62f

/**
 * State 2 (40dp under the bar, title, rating, facts, overview and two 48dp buttons) does not fit in 62% at the
 * default zoom, so the image may grow to this much before the overview gives up lines.
 */
internal const val HERO_MAX_HEIGHT_FRACTION = 0.75f

/** Compact buttons: 40dp high, content + 20dp each side, never narrower than 140dp. */
internal val HERO_BUTTON_HEIGHT = 40.dp
internal val HERO_BUTTON_MIN_WIDTH = 140.dp
internal val HERO_BUTTON_H_PADDING = 20.dp

/** Page dots sit centred on the hero image's lower edge: 6dp dots, 12dp above the first row. */
internal val HERO_DOTS_SIZE = 6.dp
internal val HERO_DOTS_BOTTOM_GAP = 12.dp

/** From the hero content's lower edge to the hero image's: the dots and a gap either side of them. */
internal val HERO_CONTENT_BOTTOM_INSET = HERO_DOTS_BOTTOM_GAP + HERO_DOTS_SIZE + 12.dp

/** The title logo: at most 32% of the screen's width, inside the fixed title slot, in every state. */
internal const val HERO_LOGO_WIDTH_FRACTION = 0.32f

/** The title slot: logos and text titles live in it, bottom-start aligned, in every state. */
internal val HERO_TITLE_SLOT = 80.dp

/**
 * The text title (no logo) is shown 1.6 times the title style in one line. A longer title shrinks its font
 * down to this fraction of that size to fit, and is truncated only after that.
 */
internal const val HERO_TITLE_SCALE = 1.6f
internal const val HERO_TITLE_MIN_SHRINK = 0.75f

/** The overview's longest, in state 2. */
internal const val HERO_OVERVIEW_MAX_LINES = 3

/** Card focus: the overview's lines. */
internal const val HERO_BROWSE_OVERVIEW_LINES = 2

/** Card focus: the text's lower edge to the first row. */
internal val HERO_BROWSE_ROW_GAP = 16.dp

/**
 * Which of the hero's states owns the focus. [Compact] is state 1 (the top tabs have focus: title, rating,
 * facts, one button), [Expanded] state 2 (a hero button has focus: the overview and both buttons come
 * in above) and [Browse] state 3 (a card has focus: title, rating, facts and a two-line overview).
 */
enum class HeroMode { Compact, Expanded, Browse }

/** The line heights the page is measured with, in dp, at the current font size. */
internal data class HeroLines(
    val heading: Float,
    val title: Float,
    val body: Float,
    val meta: Float,
    val cardTitle: Float,
    val button: Float,
    val tab: Float,
)

/**
 * Where the parts of a [HeroPage] go at one screen height and font size, in dp. "Bottom" values are
 * distances from the bottom of the screen. States 1 and 2 share the row position (the hero image ends at
 * [rowTopExpanded]); the content is anchored to the image's lower edge, so state 2 grows upward.
 * State 3 lifts the rows to [rowTopBrowse].
 */
internal data class HeroLayout(
    val rowTopCompact: Float,
    val rowTopExpanded: Float,
    val rowTopBrowse: Float,
    /** State 2's overview lines (3 at best); state 1 shows none. */
    val overviewLines: Int,
    /** State 3's overview lines (2 at best). */
    val browseOverviewLines: Int,
    /** The hero content's lower edge in states 1 and 2, and in state 3. */
    val contentBottomFeatured: Float,
    val contentBottomBrowse: Float,
    /** The page dots' lower edge, in states 1 and 2. */
    val dotsBottom: Float,
    /** The title slot's height (logo or text title), [HERO_TITLE_SLOT] on the hub. */
    val titleSlot: Float = HERO_TITLE_SLOT.value,
)

/** A row's title and one focused card with what is under it; the row's portrait cards are [poster] tall. */
internal fun focusedRowHeight(lines: HeroLines, poster: Float = CardSizes.homePosterHeight.value): Float {
    val md = MonoSpacing().md.value
    val landscape = CardSizes.landscapeHeight.value + md + lines.cardTitle
    // Channel and home portrait poster cards carry no text below and grow past their edges in focus.
    val scaleGrowth = 1 + (CardSizes.FOCUS_SCALE - 1) / 2
    val channel = CardSizes.channelHeight.value * scaleGrowth
    val homePoster = poster * scaleGrowth
    // Two dp for what rounding to pixels adds.
    return lines.heading + md + max(max(landscape, channel), homePoster) + 2f
}

/** The room held for the title or its logo: the fixed slot, in every state. */
internal fun heroTitleBlock(): Float = HERO_TITLE_SLOT.value

/** Title block, rating chip (the facts line plus 2dp either side), facts and overview. */
internal fun heroTextHeight(lines: HeroLines, titleBlock: Float, descriptionLines: Int): Float {
    val spacing = MonoSpacing()
    val description = if (descriptionLines > 0) spacing.heroFactsToOverview.value + descriptionLines * lines.body else 0f
    // The chip's room is always held, so a rating arriving late never pushes the title into the bar.
    return titleBlock + spacing.heroTitleToRating.value + (lines.meta + 4f) +
        spacing.heroRatingToFacts.value + lines.meta + description
}

/** The top bar's lower edge, from the top of the screen. */
internal fun heroBarHeight(lines: HeroLines): Float {
    val spacing = MonoSpacing()
    return spacing.tvSafeVertical.value + lines.tab + spacing.sm.value * 2
}

/** The two stacked buttons and the overview's gap to them (state 2). */
internal fun heroButtonsHeight(stacked: Boolean): Float {
    val spacing = MonoSpacing()
    val one = HERO_BUTTON_HEIGHT.value
    return spacing.heroOverviewToButtons.value + if (stacked) one * 2 + spacing.heroButtonsGap.value else one
}

/** Card focus: the least row top that keeps a one-line title (no overview) under the top margin. */
private fun browseMinRowTop(screen: Float, lines: HeroLines): Float =
    MonoSpacing().tvSafeVertical.value + heroTextHeight(lines, heroTitleBlock(), 0) + browseUnder()

/** The progress zone and the gap to the row, under the card-focus text. */
private fun browseUnder(): Float = HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + HERO_BROWSE_ROW_GAP.value

/** Card focus: the rows stand about 47% down the screen, higher where that makes room for the next row. */
private const val BROWSE_ROW_TOP_FRACTION = 0.47f

/**
 * Where the rows stand in state 3 when nothing is made room for, on a page whose portrait cards are [poster] tall.
 * The category grid's rows never start above its own.
 */
internal fun browseRestTop(screen: Float, lines: HeroLines, poster: Float = CardSizes.homePosterHeight.value): Float = min(
    max(screen * BROWSE_ROW_TOP_FRACTION, browseMinRowTop(screen, lines)),
    screen - focusedRowHeight(lines, poster) - hintRoom(lines.meta),
)

/** The tallest row of a page as it takes its place: title, card, a landscape card's caption, and the gap under it. */
internal fun fullRowHeight(lines: HeroLines): Float {
    val spacing = MonoSpacing()
    val landscape = CardSizes.landscapeHeight.value + spacing.md.value + lines.cardTitle
    val card = maxOf(landscape, CardSizes.channelHeight.value, CardSizes.homePosterHeight.value)
    // Two dp for what rounding to pixels adds.
    return lines.heading + spacing.md.value + card + spacing.rowGap.value + 2f
}

/** The lowest row top that leaves [PEEK_ALL] of the next row over the hint bar's strip, under any row. */
internal fun peekRowTop(screen: Float, lines: HeroLines): Float =
    screen - hintRoom(lines.meta) - fullRowHeight(lines) - PEEK_ALL.value

/**
 * Non-overlapping geometry for the three states at one screen height and font size. State 2's overview
 * gives up lines (3, 2, 1, none) before the hero image grows past [HERO_HEIGHT_FRACTION]; the content
 * always keeps [MonoSpacing.heroBarGap] under the top bar.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val inset = HERO_CONTENT_BOTTOM_INSET.value

    val title = heroTitleBlock()
    val top = heroBarHeight(lines) + spacing.heroBarGap.value
    fun needed(overview: Int) = top + heroTextHeight(lines, title, overview) + heroButtonsHeight(stacked = true) + inset
    val preferred = screen * HERO_HEIGHT_FRACTION
    val overview = (HERO_OVERVIEW_MAX_LINES downTo 0).firstOrNull { needed(it) <= screen * HERO_MAX_HEIGHT_FRACTION } ?: 0
    // Past the cap (the largest zoom and font sizes) the image grows only as far as the lines left need.
    val rowTopFeatured = max(preferred, needed(overview))

    fun browseText(overview: Int) = spacing.tvSafeVertical.value + heroTextHeight(lines, title, overview) + browseUnder()
    val restTop = browseRestTop(screen, lines)
    val browseOverview = (HERO_BROWSE_OVERVIEW_LINES downTo 0).firstOrNull { browseText(it) <= restTop } ?: 0
    // The text gives up nothing for the next row: without room for both, the rows stay where they are.
    val peekTop = peekRowTop(screen, lines)
    val rowTopBrowse = if (browseText(browseOverview) <= peekTop) min(restTop, peekTop) else restTop

    return HeroLayout(
        rowTopCompact = rowTopFeatured,
        rowTopExpanded = rowTopFeatured,
        rowTopBrowse = rowTopBrowse,
        overviewLines = overview,
        browseOverviewLines = browseOverview,
        contentBottomFeatured = screen - rowTopFeatured + inset,
        contentBottomBrowse = screen - rowTopBrowse + HERO_BROWSE_ROW_GAP.value,
        dotsBottom = screen - rowTopFeatured + HERO_DOTS_BOTTOM_GAP.value,
    )
}

/** [heroLayout] for this [screen] height, with the line heights the text really gets. */
@Composable
internal fun rememberHeroLayout(screen: Dp): HeroLayout = heroLayout(screen.value, rememberHeroLines())

/** The line heights the text really gets at the current font size, in dp. */
@Composable
internal fun rememberHeroLines(): HeroLines {
    val density = LocalDensity.current
    val type = MonoThemeTokens.typography
    // Text rounds each line up to whole pixels.
    fun line(style: TextStyle) = with(density) { ceil(style.lineHeight.toPx()).toDp().value }
    return HeroLines(
        heading = line(type.heading),
        title = line(type.title),
        body = line(type.body),
        meta = line(type.meta),
        cardTitle = line(type.cardTitle),
        button = line(type.button),
        tab = line(type.label),
    )
}

/**
 * State 3 on a page whose top bar stays visible (the Level 2 grid): the hub's layout, with the title slot
 * [MonoSpacing.heroBarGap] under the bar (the hub hero's gap, so a logo never touches the tabs) and
 * [MonoSpacing.rowGap] (the hub's gap before a row title) from the text block to the rows. When [below] (what the page puts under the text: the
 * heading, the toolbar, one focused card row) would not fit on the [screen], the hero gives way, never the
 * gaps: first the title slot shrinks to one text-title line (logos with it), then the overview gives up
 * lines (2, 1, none). The rows never start higher than [browseRestTop].
 */
internal fun heroLayoutUnderBar(screen: Float, lines: HeroLines, below: Float): HeroLayout {
    val base = heroLayout(screen, lines)
    val restTop = browseRestTop(screen, lines, CardSizes.gridPosterHeight.value)
    val spacing = MonoSpacing()
    val textTop = heroBarHeight(lines) + spacing.heroBarGap.value
    val toRows = spacing.rowGap.value
    val fullSlot = heroTitleBlock()
    val compactSlot = min(fullSlot, lines.title * HERO_TITLE_SCALE)
    fun rowTop(slot: Float, overview: Int) = max(
        restTop,
        textTop + heroTextHeight(lines, slot, overview) + HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + toRows,
    )
    val choices = listOf(fullSlot to HERO_BROWSE_OVERVIEW_LINES) +
        (HERO_BROWSE_OVERVIEW_LINES downTo 0).map { compactSlot to it }
    val (slot, overview) = choices.firstOrNull { (slot, lines) -> rowTop(slot, lines) + below <= screen } ?: choices.last()
    val top = rowTop(slot, overview)
    return base.copy(
        rowTopBrowse = top,
        browseOverviewLines = overview,
        contentBottomBrowse = screen - top + toRows,
        titleSlot = slot,
    )
}

internal val LocalHeroLayout = compositionLocalOf<HeroLayout> { error("Only inside a HeroPage") }

/** The state the page is in; the hero's lines and buttons follow it. */
internal val LocalHeroMode = compositionLocalOf { HeroMode.Compact }

/** The overview's lines in [mode]: none in state 1. */
internal fun HeroLayout.overviewLines(mode: HeroMode): Int = when (mode) {
    HeroMode.Compact -> 0
    HeroMode.Expanded -> overviewLines
    HeroMode.Browse -> browseOverviewLines
}

/** The hero content's lower edge, from the bottom of the screen, in [mode]. */
internal fun HeroLayout.contentBottom(mode: HeroMode): Float =
    if (mode == HeroMode.Browse) contentBottomBrowse else contentBottomFeatured

/** The row area's top, from the top of the screen, in [mode]. */
internal fun HeroLayout.rowTop(mode: HeroMode): Float = when (mode) {
    HeroMode.Compact -> rowTopCompact
    HeroMode.Expanded -> rowTopExpanded
    HeroMode.Browse -> rowTopBrowse
}
