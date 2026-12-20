package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Locale
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How big the badge is: a hero's, a details page's, or a card's. */
enum class RatingBadgeSize(val ring: Dp, val scoreSp: Float, val labelSp: Float, val padH: Dp, val padV: Dp, val showLabel: Boolean) {
    HERO(ring = 22.dp, scoreSp = 16f, labelSp = 10f, padH = 10.dp, padV = 4.dp, showLabel = true),
    DETAILS(ring = 18.dp, scoreSp = 14f, labelSp = 9f, padH = 8.dp, padV = 3.dp, showLabel = true),
    CARD(ring = 13.dp, scoreSp = 11f, labelSp = 8f, padH = 6.dp, padV = 2.dp, showLabel = false),
}

/** The per-source tint: muted amber (IMDb), muted teal (TMDB), neutral grey (provider). */
internal fun ratingTint(source: RatingSource): Color = when (source) {
    RatingSource.IMDB -> Color(0xFFD9A94A)
    RatingSource.TMDB -> Color(0xFF55B3A6)
    RatingSource.PROVIDER -> Color(0xFFB4B8BD)
}

/** "8.9", with a western digit in every language. */
internal fun formatScore(rating: Double, locale: Locale): String = String.format(locale, "%.1f", rating).westernDigits()

/**
 * The one rating badge: a translucent dark pill (so it reads on bright and dark backdrops in every
 * theme) with a thin ring filled to score/10, the bold score, and the source as a tiny text label
 * (no logos). Draws nothing when there is no valid rating.
 */
@Composable
fun MonoRatingBadge(
    rating: Double?,
    source: RatingSource,
    modifier: Modifier = Modifier,
    size: RatingBadgeSize = RatingBadgeSize.HERO,
) {
    val valid = validRatingOrNull(rating) ?: return
    val tint = ratingTint(source)
    val locale = LocalConfiguration.current.locales[0]
    val score = remember(valid, locale) { formatScore(valid, locale) }
    val providerLabel = stringResource(R.string.rating_source_provider)
    val label = when (source) {
        RatingSource.IMDB -> "IMDb"
        RatingSource.TMDB -> "TMDB"
        RatingSource.PROVIDER -> providerLabel
    }
    val shape = RoundedCornerShape(percent = 50)
    val typography = MonoThemeTokens.typography.meta
    Row(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.55f), shape)
            .border(1.dp, tint.copy(alpha = 0.45f), shape)
            .padding(horizontal = size.padH, vertical = size.padV),
        horizontalArrangement = Arrangement.spacedBy(size.padH * 0.6f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RatingRing(valid.toFloat() / 10f, tint, size.ring)
        MonoText(
            text = score,
            style = typography.copy(fontSize = size.scoreSp.sp, fontWeight = FontWeight.Bold),
            color = Color.White,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        if (size.showLabel) {
            MonoText(
                text = label,
                style = typography.copy(fontSize = size.labelSp.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.6.sp),
                color = tint,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
        }
    }
}

@Composable
private fun RatingRing(fraction: Float, tint: Color, diameter: Dp) {
    Box(Modifier.size(diameter)) {
        Canvas(Modifier.size(diameter)) {
            val stroke = Stroke(width = size.minDimension * 0.14f, cap = StrokeCap.Round)
            val inset = stroke.width / 2f
            val arc = Size(size.width - stroke.width, size.height - stroke.width)
            drawArc(Color.White.copy(alpha = 0.22f), 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
            drawArc(tint, -90f, 360f * fraction.coerceIn(0f, 1f), false, Offset(inset, inset), arc, style = stroke)
        }
    }
}

@Preview(widthDp = 420, heightDp = 190)
@Composable
private fun MonoRatingBadgePreview() {
    MonoTheme(MonoFormFactor.TV) {
        androidx.compose.foundation.layout.Column(
            Modifier.background(Color(0xFFEDE6D6)).padding(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonoRatingBadge(8.9, RatingSource.IMDB, size = RatingBadgeSize.HERO)
                MonoRatingBadge(7.4, RatingSource.TMDB, size = RatingBadgeSize.HERO)
                MonoRatingBadge(6.1, RatingSource.PROVIDER, size = RatingBadgeSize.HERO)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonoRatingBadge(8.9, RatingSource.IMDB, size = RatingBadgeSize.DETAILS)
                MonoRatingBadge(7.4, RatingSource.TMDB, size = RatingBadgeSize.DETAILS)
                MonoRatingBadge(6.1, RatingSource.PROVIDER, size = RatingBadgeSize.DETAILS)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MonoRatingBadge(8.9, RatingSource.IMDB, size = RatingBadgeSize.CARD)
                MonoRatingBadge(7.4, RatingSource.TMDB, size = RatingBadgeSize.CARD)
                MonoRatingBadge(6.1, RatingSource.PROVIDER, size = RatingBadgeSize.CARD)
            }
        }
    }
}
