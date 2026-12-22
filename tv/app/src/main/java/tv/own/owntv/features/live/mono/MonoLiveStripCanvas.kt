package tv.own.owntv.features.live.mono

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoRadii
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.epg.isolated

internal data class MonoFocusedDetail(
    val channelName: String,
    val liveBadge: String,
    val minutesLeft: String?,
    val synopsis: String?,
)

private data class MonoStripConfig(
    val measurer: TextMeasurer,
    val colors: MonoColors,
    val rtl: Boolean,
    val pxPerMin: Float,
    val cellGapPx: Float,
    val padHPx: Float,
    val padTopPx: Float,
    val lineGapPx: Float,
    val iconPx: Float,
    val iconGapPx: Float,
    val borderPx: Float,
    val cornerRadius: CornerRadius,
    val channelStyle: TextStyle,
    val titleStyle: TextStyle,
    val bodyStyle: TextStyle,
    val timeStyle: TextStyle,
    val emptyText: String,
)

/**
 * 60fps Canvas strip drawing rounded programme cells for one channel row. Uses dynamic 90-min
 * [ppm] scaling, RTL-start-aligned text next to the channel column, discrete 104dp focused details,
 * and immediate empty-EPG fallback with zero layout animation or blur.
 */
@Composable
internal fun MonoProgrammeStripCanvas(
    programmes: List<EpgProgrammeEntity>,
    channelName: String,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    ppm: Float,
    focusTime: Long?,
    focusedDetail: MonoFocusedDetail?,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    scrollPx: () -> Int,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val measurer = rememberTextMeasurer(cacheSize = 96)
    val formatTime = rememberSystemTimeFormatter()
    val emptyText = stringResource(R.string.content_epg_no_programme)
    val timeLabels = remember(programmes, formatTime) {
        programmes.map { formatTimeRange(formatTime(it.startMs), formatTime(it.stopMs)) }
    }
    val cfg = remember(density, colors, typography, rtl, ppm, emptyText) {
        with(density) {
            MonoStripConfig(
                measurer = measurer,
                colors = colors,
                rtl = rtl,
                pxPerMin = ppm,
                cellGapPx = 2.dp.toPx(),
                padHPx = 10.dp.toPx(),
                padTopPx = 6.dp.toPx(),
                lineGapPx = 2.dp.toPx(),
                iconPx = 11.dp.toPx(),
                iconGapPx = 4.dp.toPx(),
                borderPx = 2.dp.toPx(),
                cornerRadius = CornerRadius(MonoRadii.small.toPx()),
                channelStyle = typography.meta.copy(fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Bold, textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                titleStyle = typography.cardTitle.copy(fontSize = 13.sp, lineHeight = 17.sp, fontWeight = FontWeight.Medium, textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                bodyStyle = typography.meta.copy(fontSize = 11.5.sp, lineHeight = 15.sp, textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                timeStyle = typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum", textDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr),
                emptyText = emptyText,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val scroll = scrollPx().toFloat()
        clipRect(0f, 0f, size.width, size.height) {
            var drawn = drawMonoFocusedGap(programmes, channelName, windowStart, windowEnd, focusTime, focusedDetail, scroll, cfg)
            var shownUntil = windowStart
            for (i in programmes.indices) {
                val p = programmes[i]
                val s0 = p.startMs.coerceIn(windowStart, windowEnd).coerceAtLeast(shownUntil)
                val e0 = p.stopMs.coerceIn(windowStart, windowEnd)
                if (e0 <= s0) continue
                shownUntil = e0
                if (drawMonoCell(p, timeLabels[i], s0, e0, windowStart, nowMs, focusTime, focusedDetail, catchupIds, recordingStarts, reminderStarts, scroll, cfg)) {
                    drawn = true
                }
            }
            if (!drawn) drawMonoEmptyRow(channelName, focusTime != null, focusedDetail, cfg)
        }
    }
}

private fun DrawScope.cellBounds(
    s0: Long,
    e0: Long,
    windowStart: Long,
    scroll: Float,
    cfg: MonoStripConfig,
): Pair<Float, Float> {
    val startOffset = ((s0 - windowStart) / 60_000f) * cfg.pxPerMin - scroll
    val width = ((e0 - s0) / 60_000f) * cfg.pxPerMin - cfg.cellGapPx * 2
    val left = if (cfg.rtl) size.width - startOffset - width - cfg.cellGapPx else startOffset + cfg.cellGapPx
    return left to width
}

/** Anchors text at the layout Start edge inside `[cellLeft, cellRight]` (right in RTL, left in LTR). */
private fun startAlignedX(cellLeft: Float, cellRight: Float, textWidth: Int, cfg: MonoStripConfig): Float =
    if (cfg.rtl) (cellRight - cfg.padHPx - textWidth).coerceAtLeast(cellLeft + cfg.padHPx)
    else cellLeft + cfg.padHPx

private fun DrawScope.drawMonoFocusedGap(
    programmes: List<EpgProgrammeEntity>,
    channelName: String,
    windowStart: Long,
    windowEnd: Long,
    focusTime: Long?,
    detail: MonoFocusedDetail?,
    scroll: Float,
    cfg: MonoStripConfig,
): Boolean {
    if (focusTime == null || programmes.any { focusTime in it.startMs until it.stopMs }) return false
    val gapStart = (programmes.lastOrNull { it.stopMs <= focusTime }?.stopMs ?: windowStart).coerceAtLeast(windowStart)
    val gapEnd = (programmes.firstOrNull { it.startMs > focusTime }?.startMs ?: windowEnd).coerceAtMost(windowEnd)
    val (rawX, rawW) = cellBounds(gapStart, gapEnd, windowStart, scroll, cfg)
    val x0 = rawX.coerceAtLeast(0f)
    val x1 = (rawX + rawW).coerceAtMost(size.width)
    if (x1 <= x0 + 4f) return false
    val rectW = x1 - x0
    drawRoundRect(cfg.colors.surfaceVariant, Offset(x0, 0f), Size(rectW, size.height), cfg.cornerRadius)
    drawRoundRect(
        cfg.colors.onBackground,
        Offset(x0 + cfg.borderPx / 2f, cfg.borderPx / 2f),
        Size(rectW - cfg.borderPx, size.height - cfg.borderPx),
        cfg.cornerRadius,
        style = Stroke(cfg.borderPx),
    )
    val maxW = (rectW - cfg.padHPx * 2).toInt()
    if (maxW > 8) {
        val header = cfg.measurer.measure(
            detail?.channelName ?: channelName,
            cfg.channelStyle.copy(color = cfg.colors.onBackground),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = maxW),
        )
        drawText(header, topLeft = Offset(startAlignedX(x0, x1, header.size.width, cfg), cfg.padTopPx + 2f))
        val sub = cfg.measurer.measure(
            cfg.emptyText,
            cfg.bodyStyle.copy(color = cfg.colors.onSurfaceMuted),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            constraints = Constraints(maxWidth = maxW),
        )
        drawText(sub, topLeft = Offset(startAlignedX(x0, x1, sub.size.width, cfg), cfg.padTopPx + 4f + header.size.height))
    }
    return true
}

private fun DrawScope.drawMonoCell(
    p: EpgProgrammeEntity,
    timeLabel: String,
    s0: Long,
    e0: Long,
    windowStart: Long,
    nowMs: Long,
    focusTime: Long?,
    detail: MonoFocusedDetail?,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    scroll: Float,
    cfg: MonoStripConfig,
): Boolean {
    val (x, w) = cellBounds(s0, e0, windowStart, scroll, cfg)
    if (w <= 0f || x + w <= 0f || x >= size.width) return false
    val focused = focusTime != null && focusTime in p.startMs until p.stopMs
    val isNow = nowMs in p.startMs until p.stopMs
    val isPast = p.stopMs <= nowMs
    val fade = if (!focused && isPast) 0.52f else 1f
    val fill = when {
        focused -> cfg.colors.surfaceVariant
        isNow -> cfg.colors.surfaceVariant.copy(alpha = 0.88f)
        isPast -> cfg.colors.surface.copy(alpha = 0.58f)
        else -> cfg.colors.surface
    }
    drawRoundRect(fill, Offset(x, 0f), Size(w, size.height), cfg.cornerRadius)
    if (focused) {
        val inset = cfg.borderPx / 2f
        val bx = maxOf(x, 0f) + inset
        val br = minOf(x + w, size.width) - inset
        if (br > bx) {
            drawRoundRect(cfg.colors.onBackground, Offset(bx, inset), Size(br - bx, size.height - cfg.borderPx), cfg.cornerRadius, style = Stroke(cfg.borderPx))
        }
    }
    val tx = maxOf(x, 0f)
    val visibleRight = minOf(x + w, size.width)
    val textW = (visibleRight - tx - cfg.padHPx * 2).toInt()
    if (textW <= 6) return true
    if (focused && detail != null) {
        drawFocusedCellContent(p, timeLabel, detail, isNow, tx, visibleRight, textW, catchupIds, recordingStarts, reminderStarts, cfg)
    } else {
        drawCompactCellContent(p, timeLabel, tx, visibleRight, textW, fade, catchupIds, recordingStarts, reminderStarts, cfg)
    }
    return true
}

private fun DrawScope.drawCompactCellContent(
    p: EpgProgrammeEntity,
    timeLabel: String,
    tx: Float,
    visibleRight: Float,
    textW: Int,
    fade: Float,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    cfg: MonoStripConfig,
) {
    val title = cfg.measurer.measure(
        p.title,
        cfg.titleStyle.copy(color = cfg.colors.onBackground.copy(alpha = fade)),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = textW),
    )
    val top = cfg.padTopPx + 1f
    drawText(title, topLeft = Offset(startAlignedX(tx, visibleRight, title.size.width, cfg), top))
    drawMetaGlyphsAndTime(p, timeLabel, tx, visibleRight, top + title.size.height + cfg.lineGapPx, fade, catchupIds, recordingStarts, reminderStarts, cfg)
}

private fun DrawScope.drawFocusedCellContent(
    p: EpgProgrammeEntity,
    timeLabel: String,
    detail: MonoFocusedDetail,
    isNow: Boolean,
    tx: Float,
    visibleRight: Float,
    textW: Int,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    cfg: MonoStripConfig,
) {
    var y = cfg.padTopPx + 2f
    val metaBits = buildList {
        if (isNow) add(detail.liveBadge)
        detail.minutesLeft?.let { add(isolated(it)) } ?: add(timeLabel)
    }.joinToString(" · ")
    val topLayout = cfg.measurer.measure(
        "${isolated(detail.channelName)} · $metaBits",
        cfg.channelStyle.copy(color = cfg.colors.accent),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = textW),
    )
    drawText(topLayout, topLeft = Offset(startAlignedX(tx, visibleRight, topLayout.size.width, cfg), y))
    y += topLayout.size.height + cfg.lineGapPx

    val titleLayout = cfg.measurer.measure(
        p.title,
        cfg.titleStyle.copy(fontWeight = FontWeight.SemiBold, color = cfg.colors.onBackground),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = textW),
    )
    drawText(titleLayout, topLeft = Offset(startAlignedX(tx, visibleRight, titleLayout.size.width, cfg), y))
    y += titleLayout.size.height + cfg.lineGapPx

    val desc = detail.synopsis?.takeIf { it.isNotBlank() }
    if (desc != null && y + 14f < size.height) {
        val descLayout = cfg.measurer.measure(
            desc,
            cfg.bodyStyle.copy(color = cfg.colors.onSurfaceMuted),
            overflow = TextOverflow.Ellipsis,
            maxLines = 2,
            constraints = Constraints(minWidth = textW, maxWidth = textW, maxHeight = (size.height - y - 4f).toInt().coerceAtLeast(1)),
        )
        drawText(descLayout, topLeft = Offset(tx + cfg.padHPx, y))
    } else if (y + 14f < size.height) {
        drawMetaGlyphsAndTime(p, timeLabel, tx, visibleRight, y, 1f, catchupIds, recordingStarts, reminderStarts, cfg)
    }
}

private fun DrawScope.drawMetaGlyphsAndTime(
    p: EpgProgrammeEntity,
    timeLabel: String,
    tx: Float,
    rightEdge: Float,
    lineTop: Float,
    fade: Float,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    cfg: MonoStripConfig,
) {
    val icons = buildList {
        if (p.startMs in recordingStarts) add(Triple(OwnTVIcon.REC, cfg.colors.error.copy(alpha = fade), true))
        if (p.startMs in reminderStarts) add(Triple(OwnTVIcon.BELL, cfg.colors.accent.copy(alpha = fade), false))
        if (p.id in catchupIds) add(Triple(OwnTVIcon.REWIND, cfg.colors.accent.copy(alpha = fade), false))
    }
    if (cfg.rtl) {
        var rx = rightEdge - cfg.padHPx
        val minLeft = tx + cfg.padHPx
        icons.forEach { (icon, color, filled) ->
            if (rx - cfg.iconPx < minLeft) return@forEach
            drawStageGlyph(icon, color, Offset(rx - cfg.iconPx, lineTop + 2f), cfg.iconPx, filled)
            rx -= cfg.iconPx + cfg.iconGapPx
        }
        val timeW = (rx - minLeft).toInt()
        if (timeW > 6) {
            val time = cfg.measurer.measure(
                timeLabel,
                cfg.timeStyle.copy(color = cfg.colors.onSurfaceMuted.copy(alpha = fade)),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                softWrap = false,
                constraints = Constraints(maxWidth = timeW),
            )
            drawText(time, topLeft = Offset((rx - time.size.width).coerceAtLeast(minLeft), lineTop))
        }
    } else {
        var cx = tx + cfg.padHPx
        val maxRight = rightEdge - cfg.padHPx
        icons.forEach { (icon, color, filled) ->
            if (cx + cfg.iconPx > maxRight) return@forEach
            drawStageGlyph(icon, color, Offset(cx, lineTop + 2f), cfg.iconPx, filled)
            cx += cfg.iconPx + cfg.iconGapPx
        }
        val timeW = (maxRight - cx).toInt()
        if (timeW > 6) {
            val time = cfg.measurer.measure(
                timeLabel,
                cfg.timeStyle.copy(color = cfg.colors.onSurfaceMuted.copy(alpha = fade)),
                overflow = TextOverflow.Ellipsis,
                maxLines = 1,
                softWrap = false,
                constraints = Constraints(maxWidth = timeW),
            )
            drawText(time, topLeft = Offset(cx, lineTop))
        }
    }
}

private fun DrawScope.drawMonoEmptyRow(
    channelName: String,
    focused: Boolean,
    detail: MonoFocusedDetail?,
    cfg: MonoStripConfig,
) {
    val fill = if (focused) cfg.colors.surfaceVariant else cfg.colors.surface.copy(alpha = 0.65f)
    val left = cfg.cellGapPx
    val w = (size.width - cfg.cellGapPx * 2).coerceAtLeast(0f)
    val right = left + w
    drawRoundRect(fill, Offset(left, 0f), Size(w, size.height), cfg.cornerRadius)
    if (focused) {
        val inset = cfg.borderPx / 2f
        drawRoundRect(cfg.colors.onBackground, Offset(left + inset, inset), Size((w - cfg.borderPx).coerceAtLeast(0f), size.height - cfg.borderPx), cfg.cornerRadius, style = Stroke(cfg.borderPx))
    }
    val maxW = (w - cfg.padHPx * 2).toInt()
    if (maxW <= 8) return
    val heading = if (focused && detail != null) "${isolated(detail.channelName)} · ${detail.liveBadge}" else channelName
    val title = cfg.measurer.measure(
        heading,
        (if (focused) cfg.channelStyle else cfg.titleStyle).copy(color = if (focused) cfg.colors.onBackground else cfg.colors.onBackground.copy(alpha = 0.86f)),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = maxW),
    )
    drawText(title, topLeft = Offset(startAlignedX(left, right, title.size.width, cfg), cfg.padTopPx + 2f))
    val empty = cfg.measurer.measure(
        cfg.emptyText,
        cfg.timeStyle.copy(color = cfg.colors.onSurfaceMuted),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = maxW),
    )
    drawText(empty, topLeft = Offset(startAlignedX(left, right, empty.size.width, cfg), cfg.padTopPx + 5f + title.size.height))
}
