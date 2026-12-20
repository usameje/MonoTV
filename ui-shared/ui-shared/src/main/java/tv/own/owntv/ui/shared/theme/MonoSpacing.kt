package tv.own.owntv.ui.shared.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Raw 4-point spacing scale and safe-area constants from `docs/ui-refactor-guide.md`.
 * TV-specific `mpx` scaling adapters remain inside `tv/`.
 */
@Immutable
data class MonoSpacing(
    val xs: Dp = 4.dp,
    val sm: Dp = 8.dp,
    val md: Dp = 12.dp,
    val lg: Dp = 16.dp,
    val xl: Dp = 24.dp,
    /** From the hero's text to its buttons. */
    val ml: Dp = 20.dp,
    val xxl: Dp = 32.dp,
    /** From the end of one content row to the next row's title, on every page. */
    val rowGap: Dp = 24.dp,
    /** The hero's vertical rhythm: title to rating row, rating to facts, facts to overview, overview to buttons. */
    val heroTitleToRating: Dp = 12.dp,
    val heroRatingToFacts: Dp = 8.dp,
    val heroFactsToOverview: Dp = 12.dp,
    val heroOverviewToButtons: Dp = 20.dp,
    /** Between the hero's two stacked buttons. */
    val heroButtonsGap: Dp = 10.dp,
    /** The least room between the top bar's lower edge and a hero's first line. */
    val heroBarGap: Dp = 40.dp,
    val tvSafeHorizontal: Dp = 48.dp,
    val tvSafeVertical: Dp = 27.dp,
    val mobileMargin: Dp = 16.dp,
)
