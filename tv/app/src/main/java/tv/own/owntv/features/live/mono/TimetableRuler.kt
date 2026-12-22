package tv.own.owntv.features.live.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The half hours over the strips, and the time now in a small pill that none of them touches. */
@Composable
internal fun TimetableRuler(time: TimetableTime, now: () -> Long, style: StripStyle, modifier: Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 16)
    val formatTime = rememberSystemTimeFormatter()
    val onAccent = MonoThemeTokens.colors.background
    val label = remember(style) { style.time.copy(textDirection = TextDirection.Ltr) }
    val pill = remember(label) { label.copy(fontWeight = FontWeight.SemiBold) }
    Canvas(modifier) {
        val nowMs = now()
        val start = time.startMs
        fun text(at: Long, bold: Boolean) = measurer.measure(formatTime(at).westernDigits(), if (bold) pill else label, softWrap = false, maxLines = 1)
        val nowText = text(nowMs, bold = true)
        // The widest of the times in view, so that whatever stands there keeps clear of the pill.
        val widest = (0..3).maxOf { text(start + it * HALF_HOUR_MS, bold = false).size.width }.toFloat()
        val side = PILL_SIDE.toPx()
        val marks = rulerMarks(nowMs, start, TimetableTime.SPAN_MS, size.width, widest, nowText.size.width + side * 2, side, style.rtl)
        for (mark in marks.times) {
            val shown = text(mark.time, bold = false)
            val x = if (style.rtl) mark.x + widest - shown.size.width else mark.x
            drawText(shown, style.muted, Offset(x, (size.height - shown.size.height) / 2))
        }
        val at = marks.now ?: return@Canvas
        drawRoundRect(style.accent, Offset(at.x, 0f), Size(nowText.size.width + side * 2, size.height), CornerRadius(size.height / 2))
        drawText(nowText, onAccent, Offset(at.x + side, (size.height - nowText.size.height) / 2))
    }
}

private const val HALF_HOUR_MS = 30 * 60_000L
private val PILL_SIDE = 7.dp

/**
 * The line of now, behind the rows of [list]: their cells are solid, so it shows between them and never over a
 * text. It ends with the last of the [rows] channels.
 */
internal fun Modifier.nowLine(time: TimetableTime, now: () -> Long, list: LazyListState, rows: Int, stripFrom: Dp, color: Color, rtl: Boolean): Modifier = drawBehind {
    val from = stripFrom.toPx()
    val along = (now() - time.startMs).toFloat() / TimetableTime.SPAN_MS
    if (along !in 0f..1f) return@drawBehind
    val info = list.layoutInfo
    val last = info.visibleItemsInfo.lastOrNull { it.index < rows } ?: return@drawBehind
    val bottom = (last.offset - info.viewportStartOffset + last.size).toFloat().coerceAtMost(size.height)
    val at = from + along * (size.width - from)
    val width = LINE.toPx()
    drawRect(color, Offset((if (rtl) size.width - at else at) - width / 2, 0f), Size(width, bottom))
}

private val LINE = 2.dp
