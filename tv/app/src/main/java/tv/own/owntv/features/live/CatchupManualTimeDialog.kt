package tv.own.owntv.features.live

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.live.CatchupJumps
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoStepRow
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoWindowButtons
import tv.own.owntv.ui.components.twoDigits
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.shared.format.formatClockHour
import tv.own.owntv.ui.shared.format.westernDigits
import java.util.TimeZone

/** A held arrow steps the minutes faster after this many key repeats. */
private const val FAST_AFTER = 8
private const val FAST_MINUTES = 5

/** One exact point in a channel's archive: the day, the hour and the minute, each stepped in its row. */
@Composable
internal fun CatchupManualTimeDialog(
    windowSec: Int,
    onPick: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    val nowMs = remember { System.currentTimeMillis() }
    val zone = remember { TimeZone.getDefault() }
    val formatDay = rememberBestDateFormatter("EEEEdMMMM")
    var point by remember {
        val hourAgo = CatchupJumps.pointAt(CatchupJumps.instantFor(3600, nowMs), nowMs, zone)
        mutableStateOf(CatchupJumps.clampToArchive(hourAgo, nowMs, zone, windowSec))
    }
    val maxDaysAgo = remember(windowSec) { CatchupJumps.selectableDays(windowSec) - 1 }

    fun nudge(deltaDays: Int = 0, deltaHours: Int = 0, deltaMinutes: Int = 0) {
        val p = point
        val next = CatchupJumps.Point(
            daysAgo = (p.daysAgo + deltaDays).coerceIn(0, maxDaysAgo),
            hour = ((p.hour + deltaHours) + 24) % 24,
            minute = ((p.minute + deltaMinutes) + 60) % 60,
        )
        point = CatchupJumps.clampToArchive(next, nowMs, zone, windowSec)
    }

    val dayFocus = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.content_catchup_jump_exact).trimEnd('…'),
        onBack = onDismiss,
        icon = OwnTVIcon.CLOCK,
        line = stringResource(R.string.window_time_line),
        initialFocus = dayFocus,
    ) {
        MonoStepRow(
            icon = OwnTVIcon.CALENDAR,
            label = stringResource(R.string.window_day),
            value = formatDay(CatchupJumps.instantOf(point, nowMs, zone)).westernDigits(),
            onStep = { step, _ -> nudge(deltaDays = -step) },
            modifier = Modifier.focusRequester(dayFocus),
        )
        MonoStepRow(
            icon = OwnTVIcon.CLOCK,
            label = stringResource(R.string.window_hour),
            value = formatClockHour(LocalContext.current, point.hour),
            onStep = { step, _ -> nudge(deltaHours = step) },
        )
        MonoStepRow(
            icon = OwnTVIcon.CLOCK,
            label = stringResource(R.string.window_minute),
            value = twoDigits(point.minute),
            onStep = { step, repeats -> nudge(deltaMinutes = if (repeats < FAST_AFTER) step else step * FAST_MINUTES) },
        )
        MonoWindowButtons(
            listOf(
                MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
                MonoWindowButton(stringResource(R.string.content_play), { onPick(CatchupJumps.offsetSecOf(point, nowMs, zone)) }, icon = OwnTVIcon.PLAY),
            ),
        )
    }
}
