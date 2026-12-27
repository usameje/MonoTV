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
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.all
import tv.own.owntv.ui.components.mono.withActions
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
    val onOpenMatchEpg: () -> Unit,
    val onOpenOffsetEpg: () -> Unit,
    val onOpenRename: () -> Unit,
    /** The panel stays until the move list is there, so focus is never on the page in between. */
    val onMove: () -> Unit,
    val onMoveToCategory: () -> Unit,
    /** As [onMove], for the category of Home's row; null outside the row of a favourite one. */
    val onMoveCategory: (() -> Unit)?,
    /** The channel was hidden. */
    val onHidden: () -> Unit,
    val onDismiss: () -> Unit,
)

/** What is recorded or planned: of [programme], or, without one that can be recorded, of the channel from now on. */
private class LiveRecordState(val programme: EpgProgrammeEntity?, val recording: RecordingEntity?, val running: Boolean) {
    val scheduled: Boolean get() = !running && recording?.status == RecordingStatus.SCHEDULED
}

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

/** Hold OK on a channel card or in the timetable: the panel, rows as [liveMenuPages] has them. */
@Composable
internal fun MonoLiveOptionsMenu(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    nowMs: Long,
    isFavorite: Boolean,
    inRecent: Boolean,
    /** The list the channel was held in; null in a search. */
    list: LiveKey?,
    calls: LiveOptionsCalls,
) {
    val target = LiveOptionsTarget(liveVm, epgVm, channel, programme, nowMs, isFavorite)
    val onNow by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val formatTime = rememberSystemTimeFormatter()
    val record = rememberRecordState(target)
    val pages = liveMenuPages(
        LiveMenuFacts(
            time = target.time,
            hasProgramme = programme != null || channel.id in onNow,
            canReplay = programme != null && epgVm.canCatchup(channel, programme, nowMs),
            catchup = channel.catchup,
            recording = record.running || record.scheduled,
            inRecent = inRecent,
            canMove = list?.hasOwnOrder == true,
            inOwnCategory = list is LiveKey.Custom,
            inFavouriteRow = calls.onMoveCategory != null,
        ),
    )
    val gate: MenuChangeGate = koinInject()
    val actions = pages.all().associateWith { row ->
        liveAction(row, target, record, list, calls).let { it.copy(onClick = gate.guarding(row.changeKey, it.onClick)) }
    }
    MonoOptionsPanel(
        title = LocalChannelNames.current.of(channel).name,
        subtitle = programme?.let { "${isolated(it.title)} · ${formatTimeRange(formatTime(it.startMs), formatTime(it.stopMs))}" },
        pages = pages.withActions(actions),
        onDismiss = calls.onDismiss,
    )
}

/** The shared key of a row that changes the list ([MenuChangeGate.guarding]); null for every other row. */
internal val LiveMenuRow.changeKey: String?
    get() = when (this) {
        LiveMenuRow.RENAME -> "rename"
        LiveMenuRow.HIDE -> "hide"
        LiveMenuRow.REMOVE_RECENT -> "remove_history"
        LiveMenuRow.CHANGE_PLACE, LiveMenuRow.MOVE_CATEGORY -> "move"
        LiveMenuRow.MOVE_TO_CATEGORY -> "move_to_category"
        LiveMenuRow.REMOVE_FROM_CATEGORY -> "remove_from_category"
        else -> null
    }

@Composable
private fun liveAction(row: LiveMenuRow, target: LiveOptionsTarget, record: LiveRecordState, list: LiveKey?, calls: LiveOptionsCalls): PanelAction {
    fun closing(then: () -> Unit): () -> Unit = { calls.onDismiss(); then() }
    return when (row) {
        LiveMenuRow.WATCH -> action(row, R.string.content_epg_watch_channel, OwnTVIcon.PLAY, closing(calls.onWatchChannel))
        LiveMenuRow.WATCH_FROM_START ->
            action(row, R.string.content_epg_watch_start, OwnTVIcon.REWIND, closing { target.programme?.let(calls.onWatchFromStart) })
        LiveMenuRow.REMIND -> remindAction(target, calls.onDismiss)
        LiveMenuRow.DETAILS -> action(row, R.string.content_programme_details, OwnTVIcon.INFO, closing(calls.onOpenDaySheet))
        LiveMenuRow.FAVORITE -> favoriteAction(target, calls.onDismiss)
        LiveMenuRow.RECORD -> joinedRow(row, R.string.recording_record, OwnTVIcon.REC)
        LiveMenuRow.RECORD_NOW, LiveMenuRow.STOP_RECORDING -> recordAction(row, target, record, calls.onDismiss)
        LiveMenuRow.SCHEDULE -> action(row, R.string.recording_schedule, OwnTVIcon.CALENDAR, closing(calls.onOpenScheduleRecording))
        LiveMenuRow.CATCHUP_JUMP -> action(row, R.string.content_catchup_jump, OwnTVIcon.CATCHUP, closing(calls.onOpenCatchupJump))
        LiveMenuRow.FIX_GUIDE -> joinedRow(row, R.string.content_fix_guide, OwnTVIcon.EPG)
        LiveMenuRow.MATCH_GUIDE -> action(row, R.string.content_match_epg, OwnTVIcon.SPARKLE, closing(calls.onOpenMatchEpg))
        LiveMenuRow.TIME_OFFSET -> action(
            row, R.string.content_epg_time_offset, OwnTVIcon.CLOCK, closing(calls.onOpenOffsetEpg),
            value = target.epgVm.currentEpgShift(target.channel)?.let { liveEpgShiftLabel(it).westernDigits() }
                ?: stringResource(R.string.content_epg_offset_global_short),
        )
        LiveMenuRow.RENAME -> action(row, R.string.content_rename, OwnTVIcon.PENCIL, closing(calls.onOpenRename))
        LiveMenuRow.MOVE -> joinedRow(row, R.string.content_move, OwnTVIcon.MOVE)
        LiveMenuRow.CHANGE_PLACE -> action(row, R.string.content_reorder_channel, OwnTVIcon.MOVE, calls.onMove)
        LiveMenuRow.MOVE_TO_CATEGORY -> action(row, R.string.content_move_to_category, OwnTVIcon.FOLDER, closing(calls.onMoveToCategory))
        LiveMenuRow.REMOVE_FROM_CATEGORY -> action(
            row, R.string.content_remove_from_category, OwnTVIcon.CLOSE,
            closing { (list as? LiveKey.Custom)?.let { target.liveVm.removeFromCustomCategory(target.channel, it) } },
        )
        LiveMenuRow.MOVE_CATEGORY -> action(row, R.string.content_reorder_category, OwnTVIcon.LIST, { calls.onMoveCategory?.invoke() })
        LiveMenuRow.REMOVE_RECENT -> action(
            row, R.string.live_remove_recent, OwnTVIcon.HISTORY,
            onClick = { target.liveVm.removeFromHistory(target.channel.id); calls.onDismiss() },
        )
        LiveMenuRow.HIDE -> action(
            row, R.string.content_hide_channel, OwnTVIcon.EYE_OFF,
            onClick = { target.liveVm.hideChannel(target.channel); calls.onDismiss(); calls.onHidden() }, danger = true,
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

/** A row that opens the ones joined under it. */
@Composable
private fun joinedRow(row: LiveMenuRow, @StringRes label: Int, icon: OwnTVIcon) = action(row, label, icon, onClick = {})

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

@Composable
private fun rememberRecordState(target: LiveOptionsTarget): LiveRecordState {
    val channel = target.channel
    val rows by target.epgVm.recordingRows.collectAsStateWithLifecycle()
    val recordingChannels by target.liveVm.recordingChannelIds.collectAsStateWithLifecycle()
    val programme = target.programme?.takeIf { target.epgVm.canRecord(channel, it, target.nowMs) }
    val recording = remember(rows, channel.id, programme?.startMs) { programme?.let { target.epgVm.recordingFor(channel, it) } }
    val running = if (programme != null) recording?.status == RecordingStatus.RECORDING else channel.id in recordingChannels
    return LiveRecordState(programme, recording, running)
}

/** Records the held programme while it can be, else the channel from now on; or stops or cancels that. */
@Composable
private fun recordAction(row: LiveMenuRow, target: LiveOptionsTarget, record: LiveRecordState, onDismiss: () -> Unit): PanelAction {
    val channel = target.channel
    return PanelAction(
        key = row.name,
        label = stringResource(
            when {
                record.running -> R.string.recording_stop
                record.scheduled -> R.string.recording_cancel
                record.programme != null && target.time == LiveMenuTime.FUTURE -> R.string.recording_record_programme
                else -> R.string.recording_record_now
            },
        ),
        icon = if (record.running) OwnTVIcon.REC_STOP else OwnTVIcon.REC,
        onClick = {
            val programme = record.programme
            when {
                programme == null -> if (record.running) target.liveVm.stopRecordingOn(channel) else target.liveVm.recordNow(channel)
                record.recording == null -> target.epgVm.record(channel, programme)
                record.running -> target.epgVm.stopRecording(record.recording)
                else -> target.epgVm.cancelRecording(record.recording)
            }
            onDismiss()
        },
    )
}
