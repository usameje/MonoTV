package tv.own.owntv.features.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset

/**
 * The marks of the keyboard's action keys, which stand without a word. Language, Delete and Clear are solid with
 * their lines cut out, as on a phone's keyboard; Space is the open bracket, as wide as its key asks for.
 */
internal enum class KeyboardKeyIcon(
    val width: Float,
    val height: Float,
    solid: String?,
    lines: String,
    val stroke: Float = 2f,
    /** The drawing's units in dp. */
    val unit: Float = 1f,
) {
    LANGUAGE(
        24f, 24f, "M2 12a10 10 0 1 0 20 0a10 10 0 1 0-20 0z",
        "M2 12h20M12 2c-5.5 5-5.5 15 0 20c5.5-5 5.5-15 0-20", stroke = 1.5f, unit = 0.75f,
    ),
    SPACE(72f, 14f, null, "M2 3v6a2 2 0 0 0 2 2h64a2 2 0 0 0 2-2V3"),
    BACKSPACE(
        28f, 18f,
        "M9 1H24.5a2.5 2.5 0 0 1 2.5 2.5v11a2.5 2.5 0 0 1-2.5 2.5H9a2 2 0 0 1-1.5-.7L1.6 10.2a1.8 1.8 0 0 1 0-2.4L7.5 1.7A2 2 0 0 1 9 1z",
        "M13.7 6l6 6M19.7 6l-6 6",
    ),
    CLEAR(28f, 18f, "M9 1H19a8 8 0 0 1 0 16H9A8 8 0 0 1 9 1z", "M11 6l6 6M17 6l-6 6"),
    ;

    val solidPath: Path? by lazy { solid?.let { PathParser().parsePathString(it).toPath() } }
    val linePath: Path by lazy { PathParser().parsePathString(lines).toPath() }
}

@Composable
internal fun KeyboardKeyGlyph(icon: KeyboardKeyIcon, tint: Color, modifier: Modifier = Modifier) {
    Canvas(
        modifier
            .size((icon.width * icon.unit).dp, (icon.height * icon.unit).dp)
            // The lines are cut out of the solid shape alone, not out of the key behind it.
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen },
    ) {
        val s = size.width / icon.width
        val line = Stroke(icon.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(s, s, pivot = Offset.Zero) {
            val solid = icon.solidPath
            if (solid != null) drawPath(solid, tint)
            drawPath(icon.linePath, tint, style = line, blendMode = if (solid != null) BlendMode.Clear else BlendMode.SrcOver)
        }
    }
}
