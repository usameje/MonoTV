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

/** How much of the next row's cards must show under its title for it to count as partly visible. */
internal val NEXT_ROW_PEEK = 20.dp
internal val HERO_PROGRESS_HEIGHT = 4.dp

/** The line heights the page is measured with, in dp, at the current font size. */
internal data class HeroLines(val heading: Float, val title: Float, val body: Float, val label: Float)

/**
 * The heights of a [HeroPage] at one screen height and font size, in dp. It does not change with the card
 * in focus.
 */
internal data class HeroLayout(
    /** The info panel of browse mode. The focused row starts right under it. */
    val panel: Float,
    /** The featured hero, which also holds the top bar and the buttons. It may be taller than [panel]. */
    val featured: Float,
    val titleLines: Int,
    val descriptionLines: Int,
    /** The next row shows under the focused one. */
    val nextRowPeeks: Boolean,
    val featuredTextBottom: Float,
    /** The same as [featuredTextBottom] unless the panel is too short for that. */
    val browseTextBottom: Float,
)

/** A row's title and one focused card with what is under it. */
internal fun focusedRowHeight(lines: HeroLines): Float {
    val md = MonoSpacing().md.value
    val landscape = CardSizes.landscapeHeight.value + md + lines.label
    // A channel card carries its text inside, and grows past its edge in focus.
    val channel = CardSizes.channelHeight.value * (1 + (CardSizes.FOCUS_SCALE - 1) / 2)
    // Two dp for what rounding to pixels adds.
    return lines.heading + md + max(landscape, channel) + 2f
}

internal fun heroTextHeight(lines: HeroLines, titleLines: Int, descriptionLines: Int): Float {
    val description = if (descriptionLines > 0) MonoSpacing().xs.value + descriptionLines * lines.body else 0f
    return titleLines * lines.title + lines.label + description
}

/**
 * The panel is half the screen, or what its text needs, but always leaves room for the focused row. When
 * space is short the description goes to one line, then none, then the next row stops showing. Only if
 * that is still not enough does the title keep to one line.
 */
internal fun heroLayout(screen: Float, lines: HeroLines): HeroLayout {
    val spacing = MonoSpacing()
    val sm = spacing.sm.value
    val md = spacing.md.value
    val footer = lines.label + sm * 2
    // Under the panel's text in browse mode: room for the progress bar.
    val progressRoom = md + HERO_PROGRESS_HEIGHT.value + sm
    fun needs(title: Int, description: Int) = sm + heroTextHeight(lines, title, description) + progressRoom

    val withoutNext = screen - focusedRowHeight(lines)
    val withNext = withoutNext - (spacing.rowGap.value + lines.heading + md + NEXT_ROW_PEEK.value)
    val description = (2 downTo 0).firstOrNull { needs(2, it) <= withNext }
    val peeks = description != null
    val title = if (peeks || needs(2, 0) <= withoutNext) 2 else 1
    val shown = description ?: 0
    val cap = if (peeks) withNext else withoutNext
    val panel = max(needs(title, shown), min(screen / 2f, cap))
    val text = heroTextHeight(lines, title, shown)
    val textBottom = md * 2 + footer
    val bar = spacing.tvSafeVertical.value + footer
    return HeroLayout(
        panel = panel,
        featured = max(panel, bar + md + text + textBottom),
        titleLines = title,
        descriptionLines = shown,
        nextRowPeeks = peeks,
        featuredTextBottom = textBottom,
        browseTextBottom = min(textBottom, panel - sm - text),
    )
}

/** [heroLayout] for this [screen] height, with the line heights the text really gets. */
@Composable
internal fun rememberHeroLayout(screen: Dp): HeroLayout {
    val density = LocalDensity.current
    val type = MonoThemeTokens.typography
    // Text rounds each line up to whole pixels.
    fun line(style: TextStyle) = with(density) { ceil(style.lineHeight.toPx()).toDp().value }
    return heroLayout(screen.value, HeroLines(line(type.heading), line(type.title), line(type.body), line(type.label)))
}

internal val LocalHeroLayout = compositionLocalOf<HeroLayout> { error("Only inside a HeroPage") }
