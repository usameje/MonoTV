package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.mono.HeroLines
import tv.own.owntv.ui.components.mono.SIDE_MENU_WIDTH
import tv.own.owntv.ui.components.mono.focusedRowHeight
import tv.own.owntv.ui.components.mono.heroBarHeight
import tv.own.owntv.ui.components.mono.hintRoom
import tv.own.owntv.ui.components.mono.peekRowTop
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.shared.theme.MonoSpacing

/** The info block's description, at best. */
private const val INFO_OVERVIEW_LINES = 2

/** Between the clock and the weather. */
private const val BAR_LINES_GAP = 9f

/** Where the parts of a Library page go under the top bar, in dp from the top of the screen. */
internal data class LibraryLayout(
    /** The menu and the first thing beside it. */
    val menuTop: Float,
    /** The first line under the page's pill, or that line itself on a page without one: the info block of a page of cards, or a list. */
    val contentTop: Float,
    /** The rows' first title on a page of cards. */
    val rowTop: Float,
    /** The info block's description lines; the first thing to go where the screen is short of room. */
    val overviewLines: Int,
) {
    val top: Dp get() = menuTop.dp

    /** Where the page starts beside the menu, from the screen's start edge. */
    val start: Dp get() = libraryPageStart
}

internal val libraryPageStart: Dp = MonoSpacing().run { tvSafeHorizontal + SIDE_MENU_WIDTH + xxl }

/** The bar's gap to the page and, on a page with one, its pill and the gap under that. */
private fun libraryContentTop(lines: HeroLines, tool: Boolean): Float {
    val spacing = MonoSpacing()
    return libraryTop(lines) + if (tool) lines.button + spacing.sm.value * 2 + spacing.md.value else 0f
}

internal fun libraryTop(lines: HeroLines): Float = topBarEnd(lines) + MonoSpacing().lg.value

/** The top bar with the clock and the weather under it, which is taller than its tabs: about a line each and a gap. */
private fun topBarEnd(lines: HeroLines): Float =
    maxOf(heroBarHeight(lines), MonoSpacing().tvSafeVertical.value + lines.tab * 2 + BAR_LINES_GAP)

/** The parts of a narrow [LibraryInfo] that stand on lines of their own, where the title has them. */
internal data class LinesApart(val rating: Boolean, val genres: Boolean)

/** The height of [LibraryInfo]: the title, the line of facts (4 taller than its text with the rating chip in it), the lines [apart] and the description. */
internal fun libraryInfoHeight(lines: HeroLines, overviewLines: Int, titleLines: Int = 1, apart: LinesApart? = null): Float {
    val spacing = MonoSpacing()
    val overviewGap = if (apart != null) spacing.lg else spacing.sm
    val overview = if (overviewLines > 0) overviewGap.value + overviewLines * lines.body else 0f
    val rating = if (apart?.rating == true) lines.meta + 4f + spacing.heroRatingToFacts.value else 0f
    val genres = if (apart?.genres == true) spacing.sm.value + lines.meta else 0f
    val facts = lines.meta + if (apart == null) 4f else 0f
    return lines.title * titleLines + spacing.heroTitleToRating.value + rating + facts + genres + overview
}

/**
 * The page at one [screen] height and font size, with a pill of its own or without ([tool]). The rows follow the info
 * block. The description gives up a line where that lets the next row look in, and all of them where the focused row would
 * not fit over the hint bar's strip; the gaps stay.
 */
internal fun libraryLayout(screen: Float, lines: HeroLines, tool: Boolean): LibraryLayout {
    val contentTop = libraryContentTop(lines, tool)
    fun rowTop(overview: Int) = contentTop + libraryInfoHeight(lines, overview) + MonoSpacing().lg.value
    val room = screen - hintRoom(lines.meta) - focusedRowHeight(lines)
    val overview = (INFO_OVERVIEW_LINES downTo 1).firstOrNull { rowTop(it) <= peekRowTop(screen, lines) }
        ?: (INFO_OVERVIEW_LINES downTo 0).firstOrNull { rowTop(it) <= room } ?: 0
    return LibraryLayout(libraryTop(lines), contentTop, rowTop(overview), overview)
}

@Composable
internal fun rememberLibraryTop(): Dp = libraryTop(rememberHeroLines()).dp

@Composable
internal fun rememberLibraryLayout(screen: Dp, tool: Boolean): LibraryLayout = libraryLayout(screen.value, rememberHeroLines(), tool)
