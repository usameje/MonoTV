package tv.own.owntv.features.live

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.RecordingEntity
import tv.own.owntv.core.recording.RecordingSchedule
import tv.own.owntv.ui.components.TimeWheel
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.twoDigits
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.util.Calendar

private const val DAYS_AHEAD = 6
private const val MINUTES_PER_DAY = 24 * 60

/** "Schedule recording…" dialog built on near-opaque [MonoPopupDialog] and Mono [TimeWheel]s. */
@Composable
internal fun ScheduleRecordingDialog(
    channelName: String,
    clashesFor: suspend (startMs: Long, stopMs: Long) -> List<RecordingEntity>,
    onSchedule: (startMs: Long, stopMs: Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val nowMs = remember { System.currentTimeMillis() }
    val formatDay = rememberBestDateFormatter("EEEMMMd")
    val firstStart = remember {
        Calendar.getInstance().apply { timeInMillis = nowMs; add(Calendar.MINUTE, 5 - get(Calendar.MINUTE) % 5) }
    }
    var day by remember {
        mutableIntStateOf(
            if (firstStart.get(Calendar.DAY_OF_YEAR) == Calendar.getInstance().apply { timeInMillis = nowMs }.get(Calendar.DAY_OF_YEAR)) 0 else 1,
        )
    }
    var startMin by remember { mutableIntStateOf(firstStart.get(Calendar.HOUR_OF_DAY) * 60 + firstStart.get(Calendar.MINUTE)) }
    var endMin by remember { mutableIntStateOf((startMin + 60) % MINUTES_PER_DAY) }

    fun instantOf(dayOffset: Int, minuteOfDay: Int): Long = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        add(Calendar.DAY_OF_YEAR, dayOffset)
        add(Calendar.MINUTE, minuteOfDay)
    }.timeInMillis

    val startMs = instantOf(day, startMin)
    val stopMs = instantOf(day, endMin)
    val window = RecordingSchedule.manualWindow(startMs, stopMs, nowMs)
    val clashes by produceState(emptyList<RecordingEntity>(), startMs, stopMs) { value = clashesFor(startMs, stopMs) }
    fun nudgeStart(delta: Int) { startMin = Math.floorMod(startMin + delta, MINUTES_PER_DAY) }
    fun nudgeEnd(delta: Int) { endMin = Math.floorMod(endMin + delta, MINUTES_PER_DAY) }

    val dayFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { dayFocus.requestFocus() } }
    MonoPopupDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.recording_schedule),
        body = channelName,
        width = 680.dp,
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss)
            PillButton(
                text = stringResource(R.string.recording_record),
                onClick = { if (window != null) onSchedule(startMs, stopMs) },
                primary = true,
                enabled = window != null,
            )
        },
    ) {
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        MonoText(
            text = stringResource(R.string.recording_schedule_hint),
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(bottom = spacing.md),
        )
        Row(
            Modifier.fillMaxWidth().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
            verticalAlignment = Alignment.Bottom,
        ) {
            TimeWheel(
                value = formatDay(instantOf(day, 0)).westernDigits(),
                onUp = { day = (day - 1).coerceAtLeast(0) },
                onDown = { day = (day + 1).coerceAtMost(DAYS_AHEAD) },
                modifier = Modifier.weight(2.4f).focusRequester(dayFocus),
            )
            ClockGroup(stringResource(R.string.recording_schedule_start), startMin, ::nudgeStart, Modifier.weight(2f))
            ClockGroup(stringResource(R.string.recording_schedule_end), endMin, ::nudgeEnd, Modifier.weight(2f))
        }
        val nextDay = endMin <= startMin
        val note = when {
            window == null -> stringResource(R.string.recording_schedule_past)
            clashes.isNotEmpty() -> stringResource(R.string.recording_clash_with, clashes.first().title)
            else -> null
        }
        Row(Modifier.fillMaxWidth().padding(top = spacing.sm), horizontalArrangement = Arrangement.SpaceBetween) {
            MonoText(
                text = note.orEmpty(),
                style = MonoThemeTokens.typography.meta,
                color = colors.error,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            if (nextDay) {
                MonoText(
                    text = stringResource(R.string.recording_schedule_next_day),
                    style = MonoThemeTokens.typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ClockGroup(label: String, minuteOfDay: Int, nudge: (Int) -> Unit, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Column(modifier) {
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(bottom = spacing.xs),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            TimeWheel(value = twoDigits(minuteOfDay / 60), onUp = { nudge(60) }, onDown = { nudge(-60) }, modifier = Modifier.weight(1f))
            MonoText(":", style = MonoThemeTokens.typography.title, color = colors.onSurfaceMuted)
            TimeWheel(
                value = twoDigits(minuteOfDay % 60),
                onUp = { nudge(if (minuteOfDay % 60 == 59) -59 else 1) },
                onDown = { nudge(if (minuteOfDay % 60 == 0) 59 else -1) },
                modifier = Modifier.weight(1f),
            )
        }
    }
}
