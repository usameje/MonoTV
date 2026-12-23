package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.format.westernDigits

/** The panel of a short OK on a programme that is still to come. */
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
    val formatTime = rememberSystemTimeFormatter()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val leadMinutes by epgVm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val reminderSet = reminderRows.any { it.channelId == channel.id && it.startMs == programme.startMs }
    val recording = remember(recordingRows, channel.id, programme.startMs) { epgVm.recordingFor(channel, programme) }
    val remind = PanelAction(
        key = "remind",
        label = stringResource(if (reminderSet) R.string.content_reminder_set else R.string.content_remind_me),
        icon = OwnTVIcon.BELL,
        value = if (reminderSet) null else reminderLeadText(leadMinutes).westernDigits(),
        checked = reminderSet,
    ) { epgVm.toggleReminder(channel, programme); onDismiss() }
    val record = PanelAction(
        key = "record",
        label = stringResource(if (recording != null) R.string.recording_cancel else R.string.recording_record),
        icon = OwnTVIcon.REC,
    ) {
        if (recording != null) epgVm.cancelRecording(recording) else epgVm.record(channel, programme)
        onDismiss()
    }
    val watch = PanelAction("watch", stringResource(R.string.content_epg_watch_channel), OwnTVIcon.PLAY) { onDismiss(); onWatchLive() }
    val details = PanelAction("details", stringResource(R.string.content_programme_details), OwnTVIcon.INFO) { onDismiss(); onOpenDetails() }
    MonoOptionsPanel(
        title = programme.title,
        subtitle = formatTimeRange(formatTime(programme.startMs), formatTime(programme.stopMs)),
        pages = PanelPages(listOfNotNull(remind, record.takeIf { epgVm.canRecord(channel, programme, nowMs) }, watch, details)),
        onDismiss = onDismiss,
    )
}

/** The days the guide can jump to, behind its day pill. */
@Composable
internal fun MonoLiveDayMenu(
    nowMs: Long,
    onJumpNow: () -> Unit,
    onJumpDay: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val formatDay = rememberBestDateFormatter("EEEMMMd")
    val now = PanelAction("now", stringResource(R.string.content_epg_now_short), OwnTVIcon.NOW) { onJumpNow(); onDismiss() }
    val days = listOf(-1, 0, 1, 2).map { offset ->
        val start = monoDayStartMs(nowMs, offset)
        val label = when (offset) {
            -1 -> stringResource(R.string.content_epg_yesterday)
            0 -> stringResource(R.string.content_epg_today)
            1 -> stringResource(R.string.content_epg_tomorrow)
            else -> formatDay(start).westernDigits()
        }
        PanelAction("day$offset", label, OwnTVIcon.CALENDAR) {
            onJumpDay(if (offset == 0) nowMs else start + 9L * 3_600_000L)
            onDismiss()
        }
    }
    MonoOptionsPanel(stringResource(R.string.live_day_picker_title), PanelPages(listOf(now) + days), onDismiss)
}

/** The order of the channels: the playlist's or by name. */
@Composable
internal fun MonoLiveSortMenu(
    sortMode: SettingsRepository.SortMode,
    onToggleSort: () -> Unit,
    onDismiss: () -> Unit,
) {
    val choices = listOf(
        SettingsRepository.SortMode.PLAYLIST to stringResource(R.string.content_sort_provider_order),
        SettingsRepository.SortMode.ALPHA to stringResource(R.string.content_epg_sort_alpha),
    )
    MonoOptionsPanel(
        title = stringResource(R.string.live_sort_channels_title),
        pages = PanelPages(
            choices.map { (mode, label) ->
                PanelAction(key = mode.name, label = label, icon = null, checked = sortMode == mode) {
                    if (sortMode != mode) onToggleSort()
                    onDismiss()
                }
            },
        ),
        onDismiss = onDismiss,
        startKey = sortMode.name,
    )
}
