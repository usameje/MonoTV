package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

/** A little thinner than the bar's 2dp icons, which these small shapes would fill in. It stays at any size. */
private val LINE = 1.6.dp

/** A flat base, a small bump on the left and a large one. */
private const val CLOUD = "M7 18.5A4 4 0 1 1 8.14 10.66A6.5 6.5 0 1 1 14.5 18.5z"

/** The cloud moved up, with room for what falls from it. */
private const val HIGH_CLOUD = "M7 14.5A4 4 0 1 1 8.14 6.66A6.5 6.5 0 1 1 14.5 14.5z"

/** A smaller cloud, low and to the left, with room for the sun or the moon behind it. */
private const val LOW_CLOUD = "M6 21A3 3 0 1 1 6.59 15.06A5 5 0 1 1 11.5 21z"

/** Outline paths on a 24-unit grid, one for each of `WeatherInfo.symbolKey`'s names. */
private fun weatherPath(symbol: String): String = when (symbol) {
    "sunny" -> "M7.5 12a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0-9 0zM12 2v1.5M12 20.5V22M4.9 4.9L6 6M18 18l1.1 1.1" +
        "M2 12h1.5M20.5 12H22M4.9 19.1L6 18M18 6l1.1-1.1"
    "clearNight" -> "M11 3.9A8.5 8.5 0 1 0 20.1 13A6.75 6.75 0 0 1 11 3.9z"
    "partlyDay" -> LOW_CLOUD + "M12.8 8.6A4 4 0 1 1 19.6 12.4M16.5 1.5v1M22.5 8.5h-1M21 3.8l-.7.7"
    "partlyNight" -> LOW_CLOUD + "M16 2.2A5 5 0 1 0 22 9A4.2 4.2 0 0 1 16 2.2z"
    "fog" -> "M4 7h13M7 12h13M4 17h13"
    "drizzle" -> HIGH_CLOUD + "M8 18.5v.5M12 21v.5M16 18.5v.5"
    "rain" -> HIGH_CLOUD + "M8 18l-1.2 4M13 18l-1.2 4M18 18l-1.2 4"
    "snow" -> HIGH_CLOUD + "M8 18.5h.1M12 18.5h.1M16 18.5h.1M10 22h.1M14 22h.1"
    "thunder" -> HIGH_CLOUD + "M13 16.5l-3 3h4l-3 3"
    else -> CLOUD
}

/** The weather as an outline, for the top bar. [symbol] is `WeatherInfo.symbolKey()`. */
@Composable
fun WeatherOutlineIcon(symbol: String, color: Color, modifier: Modifier = Modifier) {
    val path = remember(symbol) { PathParser().parsePathString(weatherPath(symbol)).toPath() }
    Canvas(modifier) {
        val unit = size.minDimension / 24f
        scale(unit, unit, pivot = androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(path, color, style = Stroke(LINE.toPx() / unit, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}
