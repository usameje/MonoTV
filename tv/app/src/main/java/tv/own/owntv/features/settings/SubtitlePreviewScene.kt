package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A calm evening scene behind the subtitle preview so box transparency is easy to judge. */
@Composable
internal fun Modifier.previewScene(): Modifier {
    val colors = MonoThemeTokens.colors
    val background = colors.background
    val surface = colors.surface
    val accent = colors.accent
    return drawWithCache {
        val sky = Brush.verticalGradient(
            0f to lerp(background, accent, 0.10f),
            0.55f to lerp(background, accent, 0.32f),
            0.85f to lerp(background, accent, 0.55f),
        )
        val glow = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.55f), accent.copy(alpha = 0f)),
            center = Offset(size.width * 0.64f, size.height * 0.30f),
            radius = size.width * 0.34f,
        )
        val hill = Path().apply {
            moveTo(0f, size.height * 0.80f)
            cubicTo(size.width * 0.18f, size.height * 0.72f, size.width * 0.38f, size.height * 0.69f, size.width * 0.55f, size.height * 0.80f)
            cubicTo(size.width * 0.72f, size.height * 0.91f, size.width * 0.88f, size.height * 0.85f, size.width, size.height * 0.74f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }
        val hillColor = lerp(background, surface, 0.28f)
        onDrawBehind {
            drawRect(sky)
            drawRect(glow)
            drawPath(hill, hillColor)
        }
    }
}
