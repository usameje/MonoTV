package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.key.key
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoStepRow
import tv.own.owntv.R
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.ui.shared.format.westernDigits

/**
 * A day count, chosen with left and right.
 *
 * One focusable value that steps by a day; the remote's own key repeat handles holding. The range
 * clamps rather than wraps, so a held key settles on an end instead of jumping from the top back to
 * the bottom.
 *
 * Shared, because three settings ask the same question in different words — the playlist refresh
 * interval, the EPG refresh interval, and how many days of guide to keep — and they were about to be
 * three copies of the same stepper.
 */
@Composable
internal fun DayStepperDialog(
    title: String,
    hint: String,
    initialDays: Int,
    minDays: Int,
    maxDays: Int,
    label: @Composable (Int) -> String,
    onConfirm: (Int) -> Unit,
    onDismiss: () -> Unit,
) {
    var days by remember { mutableIntStateOf(initialDays.coerceIn(minDays, maxDays)) }
    // ◀ ▶ step a day (the remote's key repeat handles holding); OK keeps it, Back leaves it as it was.
    val stepper: @Composable () -> Unit = {
        tv.own.owntv.features.settings.PanelStepper(
            value = label(days),
            onStep = { d -> days = (days + d).coerceIn(minDays, maxDays) },
            onReset = null,
            onDone = { onConfirm(days) },
            confirm = true,
        )
    }
    // On a page that has a panel of its own it opens there; everywhere else in the side panel.
    if (tv.own.owntv.features.settings.panelEditor(onDismiss) { stepper() }) return
    val first = remember { FocusRequester() }
    MonoActionPanel(
        icon = OwnTVIcon.CALENDAR,
        title = title,
        line = hint,
        onDismiss = onDismiss,
        first = first,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
            MonoWindowButton(stringResource(R.string.common_ok), { onConfirm(days) }),
        ),
    ) {
        MonoStepRow(
            OwnTVIcon.CALENDAR, title, label(days).westernDigits(),
            onStep = { direction, _ -> days = (days + direction).coerceIn(minDays, maxDays) },
            modifier = Modifier.focusRequester(first),
            onClick = { onConfirm(days) },
        )
    }
}
