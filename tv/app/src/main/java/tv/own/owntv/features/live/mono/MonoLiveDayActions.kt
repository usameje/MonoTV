package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.format.westernDigits

/** The one thing OK does on a programme of the day sheet. */
internal enum class DayOkAction { WATCH, REPLAY, ASK, TOGGLE_REMINDER }

/** A programme still to come that can be recorded asks which of the two is meant; it never does both. */
internal fun dayOkAction(startMs: Long, stopMs: Long, nowMs: Long, canReplay: Boolean, canRecord: Boolean): DayOkAction = when {
    startMs > nowMs -> if (canRecord) DayOkAction.ASK else DayOkAction.TOGGLE_REMINDER
    stopMs <= nowMs && canReplay -> DayOkAction.REPLAY
    else -> DayOkAction.WATCH
}

/** Remind me or Record, for a programme still to come; [toast] says what happened. */
internal class DayActions(
    private val toggle: (EpgProgrammeEntity) -> Unit,
    private val schedule: (EpgProgrammeEntity) -> Unit,
) {
    fun toggleReminder(programme: EpgProgrammeEntity) = toggle(programme)
    fun record(programme: EpgProgrammeEntity) = schedule(programme)
}

@Composable
internal fun rememberDayActions(epgVm: EpgViewModel, channel: ChannelEntity, toast: InAppToastState): DayActions {
    val resources = LocalResources.current
    val formatDay = rememberBestDateFormatter("EEEMMMd")
    val formatTime = rememberSystemTimeFormatter()
    return DayActions(
        toggle = { p ->
            epgVm.toggleReminder(channel, p) { added ->
                toast.show(resources.getString(if (added) R.string.content_reminder_set else R.string.content_reminder_removed), kind = ToastKind.SUCCESS)
            }
        },
        schedule = { p ->
            epgVm.record(channel, p) { startMs ->
                val at = (formatDay(startMs) + " " + formatTime(startMs)).westernDigits()
                toast.show(resources.getString(R.string.recording_scheduled_for, at), kind = ToastKind.SUCCESS)
            }
        },
    )
}

/** Asks what OK on [programme] means. Back changes nothing. */
@Composable
internal fun DayProgrammePanel(
    epgVm: EpgViewModel,
    channel: ChannelEntity,
    programme: EpgProgrammeEntity,
    actions: DayActions,
    onDismiss: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val reminders by epgVm.reminderRows.collectAsStateWithLifecycle()
    val recordings by epgVm.recordingRows.collectAsStateWithLifecycle()
    val reminded = reminders.any { it.channelId == channel.id && it.startMs == programme.startMs }
    val scheduled = remember(recordings, channel.id, programme.startMs) { epgVm.recordingFor(channel, programme) } != null
    MonoSidePanelHost(title = programme.title, titleMaxLines = 2, onBack = onDismiss, initialFocus = first) {
        MonoSidePanelItem(
            text = stringResource(if (reminded) R.string.content_reminder_remove else R.string.content_remind_me),
            icon = OwnTVIcon.BELL,
            onClick = { onDismiss(); actions.toggleReminder(programme) },
            modifier = Modifier.focusRequester(first),
        )
        MonoSidePanelItem(
            text = stringResource(R.string.recording_record),
            icon = OwnTVIcon.REC,
            checked = scheduled,
            onClick = { onDismiss(); actions.record(programme) },
        )
    }
}
