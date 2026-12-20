package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.platform.LocalLayoutDirection

/** Where the badge is used: the chip of a hero or details page, or the dot and score under a card. */
enum class RatingBadgeSize { CHIP, CARD }

/** "8.9", with a western digit in every language. */
internal fun formatScore(rating: Double, locale: Locale): String = String.format(locale, "%.1f", rating).westernDigits()

/** The height of one facts line, so rows holding a badge keep it with or without a rating. */
@Composable
fun ratingLineHeight(): Dp = with(LocalDensity.current) { MonoThemeTokens.typography.meta.lineHeight.toDp() }

/**
 * The one rating badge, text only (no logos). As a chip it is a small translucent rounded box, no
 * border: a score gauge (full track, then an arc from 12 o'clock to score/10 in the score's colour),
 * the bold score and the source in the secondary text colour. On a card it is a dot in the score's
 * colour and the bold score. Draws nothing without a valid rating.
 */
@Composable
fun MonoRatingBadge(
    rating: Double?,
    source: RatingSource,
    modifier: Modifier = Modifier,
    size: RatingBadgeSize = RatingBadgeSize.CHIP,
    scoreColor: Color? = null,
) {
    val valid = validRatingOrNull(rating) ?: return
    val colors = MonoThemeTokens.colors
    val tone = colors.ratingScale.colorOf(ratingBand(valid))
    val locale = LocalConfiguration.current.locales[0]
    val score = remember(valid, locale) { formatScore(valid, locale) }
    val meta = MonoThemeTokens.typography.meta
    val bold = meta.copy(fontWeight = FontWeight.Bold)
    val ink = scoreColor ?: colors.onBackground
    if (size == RatingBadgeSize.CARD) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(6.dp)) { drawCircle(tone) }
            MonoText(score, style = bold, color = ink, maxLines = 1, textDirection = TextDirection.Ltr)
        }
        return
    }
    val providerLabel = stringResource(R.string.rating_source_provider)
    val label = when (source) {
        RatingSource.IMDB -> "IMDb"
        RatingSource.TMDB -> "TMDB"
        RatingSource.PROVIDER -> providerLabel
    }
    // About the height of a capital letter, so the gauge sits on the baseline like the score.
    val gauge = with(LocalDensity.current) { (meta.fontSize.toDp() * 0.78f).coerceAtLeast(11.dp) }
    Row(
        modifier
            .background(colors.onBackground.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .padding(horizontal = 7.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        RatingGauge(valid.toFloat() / 10f, tone, colors.onBackground.copy(alpha = 0.20f), gauge, Modifier.alignBy { it.measuredHeight })
        MonoText(
            text = score,
            modifier = Modifier.alignByBaseline(),
            style = bold,
            color = ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        MonoText(
            text = label,
            modifier = Modifier.alignByBaseline(),
            style = meta.copy(fontSize = meta.fontSize * 0.85f),
            color = colors.onSurfaceMuted,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}

/** A score gauge: a full track, and the arc from 12 o'clock filled to the score (mirrored in RTL). */
@Composable
private fun RatingGauge(fraction: Float, tone: Color, track: Color, diameter: Dp, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.size(diameter)) {
        val stroke = Stroke(width = minOf(3.dp.toPx(), size.minDimension * 0.32f), cap = StrokeCap.Butt)
        val inset = stroke.width / 2f
        val arc = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        drawArc(tone, -90f, if (rtl) -sweep else sweep, false, Offset(inset, inset), arc, style = stroke)
    }
}

@Composable
private fun PreviewPanel(backdrop: Color, rtl: Boolean = false) {
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(Modifier.background(backdrop).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(4.2 to RatingSource.PROVIDER, 5.8 to RatingSource.TMDB, 7.0 to RatingSource.IMDB, 8.0 to RatingSource.IMDB, 9.1 to RatingSource.IMDB)
                .forEach { (score, source) ->
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        MonoRatingBadge(score, source)
                        MonoText("2016", style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted)
                        MonoRatingBadge(score, source, size = RatingBadgeSize.CARD)
                    }
                }
            HeroFacts(8.9, RatingSource.IMDB, if (rtl) listOf("دراما", "ساعة ونصف", "٢٠٢٥") else listOf("Drama", "1h 52m", "2025"), ageRating = "16")
        }
    }
}

@Preview(widthDp = 360, heightDp = 420)
@Composable
private fun MonoRatingBadgeDarkPreview() {
    MonoTheme(MonoFormFactor.TV, MonoThemeId.MIDNIGHT, darkTheme = true) {
        Column {
            PreviewPanel(Color(0xFF14181B))
            PreviewPanel(Color(0xFF14181B), rtl = true)
        }
    }
}

@Preview(widthDp = 360, heightDp = 420)
@Composable
private fun MonoRatingBadgeLightPreview() {
    MonoTheme(MonoFormFactor.TV, MonoThemeId.MIDNIGHT, darkTheme = false) {
        Column {
            PreviewPanel(Color(0xFFF1EFE8))
            PreviewPanel(Color(0xFFF1EFE8), rtl = true)
        }
    }
}
