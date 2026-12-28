package tv.own.owntv.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.shared.format.westernDigits

internal val PLAYBACK_SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0)

/** The normal speed is named, so the way back is easy to find. */
@Composable
internal fun speedLabel(speed: Double): String =
    (if (speed == 1.0) stringResource(R.string.player_speed_normal) else stringResource(R.string.player_speed, localizedDecimal(speed)))
        .westernDigits()

internal fun sameSpeed(a: Double, b: Double): Boolean = abs(a - b) < 0.01

@Composable
internal fun MonoSpeedPanel(current: Double, onSelect: (Double) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val selectedIdx = PLAYBACK_SPEEDS.indexOfFirst { sameSpeed(it, current) }.coerceAtLeast(0)
    MonoSidePanelHost(title = stringResource(R.string.settings_playback_speed), onBack = onBack, initialFocus = focus) {
        PLAYBACK_SPEEDS.forEachIndexed { idx, s ->
            MonoSidePanelItem(
                text = speedLabel(s),
                checked = sameSpeed(s, current),
                modifier = if (idx == selectedIdx) Modifier.focusRequester(focus) else Modifier,
                onClick = { onSelect(s) },
            )
        }
    }
}

@Composable
internal fun MonoVolumePanel(player: PlaybackEngine, onBack: () -> Unit) {
    val volume by player.volume.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(R.string.player_volume), onBack = onBack, initialFocus = focus) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_volume),
            icon = volumeIcon(volume),
            value = stringResource(R.string.player_percent, volume).westernDigits(),
            modifier = Modifier.focusRequester(focus).onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { if (volume > 0) player.adjustVolumeByUser(-5); true }
                    Key.DirectionRight -> { if (volume < 150) player.adjustVolumeByUser(5); true }
                    else -> false
                }
            },
            onClick = { player.toggleMute() },
        )
        MonoSidePanelItem(
            text = stringResource(if (volume == 0) R.string.player_unmute else R.string.player_mute),
            icon = if (volume == 0) OwnTVIcon.VOLUME_HIGH else OwnTVIcon.VOLUME_MUTE,
            onClick = { player.toggleMute() },
        )
    }
}

@Composable
internal fun MonoSleepTimerPanel(timer: SleepTimer, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val remaining by timer.remainingMs.collectAsStateWithLifecycle()
    val title = remaining?.let {
        stringResource(R.string.player_sleep_timer_remaining, stringResource(R.string.player_duration_minutes, SleepTimer.minutesLeft(it))).westernDigits()
    } ?: stringResource(R.string.player_sleep_timer)
    val running = remember { remaining != null }
    val endKind = remember { timer.itemEndKind() }
    MonoSidePanelHost(title = title, onBack = onBack, initialFocus = focus) {
        if (running) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_off),
                modifier = Modifier.focusRequester(focus),
                onClick = { timer.cancel(); onBack() },
            )
        }
        SleepTimer.CHOICES_MINUTES.forEachIndexed { idx, minutes ->
            MonoSidePanelItem(
                text = stringResource(R.string.player_duration_minutes, minutes).westernDigits(),
                modifier = if (!running && idx == 0) Modifier.focusRequester(focus) else Modifier,
                onClick = { timer.start(minutes * 60_000L); onBack() },
            )
        }
        endKind?.let { kind ->
            val res = if (kind == SleepTimer.EndKind.EPISODE) R.string.player_sleep_timer_end_of_episode else R.string.player_sleep_timer_end_of_movie
            MonoSidePanelItem(text = stringResource(res), onClick = { timer.startUntilItemEnd(); onBack() })
        }
        MonoScreenOffRow()
    }
}

@Composable
private fun MonoScreenOffRow(screenOff: ScreenOff = koinInject()) {
    val toggle = rememberScreenOffToggle(screenOff)
    MonoSidePanelItem(
        text = stringResource(R.string.player_sleep_timer_screen_off),
        checked = toggle.allowed,
        onClick = toggle.flip,
    )
}

/** Whether the TV may turn its screen off when the timer ends; [flip] asks for the permission or gives it back. */
internal class ScreenOffToggle(val allowed: Boolean, val flip: () -> Unit)

@Composable
internal fun rememberScreenOffToggle(screenOff: ScreenOff = koinInject()): ScreenOffToggle {
    val toast = rememberInAppToast()
    val unavailable = stringResource(R.string.player_sleep_timer_screen_off_unavailable)
    var allowed by remember { mutableStateOf(screenOff.isAllowed()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { allowed = screenOff.isAllowed() }
    return ScreenOffToggle(allowed) {
        if (allowed) {
            screenOff.revoke()
            allowed = false
        } else {
            runCatching { tv.own.owntv.features.pip.startAsHandOff(screenOff.requestIntent()) { ask.launch(it) } }
                .onFailure { toast.show(unavailable, kind = ToastKind.ERROR) }
        }
    }
}

/** The music player's own panels; a film or a channel has none of them. */
internal enum class AudioDialog { NONE, MORE, SPEED, VOLUME, SLEEP_TIMER }

@Composable
internal fun AudioMorePanel(speed: Double, volume: Int, onOpen: (AudioDialog) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(R.string.browse_more_options), onBack = onBack, initialFocus = focus) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_speed),
            icon = OwnTVIcon.CLOCK,
            value = formatSpeed(speed).westernDigits(),
            opens = true,
            modifier = Modifier.focusRequester(focus),
            onClick = { onOpen(AudioDialog.SPEED) },
        )
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_volume),
            icon = volumeIcon(volume),
            value = stringResource(R.string.player_percent, volume).westernDigits(),
            opens = true,
            onClick = { onOpen(AudioDialog.VOLUME) },
        )
        MonoSidePanelItem(
            text = stringResource(R.string.player_sleep_timer),
            icon = OwnTVIcon.BEDTIME,
            opens = true,
            onClick = { onOpen(AudioDialog.SLEEP_TIMER) },
        )
    }
}
