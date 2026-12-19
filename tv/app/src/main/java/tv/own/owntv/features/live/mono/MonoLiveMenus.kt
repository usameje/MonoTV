package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoMenuDivider
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * Compact near-opaque Hold-OK / Menu options panel for a focused channel + programme,
 * preserving every IPTV power feature without toolbar clutter.
 */
@Composable
internal fun MonoLiveOptionsMenu(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    nowMs: Long,
    isFavorite: Boolean,
    hasMultiplePlaylists: Boolean,
    onWatchChannel: () -> Unit,
    onWatchFromStart: (EpgProgrammeEntity) -> Unit,
    onOpenDaySheet: () -> Unit,
    onOpenCatchupJump: () -> Unit,
    onOpenScheduleRecording: () -> Unit,
    onOpenDayPicker: () -> Unit,
    onOpenSortPicker: () -> Unit,
    onOpenMatchEpg: () -> Unit,
    onOpenOffsetEpg: () -> Unit,
    onOpenRename: () -> Unit,
    onOpenPlaylistPicker: () -> Unit,
    onAddToMultiview: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { firstFocus.requestFocus() } }
    val cleanName = remember(channel.name) { ProviderTags.parse(channel.name).name.ifBlank { channel.name } }
    val formatTime = rememberSystemTimeFormatter()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val recordingChannelIds by liveVm.recordingChannelIds.collectAsStateWithLifecycle()
    val leadMinutes by epgVm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val sortMode by liveVm.sortMode.collectAsStateWithLifecycle()

    val canCatchupProg = programme != null && epgVm.canCatchup(channel, programme, nowMs)
    val progRecording = remember(recordingRows, channel.id, programme?.startMs) {
        programme?.let { epgVm.recordingFor(channel, it) }
    }
    val channelRecording = channel.id in recordingChannelIds
    val reminderSet = programme != null && reminderRows.any { it.channelId == channel.id && it.startMs == programme.startMs }
    val subtitle = programme?.let {
        "${it.title} · ${formatTimeRangeLtr(formatTime(it.startMs), formatTime(it.stopMs))}"
    }
    val offsetLabel = epgVm.currentEpgShift(channel)?.let { liveEpgShiftLabel(it).westernDigits() }
        ?: stringResource(R.string.content_epg_offset_global_short)

    MonoMenuPopupHost(width = 360.dp, onDismiss = onDismiss, alignment = Alignment.CenterEnd) {
        MonoMenuHeader(title = cleanName, subtitle = subtitle)
        MonoMenuItem(
            text = stringResource(R.string.content_epg_watch_channel),
            icon = OwnTVIcon.PLAY,
            onClick = { onDismiss(); onWatchChannel() },
            modifier = Modifier.focusRequester(firstFocus),
        )
        if (canCatchupProg && programme != null) {
            MonoMenuItem(
                text = stringResource(R.string.content_epg_watch_start),
                icon = OwnTVIcon.REWIND,
                onClick = { onDismiss(); onWatchFromStart(programme) },
            )
        }
        MonoMenuItem(
            text = stringResource(R.string.content_programme_details),
            icon = OwnTVIcon.INFO,
            onClick = { onDismiss(); onOpenDaySheet() },
        )
        MonoMenuItem(
            text = stringResource(if (isFavorite) R.string.content_epg_remove_favourite else R.string.content_epg_add_favourite),
            icon = OwnTVIcon.FAVORITE,
            iconFilled = isFavorite,
            onClick = { liveVm.toggleFavorite(channel); onDismiss() },
        )
        MonoMenuDivider()
        if (channel.catchup) {
            MonoMenuItem(
                text = stringResource(R.string.content_catchup_jump),
                icon = OwnTVIcon.CATCHUP,
                onClick = { onDismiss(); onOpenCatchupJump() },
            )
        }
        MonoLiveRecordAndReminderItems(
            liveVm = liveVm,
            epgVm = epgVm,
            channel = channel,
            programme = programme,
            nowMs = nowMs,
            channelRecording = channelRecording,
            progRecordingStatus = progRecording?.status,
            reminderSet = reminderSet,
            leadMinutes = leadMinutes,
            onStopOrCancelProg = {
                progRecording?.let { rec ->
                    if (rec.status == RecordingStatus.RECORDING) epgVm.stopRecording(rec) else epgVm.cancelRecording(rec)
                }
            },
            onOpenScheduleRecording = onOpenScheduleRecording,
            onDismiss = onDismiss,
        )
        MonoMenuItem(
            text = stringResource(R.string.multiview_add_to),
            icon = OwnTVIcon.MULTIVIEW,
            onClick = { onDismiss(); onAddToMultiview() },
        )
        MonoMenuDivider()
        MonoMenuItem(
            text = stringResource(R.string.live_day_picker_title),
            icon = OwnTVIcon.CALENDAR,
            onClick = { onDismiss(); onOpenDayPicker() },
        )
        MonoMenuItem(
            text = stringResource(R.string.live_sort_channels_title),
            icon = OwnTVIcon.SORT,
            value = stringResource(
                if (sortMode == SettingsRepository.SortMode.ALPHA) R.string.content_epg_sort_alpha
                else R.string.content_epg_sort_provider,
            ),
            onClick = { onDismiss(); onOpenSortPicker() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_match_epg),
            icon = OwnTVIcon.SPARKLE,
            onClick = { onDismiss(); onOpenMatchEpg() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_epg_time_offset),
            icon = OwnTVIcon.CLOCK,
            value = offsetLabel,
            onClick = { onDismiss(); onOpenOffsetEpg() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_rename),
            icon = OwnTVIcon.PENCIL,
            onClick = { onDismiss(); onOpenRename() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_hide_channel),
            icon = OwnTVIcon.EYE_OFF,
            danger = true,
            onClick = { liveVm.hideChannel(channel); onDismiss() },
        )
        if (hasMultiplePlaylists) {
            MonoMenuDivider()
            MonoMenuItem(
                text = stringResource(R.string.content_playlist_picker_title),
                icon = OwnTVIcon.PLAYLIST,
                onClick = { onDismiss(); onOpenPlaylistPicker() },
            )
        }
    }
}

@Composable
private fun MonoLiveRecordAndReminderItems(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    nowMs: Long,
    channelRecording: Boolean,
    progRecordingStatus: RecordingStatus?,
    reminderSet: Boolean,
    leadMinutes: Int,
    onStopOrCancelProg: () -> Unit,
    onOpenScheduleRecording: () -> Unit,
    onDismiss: () -> Unit,
) {
    if (programme != null && programme.startMs > nowMs) {
        MonoMenuItem(
            text = stringResource(if (reminderSet) R.string.content_reminder_set else R.string.content_remind_me),
            icon = OwnTVIcon.BELL,
            value = if (reminderSet) null else reminderLeadText(leadMinutes).westernDigits(),
            checked = reminderSet,
            onClick = { epgVm.toggleReminder(channel, programme); onDismiss() },
        )
    }
    if (programme != null && epgVm.canRecord(channel, programme, nowMs)) {
        val labelRes = when (progRecordingStatus) {
            RecordingStatus.RECORDING -> R.string.recording_stop
            RecordingStatus.SCHEDULED -> R.string.common_cancel
            else -> R.string.recording_record
        }
        MonoMenuItem(
            text = stringResource(labelRes),
            icon = OwnTVIcon.REC,
            iconFilled = progRecordingStatus == RecordingStatus.RECORDING,
            onClick = {
                if (progRecordingStatus != null) onStopOrCancelProg() else epgVm.record(channel, programme)
                onDismiss()
            },
        )
    } else {
        MonoMenuItem(
            text = stringResource(if (channelRecording) R.string.recording_stop else R.string.recording_record),
            icon = OwnTVIcon.REC,
            iconFilled = channelRecording,
            onClick = {
                if (channelRecording) liveVm.stopRecordingOn(channel) else liveVm.recordNow(channel)
                onDismiss()
            },
        )
    }
    MonoMenuItem(
        text = stringResource(R.string.recording_schedule),
        icon = OwnTVIcon.CALENDAR,
        onClick = { onDismiss(); onOpenScheduleRecording() },
    )
}

/** Compact menu shown when pressing short OK on a future programme slot. */
@Composable
internal fun MonoFutureProgrammeMenu(
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity,
    nowMs: Long,
    onWatchLive: () -> Unit,
    onOpenDetails: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { firstFocus.requestFocus() } }
    val formatTime = rememberSystemTimeFormatter()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val leadMinutes by epgVm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val reminderSet = reminderRows.any { it.channelId == channel.id && it.startMs == programme.startMs }
    val recording = remember(recordingRows, channel.id, programme.startMs) { epgVm.recordingFor(channel, programme) }
    val range = formatTimeRangeLtr(formatTime(programme.startMs), formatTime(programme.stopMs))

    MonoMenuPopupHost(width = 340.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = programme.title, subtitle = range)
        MonoMenuItem(
            text = stringResource(if (reminderSet) R.string.content_reminder_set else R.string.content_remind_me),
            icon = OwnTVIcon.BELL,
            value = if (reminderSet) null else reminderLeadText(leadMinutes).westernDigits(),
            checked = reminderSet,
            onClick = { epgVm.toggleReminder(channel, programme); onDismiss() },
            modifier = Modifier.focusRequester(firstFocus),
        )
        if (epgVm.canRecord(channel, programme, nowMs)) {
            MonoMenuItem(
                text = stringResource(if (recording != null) R.string.common_cancel else R.string.recording_record),
                icon = OwnTVIcon.REC,
                onClick = {
                    if (recording != null) epgVm.cancelRecording(recording) else epgVm.record(channel, programme)
                    onDismiss()
                },
            )
        }
        MonoMenuItem(
            text = stringResource(R.string.content_epg_watch_channel),
            icon = OwnTVIcon.PLAY,
            onClick = { onDismiss(); onWatchLive() },
        )
        MonoMenuItem(
            text = stringResource(R.string.content_programme_details),
            icon = OwnTVIcon.INFO,
            onClick = { onDismiss(); onOpenDetails() },
        )
    }
}

/** Compact day jumper menu for the EPG timeline. */
@Composable
internal fun MonoLiveDayMenu(
    nowMs: Long,
    onJumpNow: () -> Unit,
    onJumpDay: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { firstFocus.requestFocus() } }
    val formatDay = rememberBestDateFormatter("EEEMMMd")
    val offsets = remember { listOf(-1, 0, 1, 2) }
    MonoMenuPopupHost(width = 300.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = stringResource(R.string.live_day_picker_title))
        MonoMenuItem(
            text = stringResource(R.string.content_epg_now_short),
            icon = OwnTVIcon.NOW,
            onClick = { onJumpNow(); onDismiss() },
            modifier = Modifier.focusRequester(firstFocus),
        )
        offsets.forEach { offset ->
            val start = monoDayStartMs(nowMs, offset)
            val label = when (offset) {
                -1 -> stringResource(R.string.content_epg_yesterday)
                0 -> stringResource(R.string.content_epg_today)
                1 -> stringResource(R.string.content_epg_tomorrow)
                else -> formatDay(start).westernDigits()
            }
            MonoMenuItem(
                text = label,
                icon = OwnTVIcon.CALENDAR,
                onClick = { onJumpDay(if (offset == 0) nowMs else start + 9L * 3_600_000L); onDismiss() },
            )
        }
    }
}

/** Compact channel sort menu (Provider order vs A–Z). */
@Composable
internal fun MonoLiveSortMenu(
    sortMode: SettingsRepository.SortMode,
    onToggleSort: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(40); runCatching { firstFocus.requestFocus() } }
    MonoMenuPopupHost(width = 300.dp, onDismiss = onDismiss, alignment = Alignment.Center) {
        MonoMenuHeader(title = stringResource(R.string.live_sort_channels_title))
        MonoMenuItem(
            text = stringResource(R.string.content_sort_provider_order),
            checked = sortMode == SettingsRepository.SortMode.PLAYLIST,
            onClick = {
                if (sortMode != SettingsRepository.SortMode.PLAYLIST) onToggleSort()
                onDismiss()
            },
            modifier = Modifier.focusRequester(firstFocus),
        )
        MonoMenuItem(
            text = stringResource(R.string.content_epg_sort_alpha),
            checked = sortMode == SettingsRepository.SortMode.ALPHA,
            onClick = {
                if (sortMode != SettingsRepository.SortMode.ALPHA) onToggleSort()
                onDismiss()
            },
        )
    }
}
