package tv.own.owntv.features.epg

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

/** What a programme can do right now, worked out by the screen; null actions are shown disabled. */
internal class GuideProgrammeActions(
    val reminderSet: Boolean,
    val onReminder: (() -> Unit)?,
    val onWatchChannel: () -> Unit,
    val onWatchFromStart: (() -> Unit)?,
    val recordLabel: String,
    val onRecord: (() -> Unit)?,
    val seriesActive: Boolean,
    val onSeries: (() -> Unit)?,
    val onRecordFromCatchup: (() -> Unit)?,
)

/**
 * What [p] on [ch] can do at [now], through the guide's view model: Remind me until it starts, Watch
 * from start once the archive has it, Record / Stop / Cancel by the recording already there, Record
 * every showing while it is still to come, Record from catch-up after it. The player's
 * programme page builds its buttons from this.
 */
@Composable
internal fun guideProgrammeActions(
    vm: EpgViewModel,
    ch: ChannelEntity,
    p: EpgProgrammeEntity,
    now: Long,
    onWatch: () -> Unit,
    onPlayFromStart: () -> Unit,
): GuideProgrammeActions {
    val recordingRows by vm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by vm.reminderRows.collectAsStateWithLifecycle()
    val recording = remember(recordingRows, ch.id, p.startMs) { vm.recordingFor(ch, p) }
    val seriesRule by androidx.compose.runtime.produceState<tv.own.owntv.core.database.entity.RecordingRuleEntity?>(null, ch.id, p.title, recordingRows) {
        value = vm.seriesRuleFor(ch, p)
    }
    val canCatchup = vm.canCatchup(ch, p, now)
    val upcoming = p.stopMs > now
    val status = recording?.status
    return GuideProgrammeActions(
        reminderSet = reminderRows.any { it.channelId == ch.id && it.startMs == p.startMs },
        onReminder = if (p.startMs > now) ({ vm.toggleReminder(ch, p) }) else null,
        onWatchChannel = onWatch,
        onWatchFromStart = if (canCatchup) onPlayFromStart else null,
        recordLabel = stringResource(
            when (status) {
                tv.own.owntv.core.model.RecordingStatus.RECORDING -> R.string.recording_stop
                tv.own.owntv.core.model.RecordingStatus.SCHEDULED -> R.string.recording_cancel
                else -> R.string.recording_record
            },
        ),
        onRecord = when (status) {
            tv.own.owntv.core.model.RecordingStatus.RECORDING -> ({ vm.stopRecording(recording) })
            tv.own.owntv.core.model.RecordingStatus.SCHEDULED -> ({ vm.cancelRecording(recording) })
            else -> if (upcoming) ({ vm.record(ch, p) }) else null
        },
        seriesActive = seriesRule != null,
        onSeries = if (upcoming) ({ seriesRule?.let { vm.stopSeries(it) } ?: vm.recordSeries(ch, p) }) else null,
        onRecordFromCatchup = if (!upcoming && canCatchup && recording == null) ({ vm.record(ch, p) }) else null,
    )
}
