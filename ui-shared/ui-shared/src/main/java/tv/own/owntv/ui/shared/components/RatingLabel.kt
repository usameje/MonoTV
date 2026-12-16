package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where a rating comes from. The labels are names, shown the same in every language. */
enum class RatingSource(val label: String) {
    IMDB("IMDb"),
    TMDB("TMDB"),
}

private const val SOURCE_SCALE = 0.875f

/**
 * A title's year and score on one line: "2025 · IMDb 8.9". Either part may be missing, and the line
 * keeps its height without both. It reads in the layout's direction.
 */
@Composable
fun RatingLabel(year: String?, rating: Double?, source: RatingSource, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val regular = MonoThemeTokens.typography.meta
    // The number is a little stronger than what is around it.
    val style = regular.copy(fontWeight = FontWeight.Medium)
    val sourceStyle = style.copy(fontWeight = FontWeight.SemiBold, fontSize = style.fontSize * SOURCE_SCALE)
    val locale = LocalConfiguration.current.locales[0]
    val score = remember(rating, locale) { rating?.let { String.format(locale, "%.1f", it).westernDigits() } }
    val height = with(LocalDensity.current) { style.lineHeight.toDp() }
    // Parts, not one string: bidi would keep "IMDb 8.9" left to right inside an RTL line.
    // The smaller source name, moved down to the shared baseline, makes the parts a few pixels taller than
    // one line. Let them overflow below: a fixed-height Row would be centred, lifting a line with a score.
    Row(
        modifier.height(height).wrapContentHeight(Alignment.Top, unbounded = true),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        if (year != null) {
            MonoText(year.westernDigits(), Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (year != null && score != null) {
            MonoText("·", Modifier.alignByBaseline(), style = regular, color = colors.onSurfaceMuted, maxLines = 1)
        }
        if (score != null) {
            MonoText(source.label, Modifier.alignByBaseline(), style = sourceStyle, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(score, Modifier.alignByBaseline(), style = style, maxLines = 1)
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
