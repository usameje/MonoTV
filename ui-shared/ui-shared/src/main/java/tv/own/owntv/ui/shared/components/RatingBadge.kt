package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Where a rating comes from. The labels are names, shown the same in every language. */
enum class RatingSource(val label: String) {
    IMDB("IMDb"),
    TMDB("TMDB"),
}

/** A monochrome rating badge: the source's name and the score with one decimal. */
@Composable
fun RatingBadge(rating: Double, source: RatingSource, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.small
    val style = MonoThemeTokens.typography.label
    val locale = LocalConfiguration.current.locales[0]
    val score = remember(rating, locale) { String.format(locale, "%.1f", rating) }
    // The source leads the score in every language, so the badge itself is never mirrored.
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier
                .background(colors.surfaceVariant, shape)
                .border(1.dp, colors.onSurfaceMuted, shape)
                .padding(horizontal = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            MonoText(source.label, style = style, color = colors.onSurfaceMuted, maxLines = 1)
            MonoText(score, style = style, maxLines = 1)
        }
    }
}

@Preview
@Composable
private fun RatingBadgePreview() {
    MonoTheme(MonoFormFactor.TV) {
        RatingBadge(8.4, RatingSource.IMDB)
    }
}
