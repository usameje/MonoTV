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
internal val HERO_EXPANDED_TEXT_TO_BUTTONS_GAP = 20.dp

/** Page dots under the buttons: a 12dp gap and 6dp dots. */
internal val HERO_DOTS_BLOCK = 18.dp

/**
 * Which of the hero's states owns the focus: the idle carousel (the top bar has focus), the hero's
 * buttons (the expanded hero) or a row (the card info panel).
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
 * distances from the bottom of the screen. The states are discrete (never animated between):
 * Compact and Expanded are one layout (the full text, both buttons and the dots, row at [rowTopExpanded]), and
 * Browse lifts the rows to [rowTopBrowse] (~43% from top) with its preview anchored at [textTopBrowse].
 */
internal data class HeroLayout(
    /** The top of the row area in the idle (compact) hero: first row + next-row heading peek. */
    val rowTopCompact: Float,
    /** The top of the row area in the expanded hero, bottom-anchored. */
    val rowTopExpanded: Float,
    /** The top of the row area in browse mode: focused row plus the next row below. */
    val rowTopBrowse: Float,
    /** The idle hero's title and metadata lines; the synopsis stays hidden in it. */
    val compactTitleLines: Int,
    val compactDescriptionLines: Int,
    /** The expanded hero's title and description lines (the two-line synopsis). */
    val expandedTitleLines: Int,
    val expandedDescriptionLines: Int,
    /** The browse panel's title and description lines above the row. */
    val titleLines: Int,
    val descriptionLines: Int,
    /** The row's title and one focused card with what is under it. */
    val rowBlockHeight: Float,
    /** The featured hero's one-button block, idle: above the peek. */
    val buttonsBottomCompact: Float,
    val textBottomCompact: Float,
    /** The featured hero's two stacked buttons, expanded: above the row. */
    val buttonsBottomExpanded: Float,
    val textBottomExpanded: Float,
    /** Browse mode: preview top margin from the top of the screen (top-start anchored). */
    val textTopBrowse: Float,
    /** No room for even a one-line title above the row when idle: the compact hero shows no row. */
    val rowHiddenWhenCompact: Boolean,
    /** No room for even a one-line title and stacked buttons above the row: expanded hides the row. */
    val rowHiddenWhenExpanded: Boolean,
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

internal fun heroTextHeight(lines: HeroLines, titleLines: Int, descriptionLines: Int): Float {
    val spacing = MonoSpacing()
    val description = if (descriptionLines > 0) spacing.heroFactsToOverview.value + descriptionLines * lines.body else 0f
    // Title, rating chip (the facts line plus 2dp padding either side), facts, overview; the chip's room is
    // always held, so a rating arriving late never pushes the title into the bar.
    return titleLines * lines.title + spacing.heroTitleToRating.value + (lines.meta + 4f) +
        spacing.heroRatingToFacts.value + lines.meta + description
}

/** The top bar's lower edge, from the top of the screen. */
internal fun heroBarHeight(lines: HeroLines): Float {
    val spacing = MonoSpacing()
    return spacing.tvSafeVertical.value + lines.tab + spacing.sm.value * 2
}

/** Title and description lines, in the order they are given up: the title shrinks first, the overview keeps its two lines longest. */
private val LINES = listOf(2 to 2, 1 to 2, 1 to 1, 1 to 0)

/** Expanded hero row top target (~72% from top): generous trailer canvas + bottom peek of row 1. */
private const val EXPANDED_ROW_TOP_FRACTION = 0.72f

/** Browse mode row top target (~47% from top): breathing room above the row + clean next-row peek. */
private const val BROWSE_ROW_TOP_FRACTION = 0.47f

/** One state's lines: the tallest that keeps the bar, the text and the buttons above [rowTop]. */
private fun linesThatFit(lines: HeroLines, rowTop: Float, gap: Float, buttonBlock: Float): Pair<Int, Int> =
    LINES.firstOrNull { (title, description) ->
        heroBarHeight(lines) + MonoSpacing().heroBarGap.value + heroTextHeight(lines, title, description) +
            gap + buttonBlock <= rowTop
    } ?: LINES.last()

/** Browse mode lines: top bar is hidden, so text anchors near [topMargin] above [rowTop]. */
private fun browseLinesThatFit(lines: HeroLines, rowTop: Float, topMargin: Float, underText: Float): Pair<Int, Int> =
    LINES.firstOrNull { (title, description) ->
        topMargin + heroTextHeight(lines, title, description) + underText <= rowTop
    } ?: LINES.last()

/**
 * Computes non-overlapping geometry for Compact, Expanded, and Browse states at one screen height
 * and font size. Each state gives up description lines, then title lines, independently.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val sm = spacing.sm.value
    val barGap = spacing.heroBarGap.value
    val button = lines.button + sm * 2
    // Two stacked PillButtons (each `lines.button + sm * 2`) separated by `sm`.
    val stackedButtons = button * 2 + sm
    val expandedTextGap = HERO_EXPANDED_TEXT_TO_BUTTONS_GAP.value
    val expandedButtonsToRow = spacing.xl.value
    val rowBlock = focusedRowHeight(lines) + spacing.xl.value
    val fullRowTop = screen - rowBlock
    val rowTopExpanded = screen * EXPANDED_ROW_TOP_FRACTION
    val expandedBelowText = expandedTextGap + stackedButtons + HERO_DOTS_BLOCK.value + expandedButtonsToRow
    val rowHiddenWhenExpanded = heroBarHeight(lines) + barGap + heroTextHeight(lines, 1, 0) + expandedBelowText > rowTopExpanded
    val (expandedTitle, expandedDescription) = if (rowHiddenWhenExpanded) {
        LINES.last()
    } else {
        linesThatFit(lines, rowTopExpanded, expandedTextGap + expandedButtonsToRow, stackedButtons + HERO_DOTS_BLOCK.value)
    }
    val browseUnderMin = HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + sm
    // Low enough that even a one-line title with no overview clears the top margin.
    val browseMinTop = sm + heroTextHeight(lines, 1, 0) + browseUnderMin
    val rowTopBrowse = min(max(screen * BROWSE_ROW_TOP_FRACTION, browseMinTop), fullRowTop)
    val browseUnderPreferred = HERO_PROGRESS_TOP_GAP.value + HERO_PROGRESS_HEIGHT.value + spacing.lg.value
    val (browseTitle, browseDescription) = browseLinesThatFit(lines, rowTopBrowse, spacing.tvSafeVertical.value, browseUnderPreferred)
    val browseTextHeight = heroTextHeight(lines, browseTitle, browseDescription)
    val textTopBrowse = (rowTopBrowse - browseTextHeight - browseUnderMin)
        .coerceAtMost(spacing.tvSafeVertical.value)
        .coerceAtLeast(sm)
    val buttonsBottomExpanded = HERO_DOTS_BLOCK.value +
        if (rowHiddenWhenExpanded) spacing.xl.value else (screen - rowTopExpanded) + expandedButtonsToRow
    // Both featured states (focus on the bar, focus on the buttons) are one layout: the full text,
    // both buttons and the dots. Only the card-focus (browse) state differs.
    return HeroLayout(
        rowTopCompact = rowTopExpanded,
        rowTopExpanded = rowTopExpanded,
        rowTopBrowse = rowTopBrowse,
        compactTitleLines = expandedTitle,
        compactDescriptionLines = expandedDescription,
        expandedTitleLines = expandedTitle,
        expandedDescriptionLines = expandedDescription,
        titleLines = browseTitle,
        descriptionLines = browseDescription,
        rowBlockHeight = rowBlock,
        buttonsBottomCompact = buttonsBottomExpanded,
        textBottomCompact = buttonsBottomExpanded + stackedButtons + expandedTextGap,
        buttonsBottomExpanded = buttonsBottomExpanded,
        textBottomExpanded = buttonsBottomExpanded + stackedButtons + expandedTextGap,
        textTopBrowse = textTopBrowse,
        rowHiddenWhenCompact = rowHiddenWhenExpanded,
        rowHiddenWhenExpanded = rowHiddenWhenExpanded,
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

/** The title and description lines of the state [mode] is showing. */
internal fun HeroLayout.textLines(mode: HeroMode): Pair<Int, Int> = when (mode) {
    HeroMode.Compact -> compactTitleLines to compactDescriptionLines
    HeroMode.Expanded -> expandedTitleLines to expandedDescriptionLines
    HeroMode.Browse -> titleLines to descriptionLines
}

/** The button block's lower edge, from the bottom of the screen, in [mode] (featured states only). */
internal fun HeroLayout.buttonsBottom(mode: HeroMode): Float =
    if (mode == HeroMode.Compact) buttonsBottomCompact else buttonsBottomExpanded

/** The hero text's lower edge, from the bottom of the screen, in featured states. */
internal fun HeroLayout.textBottom(mode: HeroMode): Float =
    if (mode == HeroMode.Compact) textBottomCompact else textBottomExpanded

/** The row area's top, from the top of the screen, in [mode]. */
internal fun HeroLayout.rowTop(mode: HeroMode): Float = when (mode) {
    HeroMode.Compact -> rowTopCompact
    HeroMode.Expanded -> rowTopExpanded
    HeroMode.Browse -> rowTopBrowse
}
