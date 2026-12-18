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
 * Where the parts of a [HeroPage] go at one screen height and font size, in dp. It does not change with
 * the card in focus. "Bottom" values are distances from the bottom of the screen.
 */
internal data class HeroLayout(
    /** The top of the one row on screen, the same in both modes. */
    val rowTop: Float,
    val titleLines: Int,
    val descriptionLines: Int,
    /** There is no room for hero and row together: featured mode shows no row. */
    val rowHiddenWhenFeatured: Boolean,
    val buttonsBottom: Float,
    val textBottomFeatured: Float,
    /** The same as [textBottomFeatured] unless the row is hidden when featured. */
    val textBottomBrowse: Float,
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
 * The row sits at the bottom of the screen and the hero's text above it, so spare height ends up between
 * the bar and the title. When space is short the description goes to one line, then none, then the title
 * to one. If even that does not fit above the row, featured mode hides the row.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val sm = spacing.sm.value
    val button = lines.button + sm * 2
    val rowBlock = focusedRowHeight(lines) + spacing.xl.value
    val rowTop = screen - rowBlock

    val together = LINES.firstOrNull { (title, description) ->
        heroBarHeight(lines) + sm + heroTextHeight(lines, title, description) +
            spacing.ml.value + button + spacing.xxl.value <= rowTop
    }
    if (together != null) {
        val buttonsBottom = rowBlock + spacing.xxl.value
        val textBottom = buttonsBottom + button + spacing.ml.value
        return HeroLayout(rowTop, together.first, together.second, false, buttonsBottom, textBottom, textBottom)
    }
    // Browse mode has only the text and, under it, the progress bar above the row.
    val underText = sm + HERO_PROGRESS_HEIGHT.value + sm
    val (title, description) = LINES.firstOrNull { (title, description) ->
        sm + heroTextHeight(lines, title, description) + underText <= rowTop
    } ?: LINES.last()
    val buttonsBottom = spacing.xl.value
    return HeroLayout(
        rowTop = rowTop,
        titleLines = title,
        descriptionLines = description,
        rowHiddenWhenFeatured = true,
        buttonsBottom = buttonsBottom,
        textBottomFeatured = buttonsBottom + button + spacing.ml.value,
        textBottomBrowse = rowBlock + underText,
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
