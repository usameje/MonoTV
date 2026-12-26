package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.epg.EpgProgrammePhase
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.epg.programmeMinutesRemaining
import tv.own.owntv.ui.shared.epg.programmePhase
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val SCHEDULE_CARD_WIDTH = 240.dp
private val SCHEDULE_CARD_HEIGHT = 138.dp
private val SCHEDULE_CARD_GAP = 14.dp

/**
 * Apple TV+ editorial `Info` tab panel showing the currently playing channel's full EPG
 * programme details alongside a compact `Up Next` card (or a quiet minimal fallback when no EPG
 * data exists).
 */
@Composable
internal fun LiveInfoTabContent(
    epgData: HudLiveEpgShelfData?,
    nowMs: Long,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val formatTime = rememberSystemTimeFormatter()
    val schedule = epgData?.schedule.orEmpty()
    val nowSlot = remember(epgData?.nowNext, schedule, nowMs) {
        resolveNowProgramme(epgData?.nowNext, schedule, nowMs)
    }
    val nextSlot = remember(epgData?.nowNext, schedule, nowSlot, nowMs) {
        resolveNextProgramme(epgData?.nowNext, schedule, nowSlot, nowMs)
    }

    if (nowSlot == null && nextSlot == null) {
        Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            val channelTitle = cleanLiveChannelTitle(epgData?.channelName)
            if (channelTitle.isNotBlank()) {
                MonoText(
                    text = channelTitle,
                    style = MonoThemeTokens.typography.heading,
                    color = palette.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            MonoText(
                text = stringResource(R.string.content_epg_no_guide),
                style = MonoThemeTokens.typography.body,
                color = palette.inkMuted,
                maxLines = 2,
                textDirection = TextDirection.Content,
            )
        }
        return
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(24.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1.55f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (nowSlot != null) {
                LiveInfoCurrentBlock(entry = nowSlot, nowMs = nowMs, formatTime = formatTime)
            } else {
                MonoText(
                    text = stringResource(R.string.content_epg_no_programme),
                    style = MonoThemeTokens.typography.body,
                    color = palette.inkMuted,
                    maxLines = 1,
                    textDirection = TextDirection.Content,
                )
            }
        }
        if (nextSlot != null) {
            LiveInfoUpNextCard(
                entry = nextSlot,
                formatTime = formatTime,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun LiveInfoCurrentBlock(
    entry: XtEpgEntry,
    nowMs: Long,
    formatTime: (Long) -> String,
) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    val range = formatTimeRange(formatTime(entry.startMs), formatTime(entry.stopMs)).westernDigits()
    val remaining = programmeMinutesRemaining(entry.stopMs, nowMs).toInt()
    val remainingText = if (remaining in 1..600) {
        stringResource(R.string.player_minutes_left, remaining).westernDigits()
    } else null
    LiveInfoCurrentHeader(timeRange = range, remainingText = remainingText)
    MonoText(
        text = cleanEpgProgrammeTitle(entry.title),
        style = typography.heading.copy(fontWeight = FontWeight.Bold),
        color = palette.ink,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDirection = TextDirection.Content,
    )
    if (entry.stopMs > entry.startMs && nowMs in entry.startMs until entry.stopMs) {
        val progress = programmeProgress(entry.startMs, entry.stopMs, nowMs)
        if (progress > 0f) {
            MonoProgressBar(
                progress = progress,
                height = 3.dp,
                modifier = Modifier.fillMaxWidth(0.55f).padding(vertical = 2.dp),
            )
        }
    }
    entry.description?.trim()?.takeIf { it.isNotEmpty() }?.let { synopsis ->
        MonoText(
            text = synopsis,
            style = typography.body,
            color = palette.inkSubtle,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}

@Composable
private fun LiveInfoCurrentHeader(timeRange: String, remainingText: String?) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    val sep = stringResource(R.string.player_metadata_separator).trim()
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LivePulseDot(size = 9.dp)
            MonoText(
                text = stringResource(R.string.home_row_on_now).uppercase(Locale.current.platformLocale),
                style = typography.meta.copy(fontWeight = FontWeight.Bold, letterSpacing = 0.5.sp),
                color = palette.ink,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
        }
        MonoText(
            text = timeRange,
            style = typography.meta,
            color = palette.inkMuted,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        if (!remainingText.isNullOrBlank()) {
            MonoText(
                text = sep,
                style = typography.meta,
                color = palette.inkMuted,
                maxLines = 1,
            )
            MonoText(
                text = remainingText,
                style = typography.meta,
                color = palette.inkMuted,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
        }
    }
}

@Composable
private fun LiveInfoUpNextCard(
    entry: XtEpgEntry,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    val shape = MonoThemeTokens.shapes.medium
    Column(
        modifier = modifier
            .clip(shape)
            .background(palette.hudControlSurface)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        MonoText(
            text = stringResource(R.string.player_up_next_label).uppercase(Locale.current.platformLocale),
            style = typography.meta.copy(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 0.6.sp),
            color = palette.inkMuted,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
        MonoText(
            text = cleanEpgProgrammeTitle(entry.title),
            style = typography.label.copy(fontWeight = FontWeight.SemiBold),
            color = palette.ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        MonoText(
            text = formatTimeRange(formatTime(entry.startMs), formatTime(entry.stopMs)).westernDigits(),
            style = typography.meta,
            color = palette.inkMuted,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
        entry.description?.trim()?.takeIf { it.isNotEmpty() }?.let { synopsis ->
            MonoText(
                text = synopsis,
                style = typography.meta,
                color = palette.inkSubtle,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}

/**
 * Horizontal strip of today's programmes for the currently playing channel: past catch-up slots
 * (playable when supported), highlighted live slot with [LivePulseDot] and inset [MonoProgressBar],
 * and upcoming slots with LTR time ranges.
 */
@Composable
internal fun LiveScheduleTabContent(
    schedule: List<HudScheduleItem>,
    loading: Boolean,
    focusIdx: Int,
    nowMs: Long,
    listState: LazyListState,
    initialFocus: FocusRequester,
    onFocusedIndex: (Int) -> Unit,
    onPickCatchup: ((Long) -> Unit)?,
    onPickLive: () -> Unit,
    onUpToTabs: () -> Unit,
) {
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    if (schedule.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(SCHEDULE_CARD_HEIGHT)
                .padding(horizontal = spacing.tvSafeHorizontal),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (loading) {
                CinemaLoadingSpinner(ringSize = 28.dp)
            } else {
                MonoText(
                    text = stringResource(R.string.content_epg_no_guide),
                    style = MonoThemeTokens.typography.body,
                    color = palette.inkMuted,
                    maxLines = 1,
                    textDirection = TextDirection.Content,
                )
            }
        }
        return
    }
    val formatTime = rememberSystemTimeFormatter()
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
        horizontalArrangement = Arrangement.spacedBy(SCHEDULE_CARD_GAP),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                onUpToTabs()
                true
            } else false
        },
    ) {
        itemsIndexed(schedule, key = { idx, slot -> slot.startMs * 31L + idx }) { idx, slot ->
            val phase = programmePhase(slot.startMs, slot.stopMs, nowMs)
            LiveScheduleSlotCard(
                slot = slot,
                phase = phase,
                nowMs = nowMs,
                formatTime = formatTime,
                onClick = {
                    when (phase) {
                        EpgProgrammePhase.PAST -> if (slot.canCatchup) onPickCatchup?.invoke(slot.id)
                        EpgProgrammePhase.NOW -> onPickLive()
                        EpgProgrammePhase.LATER -> Unit
                    }
                },
                modifier = Modifier
                    .onFocusChanged { if (it.isFocused) onFocusedIndex(idx) }
                    .then(if (idx == focusIdx) Modifier.focusRequester(initialFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun LiveScheduleSlotCard(
    slot: HudScheduleItem,
    phase: EpgProgrammePhase,
    nowMs: Long,
    formatTime: (Long) -> String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val shape = MonoThemeTokens.shapes.medium
    val isNow = phase == EpgProgrammePhase.NOW
    val isPastNoCatchup = phase == EpgProgrammePhase.PAST && !slot.canCatchup
    val timeRange = formatTimeRange(formatTime(slot.startMs), formatTime(slot.stopMs)).westernDigits()

    Column(
        modifier = modifier
            .size(SCHEDULE_CARD_WIDTH, SCHEDULE_CARD_HEIGHT)
            .clip(shape)
            .background(palette.hudControlSurface)
            .then(if (focused) Modifier.border(2.5.dp, palette.focusFill, shape) else Modifier)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .alpha(if (isPastNoCatchup && !focused) 0.62f else 1f)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ScheduleSlotTimeRow(
            phase = phase,
            canCatchup = slot.canCatchup,
            timeRange = timeRange,
            focused = focused,
        )
        MonoText(
            text = cleanEpgProgrammeTitle(slot.title),
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (isNow || focused) FontWeight.Bold else FontWeight.SemiBold,
            ),
            color = palette.ink,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
        Spacer(Modifier.weight(1f))
        ScheduleSlotFooter(slot = slot, phase = phase, nowMs = nowMs)
    }
}

@Composable
private fun ScheduleSlotTimeRow(
    phase: EpgProgrammePhase,
    canCatchup: Boolean,
    timeRange: String,
    focused: Boolean,
) {
    val palette = PlayerHudTheme.palette
    val isNow = phase == EpgProgrammePhase.NOW
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (isNow) {
            LivePulseDot(size = 8.dp)
        } else if (phase == EpgProgrammePhase.PAST && canCatchup) {
            OwnTVIcon(OwnTVIcon.CATCHUP, tint = palette.inkSubtle, modifier = Modifier.size(13.dp))
        }
        MonoText(
            text = timeRange,
            style = MonoThemeTokens.typography.meta.copy(
                fontWeight = if (isNow || focused) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = if (isNow || focused) palette.ink else palette.inkMuted,
            maxLines = 1,
            textDirection = TextDirection.Ltr,
        )
    }
}

@Composable
private fun ScheduleSlotFooter(
    slot: HudScheduleItem,
    phase: EpgProgrammePhase,
    nowMs: Long,
) {
    val palette = PlayerHudTheme.palette
    val typography = MonoThemeTokens.typography
    if (phase == EpgProgrammePhase.PAST && slot.canCatchup) {
        MonoText(
            text = stringResource(R.string.content_catchup),
            style = typography.meta.copy(fontSize = 11.sp, fontWeight = FontWeight.Medium),
            color = palette.inkSubtle,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
        return
    }
    slot.description?.trim()?.takeIf { it.isNotEmpty() }?.let { desc ->
        MonoText(
            text = desc,
            style = typography.meta.copy(fontSize = 11.5.sp),
            color = palette.inkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
    if (phase == EpgProgrammePhase.NOW && slot.stopMs > slot.startMs) {
        val progress = programmeProgress(slot.startMs, slot.stopMs, nowMs)
        if (progress > 0f) {
            MonoProgressBar(
                progress = progress,
                height = 3.dp,
                modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
            )
        }
    }
}

internal fun activeScheduleIndex(schedule: List<HudScheduleItem>, nowMs: Long): Int {
    if (schedule.isEmpty()) return 0
    schedule.indexOfFirst { programmePhase(it.startMs, it.stopMs, nowMs) == EpgProgrammePhase.NOW }
        .takeIf { it >= 0 }?.let { return it }
    schedule.indexOfFirst { programmePhase(it.startMs, it.stopMs, nowMs) == EpgProgrammePhase.LATER }
        .takeIf { it >= 0 }?.let { return it }
    return schedule.lastIndex
}

private fun resolveNowProgramme(nowNext: EpgNowNext?, schedule: List<HudScheduleItem>, nowMs: Long): XtEpgEntry? {
    val fromSchedule = schedule.firstOrNull { programmePhase(it.startMs, it.stopMs, nowMs) == EpgProgrammePhase.NOW }
    val fromNowNext = nowNext?.now
    val scheduleDesc = fromSchedule?.description
    return when {
        fromNowNext != null && !fromNowNext.description.isNullOrBlank() -> fromNowNext
        fromNowNext != null && !scheduleDesc.isNullOrBlank() -> fromNowNext.copy(description = scheduleDesc)
        fromNowNext != null -> fromNowNext
        fromSchedule != null -> XtEpgEntry(fromSchedule.title, fromSchedule.description, fromSchedule.startMs, fromSchedule.stopMs, fromSchedule.id)
        else -> null
    }
}

private fun resolveNextProgramme(
    nowNext: EpgNowNext?,
    schedule: List<HudScheduleItem>,
    nowSlot: XtEpgEntry?,
    nowMs: Long,
): XtEpgEntry? {
    val afterMs = nowSlot?.startMs ?: nowMs
    val fromSchedule = schedule.firstOrNull { it.startMs > afterMs }
    val fromNowNext = nowNext?.next
    val scheduleDesc = fromSchedule?.description
    return when {
        fromNowNext != null && !fromNowNext.description.isNullOrBlank() -> fromNowNext
        fromNowNext != null && !scheduleDesc.isNullOrBlank() -> fromNowNext.copy(description = scheduleDesc)
        fromNowNext != null -> fromNowNext
        fromSchedule != null -> XtEpgEntry(fromSchedule.title, fromSchedule.description, fromSchedule.startMs, fromSchedule.stopMs, fromSchedule.id)
        else -> null
    }
}
