package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * What sits under every hero's title, in one order (like Prime Video): the rating badge on its own
 * line (left out, with no gap, when there is no rating), then one facts line: [facts] (genre,
 * runtime or seasons, year; only what is known) separated by dots, and the [ageRating] as a small
 * filled box. The facts line keeps its height without facts, so heroes do not jump while loading.
 */
@Composable
fun HeroFacts(
    rating: Double?,
    ratingSource: RatingSource,
    facts: List<String>,
    modifier: Modifier = Modifier,
    ageRating: String? = null,
    contentColor: Color? = null,
) {
    val colors = MonoThemeTokens.colors
    val style = MonoThemeTokens.typography.meta
    val ink = contentColor ?: colors.onSurfaceMuted
    val shown = facts.filter { it.isNotBlank() }
    val age = ageRating?.trim()?.takeIf { it.isNotEmpty() }
    Column(modifier) {
        if (validRatingOrNull(rating) != null) {
            MonoRatingBadge(rating, ratingSource)
            Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
        }
        Row(
            modifier = Modifier.heightIn(min = ratingLineHeight()),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            shown.forEachIndexed { index, fact ->
                if (index > 0) MonoText("·", style = style, color = ink, maxLines = 1)
                MonoText(
                    text = fact.westernDigits(),
                    modifier = if (index == shown.lastIndex && age == null) Modifier.weight(1f, fill = false) else Modifier,
                    style = style,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (age != null) AgeRatingBox(age, ink)
        }
    }
}

/** The age rating (like "16" or "PG-13") as a small filled rounded box. */
@Composable
private fun AgeRatingBox(text: String, ink: Color) {
    MonoText(
        text = text.westernDigits(),
        modifier = Modifier
            .background(MonoThemeTokens.colors.onBackground.copy(alpha = 0.16f), RoundedCornerShape(4.dp))
            .padding(horizontal = 6.dp, vertical = 1.dp),
        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.Bold),
        color = ink,
        maxLines = 1,
        textDirection = TextDirection.Ltr,
    )
}
