package tv.own.owntv.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlin.math.cos
import kotlin.math.sin
import tv.own.owntv.ui.shared.profile.ProfileFace
import tv.own.owntv.ui.shared.profile.ProfileFaceIds
import tv.own.owntv.ui.shared.profile.facePalette
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The shades [facePalette] knows. */
private const val FACE_SHADES = 5

/**
 * The one profile portrait in the app, always clipped to a circle:
 * - `-1`: the first letter of [name] (or person icon when blank) on the accent disc.
 * - `10..29`: the drawn face in the theme's accent tones.
 * - `0..9`: the older symbol on an accent-toned disc in one ink.
 * - Non-blank [picturePath]: covers the drawn portrait, cropped to the circle.
 */
@Composable
fun ProfilePortrait(
    avatarId: Int,
    name: String,
    picturePath: String = "",
    modifier: Modifier = Modifier,
) {
    Box(modifier.clip(CircleShape)) {
        // The drawn portrait stays underneath the picture as a fallback while loading or if the file is gone.
        when {
            avatarId == -1 -> InitialPortrait(name, Modifier.matchParentSize())
            ProfileFaceIds.has(avatarId) -> ProfileFace(
                avatarId = avatarId,
                accent = MonoThemeTokens.colors.accent,
                modifier = Modifier.matchParentSize(),
            )
            else -> LegacyTilePortrait(avatarId, MonoThemeTokens.colors.accent, Modifier.matchParentSize())
        }
        if (picturePath.isNotBlank()) {
            AsyncImage(
                model = java.io.File(picturePath),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize(),
            )
        }
    }
}

@Composable
private fun InitialPortrait(name: String, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    BoxWithConstraints(modifier.background(colors.accent, CircleShape), contentAlignment = Alignment.Center) {
        val side = minOf(maxWidth, maxHeight)
        if (name.isBlank()) {
            OwnTVIcon(OwnTVIcon.PERSON, colors.onAccent, Modifier.size(side * 0.46f))
        } else {
            val fontSize = with(LocalDensity.current) { (side * 0.4f).coerceAtLeast(1.dp).toSp() }
            MonoText(
                text = name.take(1).uppercase(),
                style = MonoThemeTokens.typography.title.copy(fontSize = fontSize, lineHeight = fontSize),
                color = colors.onAccent,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LegacyTilePortrait(avatarId: Int, accent: Color, modifier: Modifier) {
    val index = ((avatarId % OwnTVAvatars.COUNT) + OwnTVAvatars.COUNT) % OwnTVAvatars.COUNT
    val palette = remember(index, accent) { facePalette(index % FACE_SHADES, accent) }
    Canvas(modifier = modifier) {
        drawRect(brush = Brush.verticalGradient(listOf(palette.top, palette.bottom)))
        if (index < 5) drawLegacyFirst(index, palette.ink, palette.ground)
        else drawLegacySecond(index, palette.ink, palette.ground)
    }
}

private fun DrawScope.drawLegacyFirst(index: Int, ink: Color, ground: Color) {
    val s = size.minDimension
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    when (index) {
        0 -> { // Lightning bolt
            drawPath(poly(listOf(p(0.57f, 0.13f), p(0.31f, 0.55f), p(0.47f, 0.55f), p(0.42f, 0.87f), p(0.71f, 0.41f), p(0.53f, 0.41f), p(0.61f, 0.13f))), ink, style = Fill)
        }
        1 -> { // Sword
            drawPath(poly(listOf(p(0.5f, 0.12f), p(0.57f, 0.22f), p(0.57f, 0.60f), p(0.43f, 0.60f), p(0.43f, 0.22f))), ink, style = Fill)
            drawRoundRect(ink, topLeft = p(0.33f, 0.59f), size = Size(0.34f * s, 0.06f * s), cornerRadius = CornerRadius(0.02f * s))
            drawRoundRect(ink, topLeft = p(0.455f, 0.65f), size = Size(0.09f * s, 0.18f * s), cornerRadius = CornerRadius(0.02f * s))
            drawCircle(ink, 0.045f * s, p(0.5f, 0.86f))
        }
        2 -> { // Tree
            drawRoundRect(ink, topLeft = p(0.45f, 0.54f), size = Size(0.10f * s, 0.31f * s), cornerRadius = CornerRadius(0.02f * s))
            drawCircle(ink, 0.20f * s, p(0.5f, 0.38f))
            drawCircle(ink, 0.145f * s, p(0.33f, 0.47f))
            drawCircle(ink, 0.145f * s, p(0.67f, 0.47f))
        }
        3 -> { // Car
            drawRoundRect(ink, topLeft = p(0.32f, 0.35f), size = Size(0.36f * s, 0.18f * s), cornerRadius = CornerRadius(0.05f * s))
            drawRoundRect(ink, topLeft = p(0.15f, 0.49f), size = Size(0.70f * s, 0.16f * s), cornerRadius = CornerRadius(0.07f * s))
            for (wx in listOf(0.34f, 0.66f)) {
                drawCircle(ground, 0.088f * s, p(wx, 0.66f))
                drawCircle(ink, 0.068f * s, p(wx, 0.66f))
                drawCircle(ground, 0.030f * s, p(wx, 0.66f))
            }
        }
        4 -> { // Football
            val c = p(0.5f, 0.5f)
            drawCircle(ink, 0.30f * s, c, style = Fill)
            drawPath(pentagon(c, 0.10f * s), ground, style = Fill)
            for (k in 0 until 5) {
                val a = -Math.PI / 2 + k * 2 * Math.PI / 5
                val v = Offset(c.x + (0.10f * s * cos(a)).toFloat(), c.y + (0.10f * s * sin(a)).toFloat())
                val outer = Offset(c.x + (0.27f * s * cos(a)).toFloat(), c.y + (0.27f * s * sin(a)).toFloat())
                drawLine(ground, v, outer, strokeWidth = 0.035f * s, cap = StrokeCap.Round)
            }
        }
    }
}

private fun DrawScope.drawLegacySecond(index: Int, ink: Color, ground: Color) {
    val s = size.minDimension
    fun p(x: Float, y: Float) = Offset(x * s, y * s)
    when (index) {
        5 -> { // Rocket
            drawRoundRect(ink, topLeft = p(0.40f, 0.32f), size = Size(0.20f * s, 0.34f * s), cornerRadius = CornerRadius(0.10f * s))
            drawPath(poly(listOf(p(0.40f, 0.34f), p(0.50f, 0.14f), p(0.60f, 0.34f))), ink, style = Fill)
            drawCircle(ground, 0.06f * s, p(0.50f, 0.41f))
            drawPath(poly(listOf(p(0.40f, 0.54f), p(0.29f, 0.68f), p(0.40f, 0.63f))), ink, style = Fill)
            drawPath(poly(listOf(p(0.60f, 0.54f), p(0.71f, 0.68f), p(0.60f, 0.63f))), ink, style = Fill)
            drawPath(poly(listOf(p(0.44f, 0.69f), p(0.50f, 0.85f), p(0.56f, 0.69f))), ink, style = Fill)
        }
        6 -> { // Crown
            drawPath(poly(listOf(p(0.26f, 0.64f), p(0.32f, 0.40f), p(0.42f, 0.56f), p(0.50f, 0.34f), p(0.58f, 0.56f), p(0.68f, 0.40f), p(0.74f, 0.64f))), ink, style = Fill)
            drawRoundRect(ink, topLeft = p(0.26f, 0.62f), size = Size(0.48f * s, 0.10f * s), cornerRadius = CornerRadius(0.02f * s))
        }
        7 -> { // Heart
            drawCircle(ink, 0.155f * s, p(0.37f, 0.41f))
            drawCircle(ink, 0.155f * s, p(0.63f, 0.41f))
            drawPath(poly(listOf(p(0.225f, 0.45f), p(0.775f, 0.45f), p(0.50f, 0.82f))), ink, style = Fill)
        }
        8 -> { // Music note
            drawCircle(ink, 0.085f * s, p(0.36f, 0.66f))
            drawCircle(ink, 0.085f * s, p(0.64f, 0.60f))
            drawRoundRect(ink, topLeft = p(0.435f, 0.30f), size = Size(0.035f * s, 0.36f * s), cornerRadius = CornerRadius(0.01f * s))
            drawRoundRect(ink, topLeft = p(0.715f, 0.26f), size = Size(0.035f * s, 0.34f * s), cornerRadius = CornerRadius(0.01f * s))
            drawPath(poly(listOf(p(0.435f, 0.27f), p(0.75f, 0.23f), p(0.75f, 0.33f), p(0.435f, 0.37f))), ink, style = Fill)
        }
        9 -> { // Gamepad
            drawRoundRect(ink, topLeft = p(0.16f, 0.41f), size = Size(0.68f * s, 0.22f * s), cornerRadius = CornerRadius(0.11f * s))
            drawRoundRect(ground, topLeft = p(0.26f, 0.50f), size = Size(0.13f * s, 0.04f * s), cornerRadius = CornerRadius(0.01f * s))
            drawRoundRect(ground, topLeft = p(0.305f, 0.455f), size = Size(0.04f * s, 0.13f * s), cornerRadius = CornerRadius(0.01f * s))
            drawCircle(ground, 0.03f * s, p(0.64f, 0.49f))
            drawCircle(ground, 0.03f * s, p(0.71f, 0.55f))
        }
    }
}

private fun poly(pts: List<Offset>): Path = Path().apply {
    pts.forEachIndexed { i, o -> if (i == 0) moveTo(o.x, o.y) else lineTo(o.x, o.y) }
    close()
}

private fun pentagon(center: Offset, r: Float): Path = Path().apply {
    for (i in 0 until 5) {
        val a = -Math.PI / 2 + i * 2 * Math.PI / 5
        val x = center.x + (r * cos(a)).toFloat()
        val y = center.y + (r * sin(a)).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}
