package tv.own.owntv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.formatCastSummary
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Computes a balanced full-bleed hero height leaving a peek of the row below the fold. */
internal fun detailsHeroMinHeight(viewportHeight: Dp, fraction: Float = 0.70f): Dp =
    (viewportHeight * fraction).coerceIn(360.dp, 520.dp)

/**
 * Scrolls the details list smoothly back to `(0, 0)` when focus returns to the hero from lower
 * rows, avoiding redundant scroll jumps while navigating inside the hero.
 */
internal fun Modifier.scrollToTopOnHeroFocus(
    listState: LazyListState,
    scope: CoroutineScope,
): Modifier = onFocusChanged { state ->
    if (state.hasFocus && (listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset > 0)) {
        scope.launch { listState.animateScrollToItem(0, 0) }
    }
}

/** Shared Prime Video full-bleed hero with top-start logo and bottom 3-column summary band. */
@Composable
internal fun DetailsHeroSection(
    title: String,
    logoUrl: String?,
    compactLogo: Boolean,
    plot: String?,
    plotMaxLines: Int,
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    runtimeOrSeasons: String?,
    year: String?,
    castNames: List<String>,
    badges: List<String>,
    horizontalPad: Dp,
    topPad: Dp,
    heroMinHeight: Dp,
    listState: LazyListState,
    onMoreText: () -> Unit,
    modifier: Modifier = Modifier,
    startActions: @Composable ColumnScope.() -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val scope = rememberCoroutineScope()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = heroMinHeight)
            .padding(start = horizontalPad, end = horizontalPad, top = topPad, bottom = spacing.lg)
            .scrollToTopOnHeroFocus(listState, scope),
    ) {
        DetailsHeaderTitle(title = title, logoUrl = logoUrl, compact = compactLogo)
        Spacer(Modifier.height(spacing.lg))
        Spacer(Modifier.weight(1f))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.xl),
            verticalAlignment = Alignment.Bottom,
        ) {
            Column(Modifier.weight(0.32f), verticalArrangement = Arrangement.spacedBy(spacing.sm), content = startActions)
            DetailsHeroCenterColumn(
                plot, plotMaxLines, genres, rating, ratingSource, runtimeOrSeasons, year, onMoreText,
                Modifier.weight(0.42f),
            )
            DetailsHeroEndColumn(castNames, badges, Modifier.weight(0.26f))
        }
    }
}

@Composable
private fun DetailsHeroCenterColumn(
    plot: String?,
    plotMaxLines: Int,
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    runtimeOrSeasons: String?,
    year: String?,
    onMoreText: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
        if (!plot.isNullOrBlank()) {
            DetailsSynopsis(plot = plot, maxLines = plotMaxLines, onMore = onMoreText)
        }
        DetailsMetadataRow(
            year = year,
            runtime = runtimeOrSeasons,
            genres = genres,
            rating = rating,
            ratingSource = ratingSource,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailsHeroEndColumn(
    castNames: List<String>,
    badges: List<String>,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val summary = formatCastSummary(castNames)
    if (summary.isEmpty() && badges.isEmpty()) {
        Spacer(modifier)
        return
    }
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        if (summary.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MonoText(
                    text = stringResource(R.string.content_media_cast),
                    style = typography.label,
                    color = colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                MonoText(
                    text = summary,
                    style = typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Start,
                    textDirection = TextDirection.Content,
                )
            }
        }
        if (badges.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                badges.forEach { badge ->
                    Box(
                        Modifier
                            .background(colors.surfaceVariant, MonoThemeTokens.shapes.small)
                            .padding(horizontal = spacing.sm, vertical = 2.dp),
                    ) {
                        MonoText(
                            text = badge.westernDigits(),
                            style = typography.meta,
                            color = colors.onBackground,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}
