package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/** The sleep timer; the pill shows the minutes left while one is running. [programmeEndMs] is a live channel's. */
@Composable
internal fun sleepPill(programmeEndMs: () -> Long?): PanelPill {
    val timer = koinInject<SleepTimer>()
    val remaining by timer.remainingMs.collectAsStateWithLifecycle()
    val value = remaining?.let { minutesText(SleepTimer.minutesLeft(it)) } ?: stringResource(R.string.common_off)
    return PanelPill(
        PlayerPill.SLEEP, stringResource(R.string.player_sleep_timer), value, OwnTVIcon.BEDTIME,
        list = { close -> SleepList(timer, running = remaining != null, programmeEndMs, close) },
    )
}

@Composable
private fun SleepList(timer: SleepTimer, running: Boolean, programmeEndMs: () -> Long?, close: () -> Unit) {
    val first = remember { FocusRequester() }
    val endKind = remember { timer.itemEndKind() }
    val programmeEnd = remember { programmeEndMs()?.takeIf { it > System.currentTimeMillis() } }
    val screenOff = rememberScreenOffToggle()
    UpwardTrackPopover(stringResource(R.string.player_sleep_timer), first, onDismiss = close) {
        PopoverOptionRow(
            text = stringResource(R.string.common_off),
            checked = !running,
            onClick = { timer.cancel(); close() },
            modifier = Modifier.focusRequester(first),
        )
        SleepTimer.CHOICES_MINUTES.forEach { minutes ->
            PopoverOptionRow(minutesText(minutes), checked = false, onClick = { timer.start(minutes * 60_000L); close() })
        }
        programmeEnd?.let { end ->
            PopoverOptionRow(
                text = stringResource(R.string.player_sleep_timer_end_of_programme),
                checked = false,
                onClick = { timer.start(end - System.currentTimeMillis()); close() },
            )
        }
        endKind?.let { kind ->
            val res = if (kind == SleepTimer.EndKind.EPISODE) R.string.player_sleep_timer_end_of_episode else R.string.player_sleep_timer_end_of_movie
            PopoverOptionRow(stringResource(res), checked = false, onClick = { timer.startUntilItemEnd(); close() })
        }
        PopoverOptionRow(stringResource(R.string.player_sleep_timer_screen_off), checked = screenOff.allowed, onClick = screenOff.flip)
    }
}

@Composable
private fun minutesText(minutes: Int): String = stringResource(R.string.player_duration_minutes, minutes).westernDigits()
