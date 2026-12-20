package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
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
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.platform.LocalLayoutDirection

/** Where the badge is used: inline in a facts line ([HERO], [DETAILS]) or under a card ([CARD]). */
enum class RatingBadgeSize { HERO, DETAILS, CARD }

/** The per-source tint: muted amber (IMDb), muted teal (TMDB), neutral grey (provider). */
internal fun ratingTint(source: RatingSource): Color = when (source) {
    RatingSource.IMDB -> Color(0xFFD9A94A)
    RatingSource.TMDB -> Color(0xFF55B3A6)
    RatingSource.PROVIDER -> Color(0xFFB4B8BD)
}

/** "8.9", with a western digit in every language. */
internal fun formatScore(rating: Double, locale: Locale): String = String.format(locale, "%.1f", rating).westernDigits()

/** The height of one facts line, so rows holding a badge keep it with or without a rating. */
@Composable
fun ratingLineHeight(): Dp = with(LocalDensity.current) { MonoThemeTokens.typography.meta.lineHeight.toDp() }

/**
 * The one rating badge, text only (no logos). In a facts line it is bare, with no pill or border:
 * a small gauge (a full track, with an arc from 12 o'clock filled to score/10 in the source tint),
 * the bold score at the facts line's size, and the source in small caps, all on one baseline. On a
 * card it is a tiny tinted dot and the bold tinted score. Draws nothing without a valid rating.
 */
@Composable
fun MonoRatingBadge(
    rating: Double?,
    source: RatingSource,
    modifier: Modifier = Modifier,
    size: RatingBadgeSize = RatingBadgeSize.HERO,
    scoreColor: Color? = null,
) {
    val valid = validRatingOrNull(rating) ?: return
    val tint = ratingTint(source)
    val locale = LocalConfiguration.current.locales[0]
    val score = remember(valid, locale) { formatScore(valid, locale) }
    val meta = MonoThemeTokens.typography.meta
    val bold = meta.copy(fontWeight = FontWeight.Bold)
    if (size == RatingBadgeSize.CARD) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            Canvas(Modifier.size(5.dp)) { drawCircle(tint) }
            MonoText(score, style = bold, color = tint, maxLines = 1, textDirection = TextDirection.Ltr)
        }
        return
    }
    val providerLabel = stringResource(R.string.rating_source_provider)
    val label = remember(source, providerLabel, locale) {
        when (source) {
            RatingSource.IMDB -> "IMDb"
            RatingSource.TMDB -> "TMDB"
            RatingSource.PROVIDER -> providerLabel
        }.uppercase(locale)
    }
    // About the height of a capital letter, so the gauge sits on the baseline like the score.
    val gauge = with(LocalDensity.current) { (meta.fontSize.toDp() * 0.78f).coerceAtLeast(11.dp) }
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        RatingGauge(valid.toFloat() / 10f, tint, gauge, Modifier.alignBy { it.measuredHeight })
        MonoText(
            text = score,
            modifier = Modifier.alignByBaseline(),
            style = bold,
            color = scoreColor ?: MonoThemeTokens.colors.onBackground,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        MonoText(
            text = label,
            modifier = Modifier.alignByBaseline(),
            style = meta.copy(fontSize = meta.fontSize * 0.72f, fontWeight = FontWeight.Medium, letterSpacing = 0.5.sp),
            color = tint,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}

/** A score gauge: full track at 20% white, the arc from 12 o'clock in the tint (mirrored in RTL). */
@Composable
private fun RatingGauge(fraction: Float, tint: Color, diameter: Dp, modifier: Modifier) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(modifier.size(diameter)) {
        val stroke = Stroke(width = minOf(3.dp.toPx(), size.minDimension * 0.32f), cap = StrokeCap.Butt)
        val inset = stroke.width / 2f
        val arc = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(Color.White.copy(alpha = 0.20f), 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        drawArc(tint, -90f, if (rtl) -sweep else sweep, false, Offset(inset, inset), arc, style = stroke)
    }
}

@Preview(widthDp = 480, heightDp = 300)
@Composable
private fun MonoRatingBadgePreview() {
    MonoTheme(MonoFormFactor.TV) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            // Dark hero scrim, and a bright backdrop under the hero's own gradient.
            listOf(Color(0xFF14181B), Color(0xFF8C8A7E)).forEach { backdrop ->
                Column(Modifier.background(backdrop).padding(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    HeroFacts(8.9, RatingSource.IMDB, listOf("2025", "1h 52m", "Drama"))
                    HeroFacts(7.4, RatingSource.TMDB, listOf("2016", "2 seasons"))
                    HeroFacts(6.1, RatingSource.PROVIDER, listOf("2019"))
                    Row {
                        Spacer(Modifier.width(1.dp))
                        MonoRatingBadge(8.0, RatingSource.IMDB, size = RatingBadgeSize.CARD)
                    }
                }
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                Column(Modifier.background(Color(0xFF14181B)).padding(8.dp)) {
                    HeroFacts(8.9, RatingSource.IMDB, listOf("٢٠٢٥", "ساعة ونصف", "دراما"))
                }
            }
        }
    }
}
