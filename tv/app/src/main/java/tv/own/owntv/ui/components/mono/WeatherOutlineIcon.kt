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

/** The stroke of the bar's search and profile icons: 2 units of a 24dp icon. It stays 2dp at any size. */
private val LINE = 2.dp

private const val CLOUD = "M7 19h10a4 4 0 0 0 .5-8a6 6 0 0 0-11.6 1.2A3.5 3.5 0 0 0 7 19z"

/** A cloud moved up, with room for what falls from it. */
private const val HIGH_CLOUD = "M7 14.5h10a3.8 3.8 0 0 0 .5-7.5a5.8 5.8 0 0 0-11.3 1.1A3.3 3.3 0 0 0 7 14.5z"

/** A smaller cloud, low and to the left, with room for the sun or the moon behind it. */
private const val LOW_CLOUD = "M6 21h9a3.5 3.5 0 0 0 .4-7a5 5 0 0 0-9.6 1A3 3 0 0 0 6 21z"

/** Outline paths on a 24-unit grid, one for each of `WeatherInfo.symbolKey`'s names. */
private fun weatherPath(symbol: String): String = when (symbol) {
    "sunny" -> "M7.5 12a4.5 4.5 0 1 0 9 0a4.5 4.5 0 1 0-9 0zM12 2v1.5M12 20.5V22M4.9 4.9L6 6M18 18l1.1 1.1" +
        "M2 12h1.5M20.5 12H22M4.9 19.1L6 18M18 6l1.1-1.1"
    "clearNight" -> "M11 3.9A8.5 8.5 0 1 0 20.1 13A6.75 6.75 0 0 1 11 3.9z"
    "partlyDay" -> LOW_CLOUD + "M12.5 8.3a4 4 0 0 1 7.2 4.2M16 2v.5M22 8.5h-.5M20.7 3.8l-.4.4"
    "partlyNight" -> LOW_CLOUD + "M16 2.5a5 5 0 0 0 6 6.5a5 5 0 0 1-2.5 3"
    "fog" -> "M4 7h13M7 12h13M4 17h13"
    "drizzle" -> HIGH_CLOUD + "M8 19v.5M12 21.5v.5M16 19v.5"
    "rain" -> HIGH_CLOUD + "M8 18.5l-1 3.5M13 18.5l-1 3.5M18 18.5l-1 3.5"
    "snow" -> HIGH_CLOUD + "M7.5 19h.1M12 19h.1M16.5 19h.1M9.75 22h.1M14.25 22h.1"
    "thunder" -> HIGH_CLOUD + "M13 15.5l-3 3.5h4l-3 3.5"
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
