package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.recording.RecordingSchedule
import tv.own.owntv.features.home.durationText
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoStepRow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoWindowButtons
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.shared.format.formatClockMinutes
import tv.own.owntv.ui.shared.format.westernDigits
import java.util.Calendar

private const val DAYS_AHEAD = 6
private const val DEFAULT_LENGTH_MIN = 60

/** Records a channel at a time picked by hand: the day, the start and the end, each stepped in its row. */
@Composable
internal fun ScheduleRecordingDialog(
    channelName: String,
    clashesFor: suspend (startMs: Long, stopMs: Long) -> List<RecordingEntity>,
    onSchedule: (startMs: Long, stopMs: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val nowMs = remember { System.currentTimeMillis() }
    val formatDay = rememberBestDateFormatter("EEEEdMMMM")
    val firstStart = remember { nextFiveMinutes(nowMs) }
    var day by remember { mutableIntStateOf(if (firstStart < instantOf(nowMs, 1, 0)) 0 else 1) }
    var startMin by remember { mutableIntStateOf(minuteOfDay(firstStart)) }
    var endMin by remember { mutableIntStateOf((startMin + DEFAULT_LENGTH_MIN) % MINUTES_PER_DAY) }
    val startMs = instantOf(nowMs, day, startMin)
    val stopMs = instantOf(nowMs, day, endMin)
    val window = RecordingSchedule.manualWindow(startMs, stopMs, nowMs)
    val clashes by produceState(emptyList<RecordingEntity>(), startMs, stopMs) { value = clashesFor(startMs, stopMs) }

    val dayFocus = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.recording_schedule).trimEnd('…'),
        onBack = onDismiss,
        icon = OwnTVIcon.REC,
        line = channelName,
        initialFocus = dayFocus,
    ) {
        MonoStepRow(
            icon = OwnTVIcon.CALENDAR,
            label = stringResource(R.string.window_day),
            value = formatDay(instantOf(nowMs, day, 0)).westernDigits(),
            onStep = { step, _ -> day = (day + step).coerceIn(0, DAYS_AHEAD) },
            modifier = Modifier.focusRequester(dayFocus),
        )
        MonoStepRow(
            icon = OwnTVIcon.PLAY_CIRCLE,
            label = stringResource(R.string.recording_schedule_start),
            value = formatClockMinutes(context, startMin),
            // The end goes along, so the length stays as it was.
            onStep = { step, repeats ->
                val length = lengthMinutes(startMin, endMin)
                startMin = steppedMinute(startMin, step, repeats)
                endMin = (startMin + length) % MINUTES_PER_DAY
            },
        )
        MonoStepRow(
            icon = OwnTVIcon.STOP_CIRCLE,
            label = stringResource(R.string.recording_schedule_end),
            value = formatClockMinutes(context, endMin),
            onStep = { step, repeats -> endMin = steppedMinute(endMin, step, repeats) },
        )
        ScheduleNote(past = window == null, clashes.firstOrNull(), startMin, endMin)
        MonoWindowButtons(
            listOf(
                MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
                MonoWindowButton(
                    stringResource(R.string.recording_record),
                    onClick = { if (window != null) onSchedule(startMs, stopMs) },
                    enabled = window != null,
                ),
            ),
        )
    }
}

/** What will happen with these times, or what is wrong with them. */
@Composable
private fun ScheduleNote(past: Boolean, clash: RecordingEntity?, startMin: Int, endMin: Int) {
    val length = durationText(lengthMinutes(startMin, endMin).toLong())
    when {
        past -> MonoPanelNote(stringResource(R.string.recording_schedule_past), error = true)
        clash != null -> MonoPanelNote(stringResource(R.string.recording_clash_with, clash.title), error = true)
        endMin <= startMin -> MonoPanelNote(stringResource(R.string.window_schedule_next_day, length))
        else -> MonoPanelNote(stringResource(R.string.window_schedule_length, length))
    }
}

private fun nextFiveMinutes(nowMs: Long): Long = Calendar.getInstance()
    .apply { timeInMillis = nowMs; add(Calendar.MINUTE, 5 - get(Calendar.MINUTE) % 5) }.timeInMillis

private fun minuteOfDay(ms: Long): Int = Calendar.getInstance()
    .apply { timeInMillis = ms }.let { it.get(Calendar.HOUR_OF_DAY) * 60 + it.get(Calendar.MINUTE) }

/** The instant [minuteOfDay] minutes into the day [dayOffset] days after today. */
private fun instantOf(nowMs: Long, dayOffset: Int, minuteOfDay: Int): Long = Calendar.getInstance().apply {
    timeInMillis = nowMs
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    add(Calendar.DAY_OF_YEAR, dayOffset)
    add(Calendar.MINUTE, minuteOfDay)
}.timeInMillis
