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
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPopupHost
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.format.westernDigits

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
    val range = formatTimeRange(formatTime(programme.startMs), formatTime(programme.stopMs))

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
