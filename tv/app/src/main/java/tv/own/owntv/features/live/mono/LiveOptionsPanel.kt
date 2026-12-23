package tv.own.owntv.features.live.mono

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatTimeRange
import tv.own.owntv.ui.shared.epg.isolated
import tv.own.owntv.ui.shared.format.westernDigits

/** The rows of a channel's panel that open something of their own. */
internal class LiveOptionsCalls(
    val onWatchChannel: () -> Unit,
    val onWatchFromStart: (EpgProgrammeEntity) -> Unit,
    val onOpenDaySheet: () -> Unit,
    val onOpenCatchupJump: () -> Unit,
    val onOpenScheduleRecording: () -> Unit,
    val onOpenDayPicker: () -> Unit,
    val onOpenMatchEpg: () -> Unit,
    val onOpenOffsetEpg: () -> Unit,
    val onOpenRename: () -> Unit,
    val onOpenPlaylistPicker: () -> Unit,
    val onAddToMultiview: () -> Unit,
    /** The panel stays until the move list is there, so focus is never on the page in between. */
    val onMove: () -> Unit,
    val onMoveToCategory: () -> Unit,
    val onDismiss: () -> Unit,
)

/** The held channel, and the programme of the timetable it was held on. */
private class LiveOptionsTarget(
    val liveVm: LiveViewModel,
    val epgVm: EpgViewModel,
    val channel: ChannelEntity,
    val programme: EpgProgrammeEntity?,
    val nowMs: Long,
    val isFavorite: Boolean,
) {
    val time: LiveMenuTime = when {
        programme == null -> LiveMenuTime.NONE
        programme.startMs > nowMs -> LiveMenuTime.FUTURE
        programme.stopMs <= nowMs -> LiveMenuTime.PAST
        else -> LiveMenuTime.NOW
    }
}

/** Hold OK on a channel card or in the timetable: the two-page panel, rows as [liveMenuPages] has them. */
@Composable
internal fun MonoLiveOptionsMenu(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    nowMs: Long,
    isFavorite: Boolean,
    hasMultiplePlaylists: Boolean,
    inGuide: Boolean,
    inRecent: Boolean,
    /** The list the channel was held in; null in a search. */
    list: LiveKey?,
    calls: LiveOptionsCalls,
) {
    val target = LiveOptionsTarget(liveVm, epgVm, channel, programme, nowMs, isFavorite)
    val onNow by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val formatTime = rememberSystemTimeFormatter()
    val settings: SettingsRepository = koinInject()
    val multiviewOn by settings.multiviewEnabled.collectAsStateWithLifecycle(false)
    val pages = liveMenuPages(
        LiveMenuFacts(
            time = target.time,
            hasProgramme = programme != null || channel.id in onNow,
            canReplay = programme != null && epgVm.canCatchup(channel, programme, nowMs),
            catchup = channel.catchup,
            inGuide = inGuide,
            severalPlaylists = hasMultiplePlaylists,
            inRecent = inRecent,
            multiviewOn = multiviewOn,
            canMove = list?.hasOwnOrder == true,
            inOwnCategory = list is LiveKey.Custom,
        ),
    )
    val gate: MenuChangeGate = koinInject()
    val rows = (pages.first + pages.more.flatten()).associateWith { row ->
        liveAction(row, target, list, calls).let { it.copy(onClick = gate.guarding(row.changeKey, it.onClick)) }
    }
    MonoOptionsPanel(
        title = LocalChannelNames.current.of(channel).name,
        subtitle = programme?.let { "${isolated(it.title)} · ${formatTimeRange(formatTime(it.startMs), formatTime(it.stopMs))}" },
        pages = pages.map(rows::getValue),
        onDismiss = calls.onDismiss,
    )
}

/** The shared key of a row that changes the list ([MenuChangeGate.guarding]); null for every other row. */
internal val LiveMenuRow.changeKey: String?
    get() = when (this) {
        LiveMenuRow.RENAME -> "rename"
        LiveMenuRow.HIDE -> "hide"
        LiveMenuRow.REMOVE_RECENT -> "remove_history"
        LiveMenuRow.MOVE -> "move"
        LiveMenuRow.MOVE_TO_CATEGORY -> "move_to_category"
        LiveMenuRow.REMOVE_FROM_CATEGORY -> "remove_from_category"
        else -> null
    }

@Composable
private fun liveAction(row: LiveMenuRow, target: LiveOptionsTarget, list: LiveKey?, calls: LiveOptionsCalls): PanelAction {
    fun closing(then: () -> Unit): () -> Unit = { calls.onDismiss(); then() }
    return when (row) {
        LiveMenuRow.WATCH -> action(row, R.string.content_epg_watch_channel, OwnTVIcon.PLAY, closing(calls.onWatchChannel))
        LiveMenuRow.WATCH_FROM_START ->
            action(row, R.string.content_epg_watch_start, OwnTVIcon.REWIND, closing { target.programme?.let(calls.onWatchFromStart) })
        LiveMenuRow.REMIND -> remindAction(target, calls.onDismiss)
        LiveMenuRow.DETAILS -> action(row, R.string.content_programme_details, OwnTVIcon.INFO, closing(calls.onOpenDaySheet))
        LiveMenuRow.FAVORITE -> favoriteAction(target, calls.onDismiss)
        LiveMenuRow.RECORD -> recordAction(target, calls.onDismiss)
        LiveMenuRow.CATCHUP_JUMP -> action(row, R.string.content_catchup_jump, OwnTVIcon.CATCHUP, closing(calls.onOpenCatchupJump))
        LiveMenuRow.SCHEDULE -> action(row, R.string.recording_schedule, OwnTVIcon.CALENDAR, closing(calls.onOpenScheduleRecording))
        LiveMenuRow.EXTERNAL ->
            action(row, R.string.content_play_external_short, OwnTVIcon.EXTERNAL, closing { target.liveVm.playExternal(target.channel) })
        LiveMenuRow.MULTIVIEW -> action(row, R.string.multiview_add_to, OwnTVIcon.MULTIVIEW, closing(calls.onAddToMultiview))
        LiveMenuRow.GO_TO_DAY -> action(row, R.string.live_day_picker_title, OwnTVIcon.CALENDAR, closing(calls.onOpenDayPicker))
        LiveMenuRow.MATCH_GUIDE -> action(row, R.string.content_match_epg, OwnTVIcon.SPARKLE, closing(calls.onOpenMatchEpg))
        LiveMenuRow.TIME_OFFSET -> action(
            row, R.string.content_epg_time_offset, OwnTVIcon.CLOCK, closing(calls.onOpenOffsetEpg),
            value = target.epgVm.currentEpgShift(target.channel)?.let { liveEpgShiftLabel(it).westernDigits() }
                ?: stringResource(R.string.content_epg_offset_global_short),
        )
        LiveMenuRow.RENAME -> action(row, R.string.content_rename, OwnTVIcon.PENCIL, closing(calls.onOpenRename))
        LiveMenuRow.PLAYLIST -> action(row, R.string.content_playlist_picker_title, OwnTVIcon.PLAYLIST, closing(calls.onOpenPlaylistPicker))
        LiveMenuRow.MOVE -> action(row, R.string.content_move, OwnTVIcon.MOVE, calls.onMove)
        LiveMenuRow.MOVE_TO_CATEGORY -> action(row, R.string.content_move_to_category, OwnTVIcon.FOLDER, closing(calls.onMoveToCategory))
        LiveMenuRow.REMOVE_FROM_CATEGORY -> action(
            row, R.string.content_remove_from_category, OwnTVIcon.CLOSE,
            closing { (list as? LiveKey.Custom)?.let { target.liveVm.removeFromCustomCategory(target.channel, it) } },
        )
        LiveMenuRow.REMOVE_RECENT -> action(
            row, R.string.live_remove_recent, OwnTVIcon.HISTORY,
            onClick = { target.liveVm.removeFromHistory(target.channel.id); calls.onDismiss() },
        )
        LiveMenuRow.HIDE -> action(
            row, R.string.content_hide_channel, OwnTVIcon.EYE_OFF,
            onClick = { target.liveVm.hideChannel(target.channel); calls.onDismiss() }, danger = true,
        )
    }
}

@Composable
private fun action(
    row: LiveMenuRow,
    @StringRes label: Int,
    icon: OwnTVIcon,
    onClick: () -> Unit,
    value: String? = null,
    danger: Boolean = false,
) = PanelAction(row.name, stringResource(label), icon, value = value, danger = danger, onClick = onClick)

@Composable
private fun favoriteAction(target: LiveOptionsTarget, onDismiss: () -> Unit) = PanelAction(
    key = LiveMenuRow.FAVORITE.name,
    label = stringResource(if (target.isFavorite) R.string.content_epg_remove_favourite else R.string.content_epg_add_favourite),
    icon = OwnTVIcon.FAVORITE,
    iconFilled = target.isFavorite,
    onClick = { target.liveVm.toggleFavorite(target.channel); onDismiss() },
)

@Composable
private fun remindAction(target: LiveOptionsTarget, onDismiss: () -> Unit): PanelAction {
    val reminders by target.epgVm.reminderRows.collectAsStateWithLifecycle()
    val leadMinutes by target.epgVm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val isSet = reminders.any { it.channelId == target.channel.id && it.startMs == target.programme?.startMs }
    return PanelAction(
        key = LiveMenuRow.REMIND.name,
        label = stringResource(if (isSet) R.string.content_reminder_set else R.string.content_remind_me),
        icon = OwnTVIcon.BELL,
        value = if (isSet) null else reminderLeadText(leadMinutes).westernDigits(),
        checked = isSet,
        onClick = { target.programme?.let { target.epgVm.toggleReminder(target.channel, it) }; onDismiss() },
    )
}

/** Records the held programme while it can be, else the channel from now on. */
@Composable
private fun recordAction(target: LiveOptionsTarget, onDismiss: () -> Unit): PanelAction {
    val channel = target.channel
    val rows by target.epgVm.recordingRows.collectAsStateWithLifecycle()
    val recordingChannels by target.liveVm.recordingChannelIds.collectAsStateWithLifecycle()
    val programme = target.programme?.takeIf { target.epgVm.canRecord(channel, it, target.nowMs) }
    val recording = remember(rows, channel.id, programme?.startMs) { programme?.let { target.epgVm.recordingFor(channel, it) } }
    val running = if (programme != null) recording?.status == RecordingStatus.RECORDING else channel.id in recordingChannels
    return PanelAction(
        key = LiveMenuRow.RECORD.name,
        label = stringResource(
            when {
                running -> R.string.recording_stop
                recording?.status == RecordingStatus.SCHEDULED -> R.string.common_cancel
                else -> R.string.recording_record
            },
        ),
        icon = OwnTVIcon.REC,
        iconFilled = running,
        onClick = {
            when {
                programme == null -> if (running) target.liveVm.stopRecordingOn(channel) else target.liveVm.recordNow(channel)
                recording == null -> target.epgVm.record(channel, programme)
                running -> target.epgVm.stopRecording(recording)
                else -> target.epgVm.cancelRecording(recording)
            }
            onDismiss()
        },
    )
}
