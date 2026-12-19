package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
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
    val style = regular.copy(fontWeight = FontWeight.Medium)
    val ink = contentColor ?: colors.onSurfaceMuted
    val locale = LocalConfiguration.current.locales[0]
    val providerLabel = stringResource(R.string.rating_source_provider)
    val label = when (source) {
        RatingSource.IMDB -> "IMDb"
        RatingSource.TMDB -> "TMDB"
        RatingSource.PROVIDER -> providerLabel
    }
    val ratingText = remember(rating, source, providerLabel, locale) {
        formatRatingText(rating, label, locale)
    }
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    Row(
        modifier.height(height),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (year != null) {
            MonoText(year.westernDigits(), Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (year != null && ratingText != null) {
            MonoText("·", Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (ratingText != null) {
            MonoText(
                text = ratingText,
                modifier = Modifier.alignByBaseline(),
                style = style,
                color = ink,
                maxLines = 1,
                textDirection = TextDirection.Ltr,
            )
        }
    }
}

internal fun formatRatingText(rating: Double?, label: String, locale: java.util.Locale): String? {
    val validRating = rating?.takeIf { it > 0.0 && it.isFinite() } ?: return null
    return "$label ${String.format(locale, "%.1f", validRating).westernDigits()}"
}

@Preview
@Composable
private fun RatingLabelPreview() {
    MonoTheme(MonoFormFactor.TV) {
        RatingLabel("2025", 8.9, RatingSource.IMDB)
    }
}
