package tv.own.owntv.debug.mono

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalContext
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.ui.components.OwnTVIcon

private const val PREFS = "mono_nav"
private const val KEY_ON = "preview"

/** Whether the top-tab shell is shown in place of the dock. Debug builds only; kept on this device. */
object MonoNavSwitch {
    private var state: MutableState<Boolean>? = null

    private fun state(context: Context): MutableState<Boolean> = state
        ?: mutableStateOf(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY_ON, false))
            .also { state = it }

    /** Observable: what reads it in composition follows [set]. */
    fun isOn(context: Context): Boolean = state(context).value

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY_ON, on).apply()
        state(context).value = on
    }
}

/** Developer › New navigation (preview). */
@Composable
fun DebugNavigationRow() {
    val context = LocalContext.current
    val on = MonoNavSwitch.isOn(context)
    StageSettingRow(
        icon = OwnTVIcon.GEAR,
        title = "New navigation (preview)",
        desc = "The top tab bar in place of the side rail, over the same screens.",
        value = SettingValue.Switch(on),
        onClick = { MonoNavSwitch.set(context, !on) },
    )
}
