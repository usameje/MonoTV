package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.ceil
import kotlin.math.max
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal val HERO_PROGRESS_HEIGHT = 4.dp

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
 * distances from the bottom of the screen. The featured states are discrete (never animated between):
 * the idle hero sits at [rowTopCompact], above [rowTopExpanded] by the peek, so the row shows beneath
 * it with part of the next row; the expanded hero and browse mode share [rowTopExpanded], the row's
 * bottom-anchored place.
 */
internal data class HeroLayout(
    /** The top of the row area in the idle (compact) hero: the rows peek under it. */
    val rowTopCompact: Float,
    /** The top of the row area in the expanded hero and in browse mode. */
    val rowTopExpanded: Float,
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
    /** Browse mode: text and progress bar above the row. */
    val textBottomBrowse: Float,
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
    val description = if (descriptionLines > 0) spacing.md.value + descriptionLines * lines.body else 0f
    return titleLines * lines.title + spacing.sm.value + lines.meta + description
}

/** The top bar's lower edge, from the top of the screen. */
internal fun heroBarHeight(lines: HeroLines): Float {
    val spacing = MonoSpacing()
    return spacing.tvSafeVertical.value + lines.tab + spacing.sm.value * 2
}

/** Title and description lines, in the order they are given up. */
private val LINES = listOf(2 to 2, 2 to 1, 2 to 0, 1 to 0)

/**
 * How far the row area may be raised under the idle hero: at most one row's worth, so the next row
 * peeks below the first.
 */
private const val NEXT_ROW_PEEK = 126f

/** One state's lines: the tallest that keeps the bar, the text and the buttons above [rowTop]. */
private fun linesThatFit(lines: HeroLines, rowTop: Float, gap: Float, buttonBlock: Float): Pair<Int, Int> =
    LINES.firstOrNull { (title, description) ->
        heroBarHeight(lines) + MonoSpacing().sm.value + heroTextHeight(lines, title, description) +
            gap + buttonBlock <= rowTop
    } ?: LINES.last()

/**
 * The row sits at the bottom of the screen and the hero's text above it, so spare height ends up
 * between the bar and the title. Each state gives up description lines, then title lines, independently
 * above its own row top.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val sm = spacing.sm.value
    val button = lines.button + sm * 2
    // Two equal-width buttons, stacked, with a gap of [sm] between them.
    val stackedButtons = lines.button * 2 + sm * 3
    val rowBlock = focusedRowHeight(lines) + spacing.xl.value
    val rowTopExpanded = screen - rowBlock
    // The peek is the slack left between the bar, the idle hero's text and its single button, and the
    // row: never negative (nothing may be covered), never more than one row (the peek stays honest).
    val compactBelowText = spacing.ml.value + button + spacing.xl.value
    val idleText = heroBarHeight(lines) + sm + heroTextHeight(lines, 2, 0) + compactBelowText
    val peek = (rowTopExpanded - idleText).coerceIn(0f, NEXT_ROW_PEEK)
    val rowTopCompact = rowTopExpanded - peek
    val compactTitle = if (idleText <= rowTopCompact) 2 else 1
    val compactDescription = 0
    val rowHiddenWhenCompact = heroBarHeight(lines) + sm + heroTextHeight(lines, 1, 0) +
        compactBelowText > rowTopCompact
    val expandedBelowText = spacing.ml.value + stackedButtons + spacing.xxl.value
    val rowHiddenWhenExpanded = heroBarHeight(lines) + sm + heroTextHeight(lines, 1, 0) +
        expandedBelowText > rowTopExpanded
    val (expandedTitle, expandedDescription) = if (rowHiddenWhenExpanded) {
        LINES.last()
    } else {
        linesThatFit(lines, rowTopExpanded, spacing.ml.value + spacing.xxl.value, stackedButtons)
    }
    val underText = sm + HERO_PROGRESS_HEIGHT.value + sm
    val (browseTitle, browseDescription) = linesThatFit(lines, rowTopExpanded, underText, 0f)
    val buttonsBottomCompact = if (rowHiddenWhenCompact) spacing.xl.value else rowBlock + peek + spacing.xl.value
    val buttonsBottomExpanded = if (rowHiddenWhenExpanded) spacing.xl.value else rowBlock + spacing.xxl.value
    return HeroLayout(
        rowTopCompact = rowTopCompact,
        rowTopExpanded = rowTopExpanded,
        compactTitleLines = compactTitle,
        compactDescriptionLines = compactDescription,
        expandedTitleLines = expandedTitle,
        expandedDescriptionLines = expandedDescription,
        titleLines = browseTitle,
        descriptionLines = browseDescription,
        rowBlockHeight = rowBlock,
        // The idle hero's button block rests [xl] above the first row's top; the text above it.
        buttonsBottomCompact = buttonsBottomCompact,
        textBottomCompact = buttonsBottomCompact + button + spacing.ml.value,
        buttonsBottomExpanded = buttonsBottomExpanded,
        textBottomExpanded = buttonsBottomExpanded + stackedButtons + spacing.ml.value,
        textBottomBrowse = rowBlock + underText,
        rowHiddenWhenCompact = rowHiddenWhenCompact,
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

/** The hero text's lower edge, from the bottom of the screen, in [mode]. */
internal fun HeroLayout.textBottom(mode: HeroMode): Float = when (mode) {
    HeroMode.Compact -> textBottomCompact
    HeroMode.Expanded -> textBottomExpanded
    HeroMode.Browse -> textBottomBrowse
}

/** The row area's top, from the top of the screen, in [mode]. */
internal fun HeroLayout.rowTop(mode: HeroMode): Float =
    if (mode == HeroMode.Compact) rowTopCompact else rowTopExpanded
