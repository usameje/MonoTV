package tv.own.owntv.features.settings.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PinDoor
import tv.own.owntv.features.profiles.PinPrompt
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoPinPanel
import tv.own.owntv.ui.theme.mpx

/** Where Settings › App › Settings lock's popup is. */
internal sealed interface LockStep {
    /** The lock is on: Change PIN, Turn off. */
    data object Choose : LockStep
    /** The current Settings PIN, before [then]. */
    data class Check(val then: LockStep) : LockStep
    data object TurnOff : LockStep
    data object NewPin : LockStep
    data class Confirm(val first: String, val mismatch: Boolean = false) : LockStep
}

/** The Settings lock's popup state. */
@Stable
internal class SettingsLockState {
    internal var step by mutableStateOf<LockStep?>(null)
    val open: Boolean get() = step != null

    fun start(on: Boolean) {
        step = if (on) LockStep.Choose else LockStep.NewPin
    }
}

@Composable
internal fun rememberSettingsLockState(): SettingsLockState = remember { SettingsLockState() }

/**
 * The popups behind the row. Off: a new PIN, twice, turns it on. On: Change PIN or Turn off, each
 * asking the current Settings PIN first — wrong entries count only on the Settings door.
 */
@Composable
internal fun SettingsLockDialogHost(state: SettingsLockState, vm: SettingsPinViewModel) {
    val step = state.step ?: return
    val lock by vm.lock.collectAsStateWithLifecycle()
    val close = { state.step = null }
    when (step) {
        LockStep.Choose -> tv.own.owntv.ui.stage.StagePopup(
            onDismiss = close,
            icon = OwnTVIcon.LOCK,
            title = stringResource(R.string.settings_lock),
            body = stringResource(R.string.settings_lock_description),
            width = 760.mpx,
            buttons = {
                tv.own.owntv.ui.stage.StageButton(stringResource(R.string.common_cancel), onClick = close, height = 56.mpx, textSize = 19)
                tv.own.owntv.ui.stage.StageButton(
                    stringResource(R.string.settings_lock_turn_off),
                    onClick = { state.step = LockStep.Check(LockStep.TurnOff) },
                    height = 56.mpx, textSize = 19,
                )
                tv.own.owntv.ui.stage.StageButton(
                    stringResource(R.string.settings_lock_change_pin),
                    onClick = { state.step = LockStep.Check(LockStep.NewPin) },
                    height = 56.mpx, textSize = 19, tinted = true,
                )
            },
        )
        is LockStep.Check -> {
            val pin = lock.pin
            if (pin == null) {
                LaunchedEffect(Unit) { close() }
            } else {
                PinPrompt(
                    pin = pin,
                    door = PinDoor.SETTINGS,
                    line = stringResource(R.string.content_pin_unlocks, stringResource(R.string.settings_lock)),
                    onUnlock = {
                        if (step.then == LockStep.TurnOff) {
                            vm.setPin(null)
                            close()
                        } else {
                            state.step = step.then
                        }
                    },
                    onDismiss = close,
                )
            }
        }
        LockStep.TurnOff -> LaunchedEffect(Unit) { close() }
        LockStep.NewPin -> MonoPinPanel(
            title = stringResource(R.string.settings_customize_new_pin),
            line = stringResource(R.string.profiles_pin_digits),
            onSubmit = { entered -> state.step = LockStep.Confirm(entered) },
            onDismiss = close,
        )
        is LockStep.Confirm -> MonoPinPanel(
            title = stringResource(R.string.settings_customize_confirm_pin),
            line = stringResource(R.string.profiles_pin_digits),
            error = if (step.mismatch) stringResource(R.string.settings_customize_pin_mismatch) else null,
            onSubmit = { entered ->
                if (entered == step.first) {
                    vm.setPin(entered)
                    close()
                } else {
                    state.step = step.copy(mismatch = true)
                }
            },
            onDismiss = close,
        )
    }
}
