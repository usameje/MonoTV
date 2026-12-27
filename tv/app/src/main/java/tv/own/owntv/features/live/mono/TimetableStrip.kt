package tv.own.owntv.features.live.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoRadii
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What all strips are drawn with. The fills are solid, so the line of now behind the rows never shows through one. */
@Immutable
internal data class StripStyle(
    val rtl: Boolean,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val record: Color,
    val later: Color,
    val onAir: Color,
    val past: Color,
    val gap: Color,
    val passed: Color,
    val title: TextStyle,
    val time: TextStyle,
    val corner: Float,
    val side: Float,
    val between: Float,
    val glyph: Float,
    val outline: Float,
)

@Composable
internal fun rememberStripStyle(): StripStyle {
    val density = LocalDensity.current
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return remember(density, colors, typography, rtl) {
        fun over(color: Color, alpha: Float) = color.copy(alpha = alpha).compositeOver(colors.background)
        with(density) {
            StripStyle(
                rtl = rtl, text = colors.onBackground, muted = colors.onSurfaceMuted, accent = colors.accent, record = colors.error,
                later = over(colors.surface, 1f), onAir = over(colors.surfaceVariant, 0.88f), past = over(colors.surface, 0.58f), gap = over(colors.surface, 0.36f),
                passed = colors.accent.copy(alpha = 0.12f),
                title = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = STRIP_LINE, fontWeight = FontWeight.Medium, textDirection = TextDirection.Content),
                time = typography.meta.copy(
                    fontSize = 13.sp, lineHeight = STRIP_LINE, fontFeatureSettings = "tnum",
                    textDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr,
                ),
                corner = MonoRadii.small.toPx(), side = 10.dp.toPx(), between = 4.dp.toPx(), glyph = 12.dp.toPx(), outline = CardSizes.focusBorder.toPx(),
            )
        }
    }
}

/** The height of each of a cell's two lines. */
internal val STRIP_LINE = 17.sp

/** What a cell says besides its programme. */
@Immutable
internal data class CellMarks(val records: Set<Long> = emptySet(), val reminders: Set<Long> = emptySet(), val archived: (TimetableCell) -> Boolean = { false })

/**
 * One channel's time. All that changes while the user walks through time is read while drawing, so a step draws
 * and composes nothing else. A row whose guide is not read yet is one quiet cell, and one without any guide says so.
 */
@Composable
internal fun TimetableStrip(row: TimetableRow, time: TimetableTime, now: () -> Long, marks: CellMarks, style: StripStyle) {
    val measurer = rememberTextMeasurer(cacheSize = 24)
    val formatTime = rememberSystemTimeFormatter()
    val noGuide = stringResource(R.string.live_no_guide).takeIf { row.noGuide }
    val cells = row.cells
    val times = remember(cells, formatTime) { HashMap<Long, String>() }
    Canvas(Modifier.fillMaxSize().graphicsLayer { clip = true }) {
        val shown = cells ?: listOf(TimetableCell(time.window.from, time.window.to, null))
        val start = time.startMs
        val nowMs = now()
        for (at in shown.indexAt(start)..shown.lastIndex) {
            if (at < 0) break
            val cell = shown[at]
            if (cell.from >= start + TimetableTime.SPAN_MS) break
            val place = placeCell(cell.from, cell.to, start, TimetableTime.SPAN_MS, size.width, style.rtl) ?: continue
            drawCell(cell, place.inset(style), start, nowMs, style)
            if (noGuide != null) drawNoGuide(noGuide, place.inset(style), measurer, style)
            val programme = cell.programme ?: continue
            val label = times.getOrPut(cell.from) { formatTimeRange(formatTime(programme.startMs), formatTime(programme.stopMs)) }
            drawCellText(cell, label, place.inset(style), nowMs, marks, measurer, style)
        }
    }
}

/** The one accent outline of the focused cell, in a layer of its own: a step draws it again and no text. */
@Composable
internal fun TimetableOutline(row: TimetableRow, time: TimetableTime, style: StripStyle) {
    Canvas(Modifier.fillMaxSize().graphicsLayer { }) {
        val cell = row.cells?.at(time.cursorMs) ?: TimetableCell(time.window.from, time.window.to, null)
        val place = placeCell(cell.from, cell.to, time.startMs, TimetableTime.SPAN_MS, size.width, style.rtl)?.inset(style) ?: return@Canvas
        val half = style.outline / 2
        drawRoundRect(
            style.accent, Offset(place.left + half, half), Size((place.right - place.left - style.outline).coerceAtLeast(0f), size.height - style.outline),
            CornerRadius(style.corner - half), style = Stroke(style.outline),
        )
    }
}

/** Free room between two cells, none where the strip cuts one. */
private fun CellPlace.inset(style: StripStyle): CellPlace {
    val near = if (fromCut) 0f else style.between / 2
    val far = if (toCut) 0f else style.between / 2
    return copy(left = left + if (style.rtl) far else near, right = (right - if (style.rtl) near else far).coerceAtLeast(left))
}

private fun DrawScope.drawCell(cell: TimetableCell, place: CellPlace, start: Long, nowMs: Long, style: StripStyle) {
    val onAir = nowMs in cell.from until cell.to
    val fill = when {
        cell.programme == null -> style.gap
        onAir -> style.onAir
        cell.to <= nowMs -> style.past
        else -> style.later
    }
    val left = Offset(place.left, 0f)
    val size = Size(place.right - place.left, size.height)
    val corner = CornerRadius(style.corner)
    drawRoundRect(fill, left, size, corner)
    if (!onAir || cell.programme == null) return
    val passed = placeCell(cell.from, nowMs, start, TimetableTime.SPAN_MS, this.size.width, style.rtl) ?: return
    clipRect(passed.left, 0f, passed.right, this.size.height) { drawRoundRect(style.passed, left, size, corner) }
}

/** The title over the time, both at the cell's start; the time only when all of it fits. */
private fun DrawScope.drawCellText(cell: TimetableCell, times: String, place: CellPlace, nowMs: Long, marks: CellMarks, measurer: TextMeasurer, style: StripStyle) {
    val programme = cell.programme ?: return
    val room = place.right - place.left - style.side * 2
    if (room < style.side) return
    val fade = if (cell.to <= nowMs) PAST_TEXT else 1f
    fun x(at: Float, width: Float) = if (style.rtl) place.right - style.side - at - width else place.left + style.side + at
    val title = measurer.measure(
        programme.title.westernDigits(), style.title, TextOverflow.Ellipsis, softWrap = false, maxLines = 1,
        constraints = Constraints(maxWidth = room.toInt()),
    )
    val top = ((size.height - title.size.height * 2) / 2).coerceAtLeast(0f)
    drawText(title, style.text, Offset(x(0f, title.size.width.toFloat()), top), alpha = fade)
    val second = top + title.size.height
    var used = 0f
    for ((icon, color) in marks.of(cell, style)) {
        if (used + style.glyph > room) return
        drawStageGlyph(icon, color.copy(alpha = fade), Offset(x(used, style.glyph), second + (title.size.height - style.glyph) / 2), style.glyph)
        used += style.glyph + style.between
    }
    val time = measurer.measure(times, style.time, softWrap = false, maxLines = 1)
    if (used + time.size.width <= room) drawText(time, style.muted, Offset(x(used, time.size.width.toFloat()), second), alpha = fade)
}

/** What stands in the row of a channel nobody has a guide for, at the start of what shows of it. */
private fun DrawScope.drawNoGuide(text: String, place: CellPlace, measurer: TextMeasurer, style: StripStyle) {
    val room = (place.right - place.left - style.side * 2).toInt()
    if (room <= 0) return
    val line = measurer.measure(text, style.title, TextOverflow.Ellipsis, softWrap = false, maxLines = 1, constraints = Constraints(maxWidth = room))
    val left = if (style.rtl) place.right - style.side - line.size.width else place.left + style.side
    drawText(line, style.muted, Offset(left, (size.height - line.size.height) / 2))
}

private const val PAST_TEXT = 0.6f

private fun CellMarks.of(cell: TimetableCell, style: StripStyle): List<Pair<OwnTVIcon, Color>> {
    val start = cell.programme?.startMs ?: return emptyList()
    return buildList {
        if (start in records) add(OwnTVIcon.REC to style.record)
        if (start in reminders) add(OwnTVIcon.BELL to style.accent)
        if (archived(cell)) add(OwnTVIcon.REWIND to style.accent)
    }
}
