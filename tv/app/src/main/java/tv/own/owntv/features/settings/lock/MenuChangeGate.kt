package tv.own.owntv.features.settings.lock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.GUARDED_MENU_ACTIONS
import tv.own.owntv.core.categorylock.MenuChangeGuard
import tv.own.owntv.core.categorylock.PinDoor
import tv.own.owntv.features.profiles.PinPrompt

/**
 * Runs a long-press change (hide, move, rename, lock a category, remove from History) at once, or —
 * with the Settings lock's long-press switch on — after the Settings PIN. [MenuChangeGateHost] draws
 * the prompt; one right PIN opens every change until the app is left or the profile changes.
 */
class MenuChangeGate internal constructor(
    private val pinToAsk: () -> MenuChangeGuard.Ask?,
    private val confirm: (MenuChangeGuard.Ask) -> Boolean,
) {
    constructor(guard: MenuChangeGuard) : this(guard::pinToAsk, guard::unlocked)

    class Pending(val ask: MenuChangeGuard.Ask, val action: () -> Unit)

    var pending by mutableStateOf<Pending?>(null)
        private set

    fun run(action: () -> Unit) {
        val ask = pinToAsk() ?: return action()
        pending = Pending(ask, action)
    }

    /** What a menu's row [key] runs: [action], through [run] when it is one of [GUARDED_MENU_ACTIONS]. */
    fun guarding(key: String?, action: () -> Unit): () -> Unit =
        if (key in GUARDED_MENU_ACTIONS) ({ run(action) }) else action

    fun unlocked() {
        val done = pending ?: return
        pending = null
        if (confirm(done.ask)) done.action()
    }

    fun dismiss() {
        pending = null
    }
}

/** The Settings PIN prompt for a guarded long-press change. Placed once, over the whole app. */
@Composable
fun MenuChangeGateHost() {
    val gate: MenuChangeGate = koinInject()
    val waiting = gate.pending ?: return
    PinPrompt(
        pin = waiting.ask.pin,
        door = PinDoor.SETTINGS,
        line = stringResource(R.string.settings_line_settings_lock_menus),
        onUnlock = gate::unlocked,
        onDismiss = gate::dismiss,
    )
}
