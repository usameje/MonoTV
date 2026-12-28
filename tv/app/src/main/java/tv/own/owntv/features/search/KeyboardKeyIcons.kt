package tv.own.owntv.features.search

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp
import androidx.compose.ui.geometry.Offset

/** The marks of the keyboard's action keys, which stand without a word: thin lines in the key's text colour. */
internal enum class KeyboardKeyIcon(
    val width: Float,
    val height: Float,
    lines: String,
    val stroke: Float,
    /** The drawing's units in dp. */
    val unit: Float = 1f,
) {
    LANGUAGE(
        24f, 24f,
        "M3 12a9 9 0 1 0 18 0a9 9 0 1 0-18 0zM3 12h18M12 3c-4.6 5-4.6 13 0 18c4.6-5 4.6-13 0-18",
        stroke = 1.7f, unit = 20f / 24f,
    ),
    SPACE(72f, 14f, "M2 3v6a2 2 0 0 0 2 2h64a2 2 0 0 0 2-2V3", stroke = 2f),
    BACKSPACE(
        30f, 18f,
        "M10 2H25a3 3 0 0 1 3 3v8a3 3 0 0 1-3 3H10a3 3 0 0 1-2.2-1L2.6 10.2a1.8 1.8 0 0 1 0-2.4L7.8 3A3 3 0 0 1 10 2z" +
            "M14.5 6.2l5.6 5.6M20.1 6.2l-5.6 5.6",
        stroke = 1.7f,
    ),
    CLEAR(24f, 24f, "M5 5l14 14M19 5L5 19", stroke = 2f, unit = 16f / 24f),
    ;

    val path: Path by lazy { PathParser().parsePathString(lines).toPath() }
}

@Composable
internal fun KeyboardKeyGlyph(icon: KeyboardKeyIcon, tint: Color, modifier: Modifier = Modifier) {
    Canvas(modifier.size((icon.width * icon.unit).dp, (icon.height * icon.unit).dp)) {
        val s = size.width / icon.width
        scale(s, s, pivot = Offset.Zero) {
            drawPath(icon.path, tint, style = Stroke(icon.stroke, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
