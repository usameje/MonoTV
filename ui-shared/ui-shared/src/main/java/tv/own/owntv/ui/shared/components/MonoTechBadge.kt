package tv.own.owntv.ui.shared.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How a [MonoTechBadge] reads: a plain fact, or a warning (a cinema recording such as CAM or TS). */
enum class TechBadgeTone { Normal, Warning }

/**
 * The one badge of the app: the age rating ("16", "PG-13"), quality ("4K", "HD"), HDR, audio ("5.1",
 * "Atmos"), subtitles and the CAM / TS warning. One facts line tall, `shapes.small`, the same padding at
 * both ends, the text bold and centred both ways, western digits, left to right in every language
 * (they are technical tokens). A [TechBadgeTone.Warning] badge takes the palette's `error` colour for its
 * fill and ink; [ink] only colours a normal one.
 */
@Composable
fun MonoTechBadge(
    text: String,
    modifier: Modifier = Modifier,
    tone: TechBadgeTone = TechBadgeTone.Normal,
    ink: Color = MonoThemeTokens.colors.onSurfaceMuted,
    textModifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val warning = tone == TechBadgeTone.Warning
    Box(
        modifier = modifier
            .height(ratingLineHeight())
            .background(
                if (warning) colors.error.copy(alpha = 0.22f) else colors.onBackground.copy(alpha = 0.16f),
                MonoThemeTokens.shapes.small,
            )
            .padding(horizontal = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text.westernDigits(),
            modifier = textModifier,
            style = MonoThemeTokens.typography.meta.centeredInLine().copy(fontWeight = FontWeight.Bold),
            color = if (warning) colors.error else ink,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

/** A badge with its tone, as the details resolver hands them out. */
data class TechBadge(val text: String, val tone: TechBadgeTone = TechBadgeTone.Normal)
