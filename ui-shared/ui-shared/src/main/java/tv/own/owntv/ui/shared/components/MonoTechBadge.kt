package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * True inside a focused control drawn on `focusFill` (a focused [MonoSidePanelRow]): a [MonoTechBadge]
 * there takes its focused look by itself, so every row that shows badges gets it.
 */
val LocalOnFocusFill = compositionLocalOf { false }

/** How a [MonoTechBadge] reads: a plain fact, or a warning (a cinema recording such as CAM or TS). */
enum class TechBadgeTone { Normal, Warning }

/**
 * The one badge of the app: the age rating ("+12", [AgeRatingBox]), quality ("4K", "FHD", "HD"), HDR, audio ("5.1",
 * "Atmos"), subtitles and the CAM / TS warning. One facts line tall, `shapes.small`, the same padding at
 * both ends, the text bold and centred both ways, western digits, left to right in every language
 * (they are technical tokens). A [TechBadgeTone.Warning] badge takes the palette's `error` colour for its
 * fill and ink; [ink] only colours a normal one. On a focused (light) row, [onFocusFill], the box keeps
 * its shape with a contrasting `onFocus` tint and `onFocus` ink (§3), so it never melts into the fill.
 * [onPicture] is for a badge that lies on artwork: `badgeOnPicture`, translucent, with `onBackground` ink.
 * [light] is the player's look over the video: a white, slightly see-through box with dark `onFocus` ink.
 * [fill] replaces the box colour of a normal badge, as [ink] does its text colour.
 * [compact] is for the corner of a small card: the same box a quarter smaller, [compactBadgeHeight] tall.
 * [height] is for a badge beside another kind: a hero's badges are as tall as its rating chip ([HeroFacts]).
 */
@Composable
fun MonoTechBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: TechBadgeTone = TechBadgeTone.Normal,
    ink: Color = Color.Unspecified,
    textModifier: Modifier = Modifier,
    onFocusFill: Boolean = LocalOnFocusFill.current,
    onPicture: Boolean = false,
    compact: Boolean = false,
    light: Boolean = false,
    fill: Color = Color.Unspecified,
    height: Dp = if (compact) compactBadgeHeight() else ratingLineHeight(),
) {
    val scale = if (compact) COMPACT_SCALE else 1f
    val meta = MonoThemeTokens.typography.meta
    val (toneFill, textInk) = techBadgeColors(MonoThemeTokens.colors, tone, onFocusFill, ink, onPicture, light)
    val box = if (fill.isSpecified && tone == TechBadgeTone.Normal) fill else toneFill
    Box(
        modifier = modifier
            .height(height)
            .background(box, MonoThemeTokens.shapes.small)
            .padding(horizontal = 6.dp * scale),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text.westernDigits(),
            modifier = textModifier,
            style = meta.centeredInLine().copy(fontWeight = FontWeight.Bold, fontSize = meta.fontSize * scale, lineHeight = meta.lineHeight * scale),
            color = textInk,
            maxLines = 1,
            overflow = TextOverflow.Visible,
            textDirection = TextDirection.Ltr,
        )
    }
}

private const val COMPACT_SCALE = 0.75f

/** The height of a compact [MonoTechBadge], for a mark beside it. */
@Composable
fun compactBadgeHeight(): Dp = ratingLineHeight() * COMPACT_SCALE

/** The badge's fill and ink: warning, on a picture, on a focused row, or plain; an explicit [ink] wins for a normal badge. */
internal fun techBadgeColors(
    colors: MonoColors,
    tone: TechBadgeTone,
    onFocusFill: Boolean,
    ink: Color,
    onPicture: Boolean = false,
    light: Boolean = false,
): Pair<Color, Color> {
    val warning = tone == TechBadgeTone.Warning
    val fill = when {
        warning -> colors.error.copy(alpha = 0.22f)
        light -> colors.focusFill.copy(alpha = LIGHT_FILL_ALPHA)
        onPicture -> colors.badgeOnPicture
        onFocusFill -> colors.onFocus.copy(alpha = FOCUSED_FILL_ALPHA)
        else -> colors.badgeFill
    }
    val textInk = when {
        warning -> colors.error
        ink.isSpecified -> ink
        light -> colors.onFocus
        onPicture -> colors.onBackground
        onFocusFill -> colors.onFocus
        else -> colors.onSurfaceMuted
    }
    return fill to textInk
}

/** The focused box's `onFocus` tint: a visible step on `focusFill`. */
private const val FOCUSED_FILL_ALPHA = 0.14f

/** The light box: the picture shows through a little, and the dark ink still reads over black. */
internal const val LIGHT_FILL_ALPHA = 0.85f

/** One badge of a resolved line: an age badge as [AgeRatingBox], any other by its text and tone. */
@Composable
fun MonoTechBadge(badge: TechBadge, modifier: Modifier = Modifier, height: Dp = ratingLineHeight()) {
    val tier = badge.ageTier
    if (tier != null) AgeRatingBox(tier, Color.Unspecified, modifier, height)
    else MonoTechBadge(badge.text, modifier, badge.tone, height = height)
}

/** A badge with its tone, as the details resolver hands them out; [ageTier] marks the age badge. */
data class TechBadge(val text: String, val tone: TechBadgeTone = TechBadgeTone.Normal, val ageTier: Int? = null)

/** The quality badges ([TechBadge.text]), best first. */
val QUALITY_BADGES = listOf("8K", "4K", "FHD", "HD")

/** Whether a facts line that is too long keeps this badge: age, CAM / TS and quality stay; HDR, audio and CC may go. */
fun TechBadge.staysInFacts(): Boolean = ageTier != null || tone == TechBadgeTone.Warning || text in QUALITY_BADGES

/** The age badge of [tier] ([ageTierOf]). */
fun ageBadge(tier: Int): TechBadge = TechBadge(ageTierLabel(tier), ageTier = tier)
