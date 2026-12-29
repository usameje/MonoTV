package tv.own.owntv.features.shell.components

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import tv.own.owntv.features.autostart.AutoStart
import tv.own.owntv.features.autostart.AutoStartOptions
import tv.own.owntv.features.autostart.AutoStartStore

/** Settings › App › Auto start on boot and on wake-up: both switches, and whether they can work yet. */
@Stable
internal class AutoStartSettingsState(private val context: Context) {

    var options by mutableStateOf(AutoStartStore(context).read())
        private set

    var canStartFromBackground by mutableStateOf(AutoStart.canStartFromBackground(context))
        private set

    val wakeOffered: Boolean = AutoStart.isTelevision(context)

    fun toggleBoot() = change(options.copy(onBoot = !options.onBoot))

    fun toggleWake() = change(options.copy(onWake = !options.onWake))

    /** Back from Android's permission screen: a new grant starts the wake listener, a revoked one stops it. */
    fun refresh() {
        canStartFromBackground = AutoStart.canStartFromBackground(context)
        AutoStart.syncWakeListener(context, options, canStartFromBackground)
    }

    private fun change(after: AutoStartOptions) {
        val before = options
        options = after
        AutoStart.update(context, before, after)
    }
}

/** One state for the page and its search, so a switch flipped in search shows on the row. */
@Composable
internal fun rememberAutoStartSettingsState(): AutoStartSettingsState {
    val context = LocalContext.current
    val state = remember(context) { AutoStartSettingsState(context) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { state.refresh() }
    return state
}
