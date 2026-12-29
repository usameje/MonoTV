package tv.own.owntv.ui.shared.profile

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawStyle
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import kotlin.math.abs

/**
 * Avatar ids for the 20 drawn profile faces ([FIRST]..`FIRST + COUNT - 1`).
 *
 * The ids 0..9 are the older drawn tiles and stay what they are, because the id is stored,
 * backed up and synced.
 */
object ProfileFaceIds {
    const val FIRST = 10
    const val COUNT = 20
    val all: List<Int> = List(COUNT) { FIRST + it }
    fun has(avatarId: Int): Boolean = avatarId in FIRST until FIRST + COUNT
}

internal data class FaceTint(val hue: Float, val strength: Float)

internal fun faceTint(accent: Color): FaceTint {
    val r = accent.red
    val g = accent.green
    val b = accent.blue
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    if (delta <= 0f) return FaceTint(hue = 0f, strength = 0f)
    val lightness = (max + min) / 2f
    val denom = 1f - abs(2f * lightness - 1f)
    val strength = if (denom <= 0f) 0f else (delta / denom).coerceIn(0f, 1f)
    val sector = when (max) {
        r -> (g - b) / delta + if (g < b) 6f else 0f
        g -> (b - r) / delta + 2f
        else -> (r - g) / delta + 4f
    }
    val hue = ((sector * 60f) % 360f + 360f) % 360f
    return FaceTint(hue = hue, strength = strength)
}

/**
 * Draws profile face `avatarId - ProfileFaceIds.FIRST` in [accent]'s hue and strength, filling
 * the canvas square (the caller clips to the desired shape).
 */
@Composable
fun ProfileFace(avatarId: Int, accent: Color, modifier: Modifier = Modifier) {
    val index = (avatarId - ProfileFaceIds.FIRST).coerceIn(0, ProfileFaces.lastIndex)
    val face = ProfileFaces[index]
    val parts = remember(index) {
        face.parts.map { part ->
            DrawnPart(
                path = PathParser().parsePathString(part.path).toPath(),
                colour = part.colour,
                alpha = part.alpha,
                style = if (part.line > 0f) {
                    Stroke(width = part.line, cap = StrokeCap.Round, join = StrokeJoin.Round)
                } else {
                    Fill
                },
            )
        }
    }
    val palette = remember(face.shade, accent) { facePalette(face.shade, accent) }
    val headphones = index == HEADPHONES_INDEX
    val dx = if (headphones) 0f else -14f
    val dy = if (headphones) 4f else -10f
    val faceScale = if (headphones) 1f else 1.14f

    Canvas(modifier = modifier) {
        drawRect(brush = Brush.verticalGradient(listOf(palette.top, palette.bottom)))
        val fieldScale = size.minDimension / FIELD
        withTransform({
            translate(
                left = (size.width - FIELD * fieldScale) / 2f,
                top = (size.height - FIELD * fieldScale) / 2f,
            )
            scale(scaleX = fieldScale, scaleY = fieldScale, pivot = Offset.Zero)
            // Keep SVG's translate -> scale -> rotate order: a point is rotated first, then scaled, then translated.
            translate(left = dx, top = dy)
            scale(scaleX = faceScale, scaleY = faceScale, pivot = Offset.Zero)
            rotate(degrees = face.tilt, pivot = Offset(FIELD / 2f, FIELD / 2f))
        }) {
            for (part in parts) {
                drawPath(
                    path = part.path,
                    color = palette.colour(part.colour),
                    alpha = part.alpha,
                    style = part.style,
                )
            }
        }
    }
}

private const val FIELD = 200f
private const val HEADPHONES_INDEX = 19

private class DrawnPart(
    val path: Path,
    val colour: FaceColour,
    val alpha: Float,
    val style: DrawStyle,
)

/** The one-colour tones of a drawn avatar: its disc from [top] to [bottom], and the [ink] on it. */
class FacePalette internal constructor(
    val top: Color,
    val bottom: Color,
    val ground: Color,
    val ink: Color,
    internal val tongue: Color,
) {
    internal fun colour(role: FaceColour): Color = when (role) {
        FaceColour.INK -> ink
        FaceColour.GROUND -> ground
        FaceColour.TONGUE -> tongue
    }
}

/** The tones of [shade] (0..4, light to dark and back) in [accent]'s hue. */
fun facePalette(shade: Int, accent: Color): FacePalette {
    val (h, k) = faceTint(accent)
    val groundSat: Float
    val groundLight: Float
    val inkSat: Float
    val inkLight: Float
    when (shade) {
        0 -> { groundSat = 0.92f * k; groundLight = 0.77f; inkSat = 0.45f * k; inkLight = 0.12f }
        1 -> { groundSat = 0.95f * k; groundLight = 0.88f; inkSat = 0.48f * k; inkLight = 0.20f }
        2 -> { groundSat = 0.62f * k; groundLight = 0.56f; inkSat = k; inkLight = 0.96f }
        3 -> { groundSat = 0.40f * k; groundLight = 0.25f; inkSat = k; inkLight = 0.82f }
        else -> { groundSat = 0.58f * k; groundLight = 0.41f; inkSat = k; inkLight = 0.90f }
    }
    val tongueLight = groundLight + if (shade < 2) -0.14f else 0.08f
    return FacePalette(
        top = hsl(h, groundSat, groundLight + 0.03f),
        bottom = hsl(h, groundSat, groundLight - 0.04f),
        ground = hsl(h, groundSat, groundLight),
        ink = hsl(h, inkSat, inkLight),
        tongue = hsl(h, 0.70f * k, tongueLight),
    )
}

private fun hsl(hue: Float, saturation: Float, lightness: Float): Color = Color.hsl(
    hue = ((hue % 360f) + 360f) % 360f,
    saturation = saturation.coerceIn(0f, 1f),
    lightness = lightness.coerceIn(0f, 1f),
)
