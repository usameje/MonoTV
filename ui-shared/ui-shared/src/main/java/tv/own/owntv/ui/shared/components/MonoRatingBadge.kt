package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import java.util.Locale
import tv.own.owntv.ui.shared.R
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.platform.LocalLayoutDirection

/** Where the badge is used: the chip of a hero or details page, or the dot and score under a card. */
enum class RatingBadgeSize { CHIP, CARD }

/** "8.9", with a western digit in every language. */
internal fun formatScore(rating: Double, locale: Locale): String = String.format(locale, "%.1f", rating).westernDigits()

/**
 * [this] with no font padding and the line box trimmed to the glyphs on both sides, so text sits on the
 * centre line of whatever holds it instead of being pushed down by the font's ascent padding.
 */
fun TextStyle.centeredInLine(): TextStyle = copy(
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both),
)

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
    val meta = MonoThemeTokens.typography.meta.centeredInLine()
    val bold = meta.copy(fontWeight = FontWeight.Bold)
    val ink = scoreColor ?: colors.onBackground
    if (size == RatingBadgeSize.CARD) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(6.dp).testTag("rating_dot")) { drawCircle(tone) }
            MonoText(score, modifier = Modifier.testTag("rating_score"), style = bold, color = ink, maxLines = 1, textDirection = TextDirection.Ltr)
        }
        return
    }
    val providerLabel = stringResource(R.string.rating_source_provider)
    val label = when (source) {
        RatingSource.IMDB -> "IMDb"
        RatingSource.TMDB -> "TMDB"
        RatingSource.PROVIDER -> providerLabel
    }
    // 1.2 times the height of a capital letter; the three parts share one centre line.
    val gauge = with(LocalDensity.current) { (meta.fontSize.toDp() * 0.72f * 1.2f).coerceAtLeast(12.dp) }
    // The chip is one facts line plus 2dp either side; ring, score and source sit on its centre line.
    Row(
        modifier
            .height(ratingLineHeight() + 4.dp)
            .background(colors.onBackground.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RatingGauge(valid.toFloat() / 10f, tone, colors.onBackground.copy(alpha = 0.20f), gauge)
        MonoText(
            text = score,
            modifier = Modifier.testTag("rating_score"),
            style = bold,
            color = ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        MonoText(
            text = label,
            modifier = Modifier.testTag("rating_source"),
            style = meta.copy(fontSize = meta.fontSize * 0.85f),
            color = colors.onSurfaceMuted,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}

/**
 * The badge's score ring on its own, for a list row: the arc filled to [rating] / 10 in the colour of its
 * band, on a track in [tint]. No rating draws the empty ring, in [tint] only. [colored] false (a focused
 * light row) keeps the band but in the shade made for the focus fill, so it stays readable there.
 */
@Composable
fun MonoRatingRing(rating: Double?, tint: Color, modifier: Modifier = Modifier, diameter: Dp = 18.dp, colored: Boolean = true) {
    val valid = validRatingOrNull(rating)
    val scale = if (colored) MonoThemeTokens.colors.ratingScale else MonoThemeTokens.colors.ratingScaleOnFocus
    val tone = if (valid != null) scale.colorOf(ratingBand(valid)) else tint
    Box(modifier.size(diameter)) {
        RatingGauge((valid ?: 0.0).toFloat() / 10f, tone, tint.copy(alpha = 0.32f), diameter)
    }
}

/** A score gauge: a full track, and the arc from 12 o'clock filled to the score (mirrored in RTL). */
@Composable
private fun RatingGauge(fraction: Float, tone: Color, track: Color, diameter: Dp) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.size(diameter).testTag("rating_ring")) {
        val stroke = Stroke(width = minOf(2.dp.toPx(), size.minDimension * 0.32f), cap = StrokeCap.Butt)
        val inset = stroke.width / 2f
        val arc = Size(size.width - stroke.width, size.height - stroke.width)
        drawArc(track, 0f, 360f, false, Offset(inset, inset), arc, style = stroke)
        val sweep = 360f * fraction.coerceIn(0f, 1f)
        drawArc(tone, -90f, if (rtl) -sweep else sweep, false, Offset(inset, inset), arc, style = stroke)
    }
}


@Composable
private fun BandsPanel(backdrop: Color, rtl: Boolean) {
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
        }
    }
}

/** Preview aid: a 1dp magenta line through the middle of the element, horizontal and vertical. */
internal fun Modifier.centerGuides(): Modifier = drawWithContent {
    drawContent()
    val guide = Color(0xFFFF00FF)
    drawLine(guide, Offset(0f, size.height / 2f), Offset(size.width, size.height / 2f), 1.dp.toPx())
    drawLine(guide, Offset(size.width / 2f, 0f), Offset(size.width / 2f, size.height), 1.dp.toPx())
}

@Composable
private fun CenterGuidePanel(backdrop: Color, rtl: Boolean) {
    val direction = if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
    CompositionLocalProvider(LocalLayoutDirection provides direction) {
        Column(Modifier.background(backdrop).padding(8.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            listOf(4.2 to RatingSource.PROVIDER, 7.0 to RatingSource.TMDB, 8.9 to RatingSource.IMDB).forEach { (score, source) ->
                MonoRatingBadge(score, source, Modifier.centerGuides())
            }
            // The facts line: age box, dot and text share the line's centre.
            HeroFacts(8.2, RatingSource.IMDB, listOf("Drama", "2025"), ageRating = "16", modifier = Modifier.centerGuides())
            HeroFacts(null, RatingSource.IMDB, emptyList(), ageRating = "PG-13", modifier = Modifier.centerGuides())
        }
    }
}

/** The 1dp guides run through the centre of each chip and age box; ring, score and source must straddle the horizontal one. */
@Preview(widthDp = 440, heightDp = 300)
@Composable
private fun CenterGuideLtrPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = true) { CenterGuidePanel(Color(0xFF14181B), rtl = false) }
}

@Preview(widthDp = 440, heightDp = 300)
@Composable
private fun CenterGuideRtlPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = true) { CenterGuidePanel(Color(0xFF14181B), rtl = true) }
}

@Preview(widthDp = 420, heightDp = 400)
@Composable
private fun MonoRatingBadgeDarkPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = true) {
        Row {
            BandsPanel(Color(0xFF14181B), rtl = false)
            BandsPanel(Color(0xFF14181B), rtl = true)
        }
    }
}

@Preview(widthDp = 420, heightDp = 400)
@Composable
private fun MonoRatingBadgeLightPreview() {
    MonoTheme(MonoFormFactor.TV, darkTheme = false) {
        Row {
            BandsPanel(Color(0xFFF1EFE8), rtl = false)
            BandsPanel(Color(0xFFF1EFE8), rtl = true)
        }
    }
}
