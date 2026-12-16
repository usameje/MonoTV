package tv.own.owntv.debug.mono

import android.content.Context
import androidx.compose.runtime.Composable

/** The top-tab shell is a preview for debug builds, so a release always shows the dock. */
object MonoNavSwitch {
    fun isOn(@Suppress("UNUSED_PARAMETER") context: Context): Boolean = false
}

@Composable
fun DebugNavigationRow() = Unit
