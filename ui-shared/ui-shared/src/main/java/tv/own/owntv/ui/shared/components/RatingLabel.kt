package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where a rating comes from. The labels are names, shown the same in every language. */
enum class RatingSource { IMDB, TMDB, PROVIDER }

/**
 * A title's year and score on one line: "2025 · IMDb 8.9". Either part may be missing, and the line
 * keeps its height without both. It reads in the layout's direction.
 */
@Composable
fun RatingLabel(
    year: String?,
    rating: Double?,
    source: RatingSource,
    modifier: Modifier = Modifier,
    contentColor: Color? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val regular = MonoThemeTokens.typography.meta
    // The number is a little stronger than what is around it.
    val style = regular.copy(fontWeight = FontWeight.Medium)
    val sourceStyle = style.copy(fontWeight = FontWeight.SemiBold)
    val ink = contentColor ?: colors.onSurfaceMuted
    val locale = LocalConfiguration.current.locales[0]
    val validRating = rating?.takeIf { it > 0.0 && it.isFinite() }
    val score = remember(validRating, locale) { validRating?.let { String.format(locale, "%.1f", it).westernDigits() } }
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    // Parts, not one string: bidi would keep "IMDb 8.9" left to right inside an RTL line.
    Row(
        modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (year != null) {
            MonoText(year.westernDigits(), Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (year != null && score != null) {
            MonoText("·", Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (score != null) {
            val label = when (source) {
                RatingSource.IMDB -> "IMDb"
                RatingSource.TMDB -> "TMDB"
                RatingSource.PROVIDER -> stringResource(R.string.rating_source_provider)
            }
            val badgeWidth = when (source) {
                RatingSource.IMDB -> 36.dp
                RatingSource.TMDB -> 40.dp
                RatingSource.PROVIDER -> 56.dp
            }
            Box(
                Modifier.height(height).width(badgeWidth).alignByBaseline(),
                contentAlignment = Alignment.Center,
            ) {
                androidx.compose.foundation.Image(
                    painter = painterResource(R.drawable.rating_label_badge),
                    contentDescription = null,
                    modifier = Modifier.matchParentSize(),
                    colorFilter = ColorFilter.tint(ink),
                )
                MonoText(label, style = sourceStyle, color = colors.background, maxLines = 1)
            }
            MonoText(score, Modifier.alignByBaseline(), style = style, color = ink, maxLines = 1)
        }
    }
}

@Preview
@Composable
private fun RatingLabelPreview() {
    MonoTheme(MonoFormFactor.TV) {
        RatingLabel("2025", 8.9, RatingSource.IMDB)
    }
}
