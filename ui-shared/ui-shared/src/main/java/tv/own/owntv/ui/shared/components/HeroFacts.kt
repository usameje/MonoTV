package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * What sits under every hero's title, in one order (like Prime Video), with the title's gap in front
 * (12dp, then 8dp and so on, from the spacing tokens): the rating badge on its own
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
    val style = MonoThemeTokens.typography.meta.centeredInLine()
    val ink = contentColor ?: colors.onSurfaceMuted
    val shown = facts.filter { it.isNotBlank() }
    val age = ageRating?.trim()?.takeIf { it.isNotEmpty() }
    val spacing = MonoThemeTokens.spacing
    Column(modifier) {
        Spacer(Modifier.height(spacing.heroTitleToRating))
        if (validRatingOrNull(rating) != null) {
            MonoRatingBadge(rating, ratingSource)
            Spacer(Modifier.height(spacing.heroRatingToFacts))
        }
        Row(
            modifier = Modifier.heightIn(min = ratingLineHeight()).testTag("facts_line"),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            shown.forEachIndexed { index, fact ->
                if (index > 0) MonoText("·", style = style, color = ink, maxLines = 1)
                MonoText(
                    text = fact.westernDigits(),
                    modifier = (if (index == shown.lastIndex && age == null) Modifier.weight(1f, fill = false) else Modifier)
                        .testTag("fact_$index"),
                    style = style,
                    color = ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (age != null) {
                if (shown.isNotEmpty()) MonoText("·", style = style, color = ink, maxLines = 1)
                AgeRatingBox(age, ink)
            }
        }
    }
}

/**
 * The age rating (like "16" or "PG-13") as a small filled rounded box: exactly one facts line tall,
 * the same padding at both ends, the text centred in it both ways.
 */
@Composable
fun AgeRatingBox(text: String, ink: Color = MonoThemeTokens.colors.onSurfaceMuted, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .testTag("age_box")
            .height(ratingLineHeight())
            .background(MonoThemeTokens.colors.onBackground.copy(alpha = 0.16f), MonoThemeTokens.shapes.small)
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text.westernDigits(),
            modifier = Modifier.testTag("age_text"),
            style = MonoThemeTokens.typography.meta.centeredInLine().copy(fontWeight = FontWeight.Bold),
            color = ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

/** A hero's text as it stands in mode A (with overview, buttons, dots) or mode B (card focus: no buttons or dots). */
@Composable
private fun HeroModePreview(modeA: Boolean, rtl: Boolean, backdrop: Color) {
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(Modifier.width(250.dp).background(backdrop).padding(12.dp)) {
            MonoText(if (rtl) "الحي القديم" else "The Old Quarter", style = type.title, color = colors.onBackground, maxLines = 1)
            HeroFacts(
                8.2, RatingSource.IMDB,
                if (rtl) listOf("دراما", "ساعة ونصف", "٢٠٢٥") else listOf("Drama", "1h 52m", "2025"),
                ageRating = "16",
            )
            Spacer(Modifier.height(MonoThemeTokens.spacing.heroFactsToOverview))
            MonoText(
                if (rtl) "حكاية حي قديم تتغير فيه الحياة في ليلة واحدة، ويظهر سر عائلة منسي منذ سنوات طويلة."
                else "A quiet street changes overnight, and a family secret surfaces after years of silence.",
                style = type.body, color = colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (modeA) {
                Spacer(Modifier.height(MonoThemeTokens.spacing.heroOverviewToButtons))
                Box(Modifier.width(160.dp).height(36.dp).background(colors.onBackground, MonoThemeTokens.shapes.medium))
                Spacer(Modifier.height(MonoThemeTokens.spacing.sm))
                Box(Modifier.width(160.dp).height(36.dp).background(colors.onBackground.copy(alpha = 0.16f), MonoThemeTokens.shapes.medium))
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(Modifier.width(16.dp).height(6.dp).background(colors.accent, RoundedCornerShape(50)))
                    repeat(3) { Box(Modifier.width(6.dp).height(6.dp).background(colors.onSurfaceMuted, RoundedCornerShape(50))) }
                }
            }
        }
    }
}

@Composable
private fun HeroModesPanel(backdrop: Color) {
    Row {
        HeroModePreview(true, false, backdrop)
        HeroModePreview(true, true, backdrop)
        HeroModePreview(false, false, backdrop)
        HeroModePreview(false, true, backdrop)
    }
}

@Preview(widthDp = 1020, heightDp = 330)
@Composable
private fun HeroModesDarkPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = true) { HeroModesPanel(Color(0xFF14181B)) }
}

@Preview(widthDp = 1020, heightDp = 330)
@Composable
private fun HeroModesLightPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = false) { HeroModesPanel(Color(0xFFF1EFE8)) }
}
