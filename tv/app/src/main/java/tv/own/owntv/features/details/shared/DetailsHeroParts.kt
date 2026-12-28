package tv.own.owntv.features.details.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.HeroBodyText
import tv.own.owntv.ui.shared.components.HeroFacts
import tv.own.owntv.ui.shared.components.HeroRatingPlacement
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.features.vod.mono.titleFacts
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** An icon-only hero action: a round translucent button, solid `focusFill` with `onFocus` ink in focus. */
@Composable
internal fun DetailsIconButton(
    icon: OwnTVIcon,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = false,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    Box(
        modifier
            .size(DETAILS_ICON_BUTTON)
            .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.circle)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, if (focused) colors.onFocus else colors.onBackground, Modifier.size(20.dp), filled = filled)
    }
}

internal val DETAILS_ICON_BUTTON = 44.dp

/**
 * The facts under the hero's text, from the hub hero's parts: [HeroFacts] fed by [titleFacts]. In the
 * Details hero ([ratingFirst]) the rating badge leads the one facts line, `rating · year · length · genres`,
 * and only the genres are shortened when the line is too long; elsewhere (the "More" overlay) the rating
 * keeps its own line, as on the hub, and the [badges] end the facts line. The hero has them in its end column.
 */
@Composable
internal fun DetailsHeroFacts(
    genres: List<String>,
    rating: Double?,
    ratingSource: RatingSource,
    /** The runtime, or the number of seasons. */
    length: String?,
    year: String?,
    modifier: Modifier = Modifier,
    ratingFirst: Boolean = false,
    badges: List<TechBadge> = emptyList(),
) {
    val line = titleFacts(year, length, genres, stringResource(R.string.details_list_separator))
    HeroFacts(
        rating = positiveRatingOrNull(rating),
        ratingSource = ratingSource,
        facts = line.line,
        modifier = modifier,
        ratingPlacement = if (ratingFirst) HeroRatingPlacement.FirstInFacts else HeroRatingPlacement.OwnLine,
        shrinkIndex = line.genresIndex,
        badges = badges,
    )
}

/** The tech badges in one wrapping group, all the same [MonoTechBadge]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun DetailsTechBadges(badges: List<TechBadge>, modifier: Modifier = Modifier) {
    if (badges.isEmpty()) return
    val spacing = MonoThemeTokens.spacing
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        badges.forEach { MonoTechBadge(it) }
    }
}

/**
 * The hero's end column: "Cast:" and up to two lines of names, then the tech badges. Top-aligned. The badge
 * line is always one badge tall, even empty: a quality badge that arrives later (a measured or panel size)
 * fills it without growing the bottom-anchored hero row.
 */
@Composable
internal fun DetailsCastAndBadges(castLine: List<String>, badges: List<TechBadge>, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        if (castLine.isNotEmpty()) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                MonoText(
                    stringResource(R.string.details_cast_prefix),
                    style = typography.meta.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.onBackground,
                    maxLines = 1,
                )
                HeroBodyText(
                    castLine.joinToString(stringResource(R.string.details_list_separator)),
                    maxLines = 2,
                    style = typography.meta,
                )
            }
        }
        Box(Modifier.heightIn(min = tv.own.owntv.ui.shared.components.ratingLineHeight())) { DetailsTechBadges(badges) }
    }
}

/** Fades a layer by [alpha] with a transform only (no layout change), per the 60fps budget. */
internal fun Modifier.fadeLayer(alpha: () -> Float): Modifier = graphicsLayer { this.alpha = alpha() }
