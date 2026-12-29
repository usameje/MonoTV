package tv.own.owntv.features.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.FOLLOW_GLOBAL_LATENCY_SECS
import tv.own.owntv.core.database.entity.FOLLOW_GLOBAL_PREROLL
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.settings.LiveLatency
import tv.own.owntv.core.settings.SettingsRepository.CatchupTimezone
import tv.own.owntv.features.settings.page.SettingsChoice
import tv.own.owntv.features.settings.page.SettingsChoiceRows
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import java.util.Locale

/** A playlist's own clock for catch-up. No [mode] leaves it to the app. */
internal data class CatchupClock(val mode: String?, val offsetMin: Int?)

/** What the user can set for one playlist when its channels stutter or its catch-up is at the wrong time. */
internal data class SourceProblems(val stutters: Boolean, val clock: CatchupClock)

/**
 * A playlist stutters when anything about its buffer was set: also the values that older versions had a row for,
 * so that switching the toggle off clears all of them.
 */
internal fun SourceEntity.problems() = SourceProblems(
    stutters = liveLatencyMode != null || livePrerollSecs != FOLLOW_GLOBAL_PREROLL || liveTuneTimeoutSecs != null,
    clock = CatchupClock(catchupTimezone, catchupOffsetMin.takeIf { catchupTimezone == CatchupTimezone.MANUAL.name }),
)

internal fun SettingsViewModel.setStutters(source: SourceEntity, on: Boolean) {
    setSourceLiveLatency(source.id, if (on) LiveLatency.STABLE.name else null, FOLLOW_GLOBAL_LATENCY_SECS)
    setSourcePreroll(source.id, FOLLOW_GLOBAL_PREROLL)
    setSourceTuneTimeout(source.id, null)
}

/** The two repairs of one playlist: a larger buffer, and another clock for catch-up. */
@Composable
internal fun SourceProblemsPanel(
    name: String,
    problems: SourceProblems,
    offsets: List<Int>,
    onStutters: (Boolean) -> Unit,
    onClock: (CatchupClock) -> Unit,
    onClose: () -> Unit,
) {
    var clockOpen by rememberSaveable { mutableStateOf(false) }
    var fromClock by rememberSaveable { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    val clockTitle = stringResource(R.string.settings_page_catchup_wrong)
    MonoSidePanelHost(
        title = if (clockOpen) clockTitle else stringResource(R.string.settings_page_source_fix),
        onBack = { if (clockOpen) clockOpen = false else onClose() },
        icon = if (clockOpen) OwnTVIcon.CLOCK else OwnTVIcon.GEAR,
        line = if (clockOpen) stringResource(R.string.settings_catchup_timezone_description) else name,
        initialFocus = first,
        focusKey = clockOpen,
    ) {
        if (clockOpen) {
            SettingsChoiceRows(clockChoices(offsets), problems.clock, first) {
                onClock(it)
                clockOpen = false
            }
        } else {
            MonoSwitchRow(
                text = stringResource(R.string.settings_page_stutters),
                subtitle = stringResource(R.string.settings_page_stutters_help),
                on = problems.stutters,
                onToggle = { onStutters(!problems.stutters) },
                modifier = if (fromClock) Modifier else Modifier.focusRequester(first),
            )
            MonoSidePanelItem(
                text = clockTitle,
                subtitle = problems.clock.label(),
                onClick = { fromClock = true; clockOpen = true },
                wrapText = true,
                modifier = if (fromClock) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

@Composable
private fun clockChoices(offsets: List<Int>): List<SettingsChoice<CatchupClock>> =
    (listOf(CatchupClock(null, null), CatchupClock(CatchupTimezone.DEVICE.name, null)) +
        offsets.map { CatchupClock(CatchupTimezone.MANUAL.name, it) })
        .map { SettingsChoice(it, it.label()) }

@Composable
private fun CatchupClock.label(): String = when (mode) {
    null -> stringResource(R.string.settings_catchup_timezone_automatic)
    CatchupTimezone.MANUAL.name -> utcOffsetLabel(offsetMin ?: 0)
    else -> stringResource(R.string.settings_catchup_timezone_device)
}

/** "UTC", "UTC+05:00", "UTC-03:30". */
internal fun utcOffsetLabel(minutes: Int): String {
    if (minutes == 0) return "UTC"
    val size = kotlin.math.abs(minutes)
    return "UTC%s%02d:%02d".format(Locale.ROOT, if (minutes < 0) "-" else "+", size / 60, size % 60)
}
