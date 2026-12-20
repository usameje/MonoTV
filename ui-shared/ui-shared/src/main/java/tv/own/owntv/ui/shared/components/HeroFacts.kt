package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * The one facts line of every hero: rating badge first, then [facts] (year, runtime or seasons,
 * genre, age rating, in that order, only what is known) separated by dots. The line keeps its
 * height without a rating or facts, so heroes do not jump while their data loads.
 */
@Composable
fun HeroFacts(
    rating: Double?,
    ratingSource: RatingSource,
    facts: List<String>,
    modifier: Modifier = Modifier,
    badgeSize: RatingBadgeSize = RatingBadgeSize.HERO,
    contentColor: Color? = null,
) {
    val colors = MonoThemeTokens.colors
    val style = MonoThemeTokens.typography.meta
    val ink = contentColor ?: colors.onSurfaceMuted
    val shown = facts.filter { it.isNotBlank() }
    Row(
        modifier = modifier.heightIn(min = ratingLineHeight()),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // No dot after the badge: plain spacing before the first fact, dots between the others.
        MonoRatingBadge(rating, ratingSource, Modifier.padding(end = MonoThemeTokens.spacing.xs), size = badgeSize)
        shown.forEachIndexed { index, fact ->
            if (index > 0) MonoText("·", style = style, color = ink, maxLines = 1)
            MonoText(
                text = fact.westernDigits(),
                modifier = if (index == shown.lastIndex) Modifier.weight(1f, fill = false) else Modifier,
                style = style,
                color = ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
            )
        }
    }
}

@Preview(widthDp = 520, heightDp = 60)
@Composable
private fun HeroFactsPreview() {
    MonoTheme(MonoFormFactor.TV) {
        HeroFacts(8.9, RatingSource.IMDB, listOf("2025", "1h 52m", "Drama, Crime", "R"))
    }
}
