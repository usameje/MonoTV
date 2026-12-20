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

/** The hero image is this much of the screen's height in states 1 and 2; the first row title starts just below it. */
internal const val HERO_HEIGHT_FRACTION = 0.62f

/**
 * State 2 (40dp under the bar, title, rating, facts, overview and two 48dp buttons) does not fit in 62% at the
 * default zoom, so the image may grow to this much before the overview gives up lines.
 */
internal const val HERO_MAX_HEIGHT_FRACTION = 0.72f

/** Compact buttons: 48dp high, content + 24dp each side, never narrower than 160dp. */
internal val HERO_BUTTON_HEIGHT = 48.dp
internal val HERO_BUTTON_MIN_WIDTH = 160.dp
internal val HERO_BUTTON_H_PADDING = 24.dp

/** Page dots sit centred on the hero image's lower edge: 6dp dots, 12dp above the first row. */
internal val HERO_DOTS_SIZE = 6.dp
internal val HERO_DOTS_BOTTOM_GAP = 12.dp

/** From the hero content's lower edge to the hero image's: the dots and a gap either side of them. */
internal val HERO_CONTENT_BOTTOM_INSET = HERO_DOTS_BOTTOM_GAP + HERO_DOTS_SIZE + 12.dp

/** The title logo: at most 32% of the screen's width and 22% of the hero's height, in every state. */
internal const val HERO_LOGO_WIDTH_FRACTION = 0.32f
internal const val HERO_LOGO_HEIGHT_FRACTION = 0.22f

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
    /** The row's title and one focused card with what is under it. */
    val rowBlockHeight: Float,
    /** The hero content's lower edge in states 1 and 2, and in state 3. */
    val contentBottomFeatured: Float,
    val contentBottomBrowse: Float,
    /** The page dots' lower edge, in states 1 and 2. */
    val dotsBottom: Float,
)

/** A row's title and one focused card with what is under it. */
internal fun focusedRowHeight(lines: HeroLines): Float {
    val md = MonoSpacing().md.value
    val landscape = CardSizes.landscapeHeight.value + md + lines.cardTitle
    // Channel and home portrait poster cards carry no text below and grow past their edges in focus.
    val scaleGrowth = 1 + (CardSizes.FOCUS_SCALE - 1) / 2
    val channel = CardSizes.channelHeight.value * scaleGrowth
    val homePoster = CardSizes.homePosterHeight.value * scaleGrowth
    // Two dp for what rounding to pixels adds.
    return lines.heading + md + max(max(landscape, channel), homePoster) + 2f
}

/**
 * The room held for the title: one line of the enlarged text title, in every state. A logo keeps its own
 * limits (22% of the hero's height), so a tall logo grows upward into the gap under the top bar.
 */
internal fun heroTitleBlock(@Suppress("UNUSED_PARAMETER") screen: Float, lines: HeroLines): Float =
    lines.title * HERO_TITLE_SCALE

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
    MonoSpacing().tvSafeVertical.value + heroTextHeight(lines, heroTitleBlock(screen, lines), 0) + browseUnder()

/** The progress zone and the gap to the row, under the card-focus text. */
private fun browseUnder(): Float = HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + HERO_BROWSE_ROW_GAP.value

/** Browse mode row top target (~47% from top): breathing room above the row + clean next-row peek. */
private const val BROWSE_ROW_TOP_FRACTION = 0.47f

/**
 * Non-overlapping geometry for the three states at one screen height and font size. State 2's overview
 * gives up lines (3, 2, 1, none) before the hero image grows past [HERO_HEIGHT_FRACTION]; the content
 * always keeps [MonoSpacing.heroBarGap] under the top bar.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val inset = HERO_CONTENT_BOTTOM_INSET.value
    val rowBlock = focusedRowHeight(lines) + spacing.xl.value
    val fullRowTop = screen - rowBlock

    val title = heroTitleBlock(screen, lines)
    val top = heroBarHeight(lines) + spacing.heroBarGap.value
    fun needed(overview: Int) = top + heroTextHeight(lines, title, overview) + heroButtonsHeight(stacked = true) + inset
    val preferred = screen * HERO_HEIGHT_FRACTION
    val overview = (HERO_OVERVIEW_MAX_LINES downTo 0).firstOrNull { needed(it) <= screen * HERO_MAX_HEIGHT_FRACTION } ?: 0
    // Past the cap (the largest zoom and font sizes) the image grows only as far as the lines left need.
    val rowTopFeatured = max(preferred, needed(overview))

    val rowTopBrowse = min(max(screen * BROWSE_ROW_TOP_FRACTION, browseMinRowTop(screen, lines)), fullRowTop)
    val browseOverview = (HERO_BROWSE_OVERVIEW_LINES downTo 0).firstOrNull {
        spacing.tvSafeVertical.value + heroTextHeight(lines, title, it) + browseUnder() <= rowTopBrowse
    } ?: 0

    return HeroLayout(
        rowTopCompact = rowTopFeatured,
        rowTopExpanded = rowTopFeatured,
        rowTopBrowse = rowTopBrowse,
        overviewLines = overview,
        browseOverviewLines = browseOverview,
        rowBlockHeight = rowBlock,
        contentBottomFeatured = screen - rowTopFeatured + inset,
        contentBottomBrowse = screen - rowTopBrowse + HERO_BROWSE_ROW_GAP.value,
        dotsBottom = screen - rowTopFeatured + HERO_DOTS_BOTTOM_GAP.value,
    )
}

/** [heroLayout] for this [screen] height, with the line heights the text really gets. */
@Composable
internal fun rememberHeroLayout(screen: Dp): HeroLayout {
    val density = LocalDensity.current
    val type = MonoThemeTokens.typography
    // Text rounds each line up to whole pixels.
    fun line(style: TextStyle) = with(density) { ceil(style.lineHeight.toPx()).toDp().value }
    return heroLayout(
        screen.value,
        HeroLines(
            heading = line(type.heading),
            title = line(type.title),
            body = line(type.body),
            meta = line(type.meta),
            cardTitle = line(type.cardTitle),
            button = line(type.button),
            tab = line(type.label),
        ),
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
