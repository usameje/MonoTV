package tv.own.owntv.features.epg

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.drawStageGlyph
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.MonoPopupOptionRow
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoRadii
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal object GuideGridDefaults {
    /** Default channel-column fraction of the screen width when guide widths are not customised. */
    const val ChannelColShare = 296f / 1920f

    /** Fixed deterministic row height (never animated on focus). */
    val RowHeight = 52.dp
    val RowGap = 5.dp

    /** 3.5 hours across the timeline (~4dp per minute). */
    val PxPerMin = 4.dp
    const val SlotMin = 30
}

private data class StripDrawConfig(
    val measurer: TextMeasurer,
    val colors: MonoColors,
    val pxPerMin: Float,
    val cellGapPx: Float,
    val padHPx: Float,
    val padTopPx: Float,
    val lineGapPx: Float,
    val iconPx: Float,
    val iconGapPx: Float,
    val cornerRadius: CornerRadius,
    val titleStyle: TextStyle,
    val timeStyle: TextStyle,
    val emptyText: String,
)

/**
 * Draws one channel's EPG programmes on a single [Canvas] with fixed cell geometry and zero layout
 * jank or blur. Focused cells switch strictly to `focusFill` / `onFocus` / `onFocusMuted` (>= 7:1).
 */
@Composable
internal fun ProgrammeStripCanvas(
    programmes: List<EpgProgrammeEntity>,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    focusTime: Long?,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    scrollPx: () -> Int,
) {
    val density = LocalDensity.current
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    val measurer = rememberTextMeasurer(cacheSize = 64)
    val formatTime = rememberSystemTimeFormatter()
    val emptyText = stringResource(R.string.content_epg_no_programme)
    val labels = remember(programmes, formatTime) {
        programmes.map { formatTimeRangeLtr(formatTime(it.startMs), formatTime(it.stopMs)) }
    }
    val config = remember(density, colors, typography, emptyText) {
        with(density) {
            StripDrawConfig(
                measurer = measurer,
                colors = colors,
                pxPerMin = GuideGridDefaults.PxPerMin.toPx(),
                cellGapPx = 2.dp.toPx(),
                padHPx = 10.dp.toPx(),
                padTopPx = 5.dp.toPx(),
                lineGapPx = 2.dp.toPx(),
                iconPx = 12.dp.toPx(),
                iconGapPx = 5.dp.toPx(),
                cornerRadius = CornerRadius(MonoRadii.small.toPx()),
                titleStyle = typography.cardTitle.copy(textDirection = TextDirection.Content, textAlign = TextAlign.Start),
                timeStyle = typography.meta.copy(fontFeatureSettings = "tnum", textDirection = TextDirection.Ltr),
                emptyText = emptyText,
            )
        }
    }
    Canvas(Modifier.fillMaxSize()) {
        val scroll = scrollPx().toFloat()
        clipRect(left = 0f, top = 0f, right = size.width, bottom = size.height) {
            var drawnAny = drawFocusedGapIfNeeded(
                programmes, windowStart, windowEnd, focusTime, scroll, config,
            )
            var shownUntil = windowStart
            for (i in programmes.indices) {
                val p = programmes[i]
                val s0 = p.startMs.coerceIn(windowStart, windowEnd).coerceAtLeast(shownUntil)
                val e0 = p.stopMs.coerceIn(windowStart, windowEnd)
                if (e0 <= s0) continue
                shownUntil = e0
                if (drawProgrammeCell(p, labels[i], s0, e0, windowStart, now, focusTime, catchupIds, recordingStarts, reminderStarts, scroll, config)) {
                    drawnAny = true
                }
            }
            if (!drawnAny) drawEmptyRowCell(config)
        }
    }
}

private fun DrawScope.drawFocusedGapIfNeeded(
    programmes: List<EpgProgrammeEntity>,
    windowStart: Long,
    windowEnd: Long,
    focusTime: Long?,
    scroll: Float,
    cfg: StripDrawConfig,
): Boolean {
    if (focusTime == null || programmes.any { focusTime in it.startMs until it.stopMs }) return false
    val gapStart = (programmes.lastOrNull { it.stopMs <= focusTime }?.stopMs ?: windowStart).coerceAtLeast(windowStart)
    val gapEnd = (programmes.firstOrNull { it.startMs > focusTime }?.startMs ?: windowEnd).coerceAtMost(windowEnd)
    val gx0 = (((gapStart - windowStart) / 60_000f) * cfg.pxPerMin - scroll + cfg.cellGapPx).coerceAtLeast(0f)
    val gx1 = (((gapEnd - windowStart) / 60_000f) * cfg.pxPerMin - scroll - cfg.cellGapPx).coerceAtMost(size.width)
    if (gx1 <= gx0) return false
    drawRoundRect(cfg.colors.focusFill, Offset(gx0, 0f), Size(gx1 - gx0, size.height), cfg.cornerRadius)
    val maxW = (gx1 - gx0 - cfg.padHPx * 2).toInt()
    if (maxW > 4) {
        val label = cfg.measurer.measure(
            cfg.emptyText,
            cfg.timeStyle.copy(color = cfg.colors.onFocusMuted),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(maxWidth = maxW),
        )
        drawText(label, topLeft = Offset(gx0 + cfg.padHPx, (size.height - label.size.height) / 2f))
    }
    return true
}

private fun DrawScope.drawProgrammeCell(
    p: EpgProgrammeEntity,
    timeLabel: String,
    s0: Long,
    e0: Long,
    windowStart: Long,
    now: Long,
    focusTime: Long?,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    scroll: Float,
    cfg: StripDrawConfig,
): Boolean {
    val x = ((s0 - windowStart) / 60_000f) * cfg.pxPerMin - scroll + cfg.cellGapPx
    val w = ((e0 - s0) / 60_000f) * cfg.pxPerMin - cfg.cellGapPx * 2
    if (w <= 0f || x + w <= 0f || x >= size.width) return false
    val focused = focusTime != null && focusTime in p.startMs until p.stopMs
    val isNow = now in p.startMs until p.stopMs
    val fade = if (!focused && p.stopMs <= now) 0.55f else 1f
    val fill = when {
        focused -> cfg.colors.focusFill
        isNow -> cfg.colors.surfaceVariant
        else -> cfg.colors.surface.copy(alpha = if (p.stopMs <= now) 0.65f else 1f)
    }
    drawRoundRect(fill, Offset(x, 0f), Size(w, size.height), cfg.cornerRadius)
    val tx = maxOf(x, 0f)
    val textW = (x + w - tx - cfg.padHPx * 2).toInt()
    if (textW <= 4) return true
    val titleColor = if (focused) cfg.colors.onFocus else cfg.colors.onBackground.copy(alpha = fade)
    val metaColor = if (focused) cfg.colors.onFocusMuted else cfg.colors.onSurfaceMuted.copy(alpha = fade)
    val iconColor = if (focused) cfg.colors.onFocus else cfg.colors.accent.copy(alpha = fade)
    val title = cfg.measurer.measure(
        p.title,
        cfg.titleStyle.copy(color = titleColor),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = textW),
    )
    drawText(title, topLeft = Offset(tx + cfg.padHPx, cfg.padTopPx))
    drawCellMetaRow(p, timeLabel, tx, x + w, cfg.padTopPx + title.size.height + cfg.lineGapPx, focused, fade, metaColor, iconColor, catchupIds, recordingStarts, reminderStarts, cfg)
    return true
}

private fun DrawScope.drawCellMetaRow(
    p: EpgProgrammeEntity,
    timeLabel: String,
    tx: Float,
    rightEdge: Float,
    lineTop: Float,
    focused: Boolean,
    fade: Float,
    metaColor: Color,
    iconColor: Color,
    catchupIds: Set<Long>,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    cfg: StripDrawConfig,
) {
    var cx = tx + cfg.padHPx
    val maxRight = rightEdge - cfg.padHPx
    fun glyph(g: OwnTVIcon, color: Color, filled: Boolean = false) {
        if (cx + cfg.iconPx > maxRight) return
        drawStageGlyph(g, color, Offset(cx, lineTop + 3f), cfg.iconPx, filled)
        cx += cfg.iconPx + cfg.iconGapPx
    }
    if (p.startMs in recordingStarts) glyph(OwnTVIcon.REC, if (focused) cfg.colors.onFocus else cfg.colors.error.copy(alpha = fade), filled = true)
    if (p.startMs in reminderStarts) glyph(OwnTVIcon.BELL, iconColor)
    if (p.id in catchupIds) glyph(OwnTVIcon.REWIND, iconColor)
    val timeW = (maxRight - cx).toInt()
    if (timeW > 4) {
        val time = cfg.measurer.measure(
            timeLabel,
            cfg.timeStyle.copy(color = metaColor),
            overflow = TextOverflow.Ellipsis,
            maxLines = 1,
            softWrap = false,
            constraints = Constraints(maxWidth = timeW),
        )
        drawText(time, topLeft = Offset(cx, lineTop))
    }
}

private fun DrawScope.drawEmptyRowCell(cfg: StripDrawConfig) {
    drawRoundRect(
        cfg.colors.surface.copy(alpha = 0.55f),
        Offset(cfg.cellGapPx, 0f),
        Size((size.width - cfg.cellGapPx * 2).coerceAtLeast(0f), size.height),
        cfg.cornerRadius,
    )
    val maxW = (size.width - cfg.padHPx * 2).toInt()
    if (maxW <= 4) return
    val label = cfg.measurer.measure(
        cfg.emptyText,
        cfg.timeStyle.copy(color = cfg.colors.onSurfaceMuted),
        overflow = TextOverflow.Ellipsis,
        maxLines = 1,
        softWrap = false,
        constraints = Constraints(maxWidth = maxW),
    )
    drawText(label, topLeft = Offset(cfg.padHPx, (size.height - label.size.height) / 2f))
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
internal fun ProgrammeDetailDialog(
    channelName: String,
    programme: EpgProgrammeEntity,
    loadDescription: suspend (Long) -> String?,
    canCatchup: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onWatch: () -> Unit,
    onPlayCatchup: () -> Unit,
    onDismiss: () -> Unit,
    catchupPlayer: SettingsRepository.CatchupPlayer = SettingsRepository.CatchupPlayer.INTERNAL,
    onPlayCatchupExternal: () -> Unit = {},
    compact: Boolean = false,
    canRecord: Boolean = false,
    recording: RecordingEntity? = null,
    clashWith: String? = null,
    onRecord: () -> Unit = {},
    onStopRecording: () -> Unit = {},
    onCancelRecording: () -> Unit = {},
    seriesRuleActive: Boolean = false,
    onRecordSeries: () -> Unit = {},
    onStopSeries: () -> Unit = {},
) {
    val formatTime = rememberSystemTimeFormatter()
    val description by produceState(programme.description, programme.id) {
        value = programme.description ?: loadDescription(programme.id)
    }
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    var showPlayerChooser by remember { mutableStateOf(false) }
    if (showPlayerChooser) {
        CatchupPlayerChooser(
            onInternal = { showPlayerChooser = false; onPlayCatchup() },
            onExternal = { showPlayerChooser = false; onPlayCatchupExternal() },
            onDismiss = { showPlayerChooser = false },
        )
    }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val timeRange = formatTimeRangeLtr(formatTime(programme.startMs), formatTime(programme.stopMs))
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = programme.title,
        body = "$channelName · $timeRange",
        width = if (compact) 520.dp else 580.dp,
        modifier = Modifier.longPressMenuGuard(),
    ) {
        BackHandler { onDismiss() }
        if (!description.isNullOrBlank()) {
            MonoText(
                text = description.orEmpty(),
                style = MonoThemeTokens.typography.body,
                color = colors.onSurfaceMuted,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
        if (canRecord && clashWith != null && recording == null) {
            Spacer(Modifier.height(spacing.sm))
            MonoText(
                text = stringResource(R.string.recording_clash_with, clashWith),
                style = MonoThemeTokens.typography.meta,
                color = colors.error,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
        }
        Spacer(Modifier.height(spacing.lg))
        ProgrammeDetailButtons(
            programme = programme,
            canCatchup = canCatchup,
            catchupPlayer = catchupPlayer,
            isFavorite = isFavorite,
            canRecord = canRecord,
            recording = recording,
            seriesRuleActive = seriesRuleActive,
            firstFocus = fr,
            onAskPlayer = { showPlayerChooser = true },
            onWatch = onWatch,
            onPlayCatchup = onPlayCatchup,
            onPlayCatchupExternal = onPlayCatchupExternal,
            onRecord = onRecord,
            onStopRecording = onStopRecording,
            onCancelRecording = onCancelRecording,
            onRecordSeries = onRecordSeries,
            onStopSeries = onStopSeries,
            onToggleFavorite = onToggleFavorite,
            onDismiss = onDismiss,
        )
    }
}

@Composable
@OptIn(ExperimentalLayoutApi::class)
private fun ProgrammeDetailButtons(
    programme: EpgProgrammeEntity,
    canCatchup: Boolean,
    catchupPlayer: SettingsRepository.CatchupPlayer,
    isFavorite: Boolean,
    canRecord: Boolean,
    recording: RecordingEntity?,
    seriesRuleActive: Boolean,
    firstFocus: FocusRequester,
    onAskPlayer: () -> Unit,
    onWatch: () -> Unit,
    onPlayCatchup: () -> Unit,
    onPlayCatchupExternal: () -> Unit,
    onRecord: () -> Unit,
    onStopRecording: () -> Unit,
    onCancelRecording: () -> Unit,
    onRecordSeries: () -> Unit,
    onStopSeries: () -> Unit,
    onToggleFavorite: () -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        if (canCatchup) {
            val startCatchup = {
                when (catchupPlayer) {
                    SettingsRepository.CatchupPlayer.ASK -> onAskPlayer()
                    SettingsRepository.CatchupPlayer.INTERNAL -> onPlayCatchup()
                    SettingsRepository.CatchupPlayer.EXTERNAL -> onPlayCatchupExternal()
                }
            }
            PillButton(stringResource(R.string.content_epg_watch_start), onClick = startCatchup, primary = true, modifier = Modifier.focusRequester(firstFocus))
            PillButton(stringResource(R.string.content_epg_watch_channel), onClick = onWatch)
        } else {
            PillButton(stringResource(R.string.content_epg_watch_channel), onClick = onWatch, primary = true, modifier = Modifier.focusRequester(firstFocus))
        }
        if (canRecord) {
            val (label, click) = when (recording?.status) {
                RecordingStatus.RECORDING -> stringResource(R.string.recording_stop) to onStopRecording
                RecordingStatus.SCHEDULED -> stringResource(R.string.common_cancel) to onCancelRecording
                else -> stringResource(
                    if (programme.stopMs <= System.currentTimeMillis()) R.string.recording_from_archive else R.string.recording_record,
                ) to onRecord
            }
            PillButton(label, onClick = click)
        }
        if (canRecord && programme.stopMs > System.currentTimeMillis()) {
            PillButton(
                stringResource(if (seriesRuleActive) R.string.recording_stop_series else R.string.recording_record_series),
                onClick = if (seriesRuleActive) onStopSeries else onRecordSeries,
            )
        }
        PillButton(stringResource(if (isFavorite) R.string.content_epg_unfavourite else R.string.content_epg_favourite), onClick = onToggleFavorite)
        PillButton(stringResource(R.string.settings_close), onClick = onDismiss)
    }
}

/** Chooser for catch-up playback engine when "Play catch-up in" is set to Ask. */
@Composable
internal fun CatchupPlayerChooser(
    onInternal: () -> Unit,
    onExternal: () -> Unit,
    onDismiss: () -> Unit,
) {
    val fr = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { fr.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.settings_catchup_player),
        body = stringResource(R.string.content_epg_player_choice_description),
        width = 440.dp,
        buttons = { PillButton(stringResource(R.string.common_cancel), onClick = onDismiss) },
    ) {
        BackHandler { onDismiss() }
        MonoPopupOptionRow(
            title = stringResource(R.string.content_epg_own_player),
            icon = OwnTVIcon.PLAY,
            onClick = onInternal,
            modifier = Modifier.focusRequester(fr),
        )
        Spacer(Modifier.height(MonoThemeTokens.spacing.xs))
        MonoPopupOptionRow(
            title = stringResource(R.string.content_epg_external_player),
            icon = OwnTVIcon.EXTERNAL,
            onClick = onExternal,
        )
    }
}
