package tv.own.owntv.mobile.ui.player

import android.content.Context
import android.content.pm.ActivityInfo
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.OrientationEventListener
import androidx.activity.compose.LocalActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext

/**
 * Which way the screen faces.
 *
 * With the phone's auto-rotate on, every screen follows the phone. With it off the app holds the
 * device's natural orientation itself — upright on a phone, sideways on a tablet — instead of leaving
 * it to the phone's lock: the system's floating rotate button moves that lock, so one tap sideways in
 * the player used to leave every later screen and every later video sideways too. The hold is fixed
 * rather than a "user" one, because auto-rotate off means the screen does not follow the sensor,
 * upside-down flips included.
 */
internal object ScreenOrientation {

    /** The smallest width from which a device counts as a tablet, whichever way it is held. */
    private const val TABLET_MIN_WIDTH_DP = 600

    fun autoRotateOn(context: Context): Boolean =
        Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1

    /** The device's own shape, not the window's: a phone held sideways is still a phone. */
    fun naturalIsLandscape(context: Context): Boolean =
        context.resources.configuration.smallestScreenWidthDp >= TABLET_MIN_WIDTH_DP

    private fun natural(context: Context): Int =
        if (naturalIsLandscape(context)) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_PORTRAIT

    /** Every screen but the player. */
    fun browse(context: Context): Int =
        if (autoRotateOn(context)) ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED else natural(context)

    /**
     * The player with auto-rotate off: the natural orientation, or the other one once the viewer turned
     * it. Turned, it follows the sensor within that orientation, so the picture lands on whichever side
     * the phone is actually held.
     */
    fun player(context: Context, turned: Boolean): Int = when {
        !turned -> natural(context)
        naturalIsLandscape(context) -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_PORTRAIT
        else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
    }
}

/** The auto-rotate switch, read again the moment it changes — from the quick settings too. */
@Composable
internal fun rememberAutoRotateOn(): State<Boolean> {
    val context = LocalContext.current
    val on = remember { mutableStateOf(ScreenOrientation.autoRotateOn(context)) }
    DisposableEffect(context) {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                on.value = ScreenOrientation.autoRotateOn(context)
            }
        }
        context.contentResolver.registerContentObserver(
            Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, observer,
        )
        on.value = ScreenOrientation.autoRotateOn(context)
        onDispose { context.contentResolver.unregisterContentObserver(observer) }
    }
    return on
}

/**
 * Whether the phone is physically held turned from its natural orientation (sideways on a phone):
 * null until the sensor has said, and while [enabled] is false. Between the two bands the last answer
 * stays, so a phone tilted near 45° does not flicker; lying flat the sensor has no answer and nothing
 * changes.
 */
@Composable
internal fun rememberHeldTurned(enabled: Boolean): State<Boolean?> {
    val context = LocalContext.current
    val held = remember { mutableStateOf<Boolean?>(null) }
    DisposableEffect(context, enabled) {
        held.value = null
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(degrees: Int) {
                if (degrees == ORIENTATION_UNKNOWN) return
                // Degrees from the natural orientation; upside down counts as upright, either side as turned.
                val fromUpright = degrees % 180
                when {
                    fromUpright in 60..120 -> held.value = true
                    fromUpright <= 30 || fromUpright >= 150 -> held.value = false
                }
            }
        }
        if (enabled && listener.canDetectOrientation()) listener.enable()
        onDispose { listener.disable() }
    }
    return held
}

/** The browse screens' orientation, applied whenever the player is not on screen (it holds its own). */
@Composable
internal fun BrowseOrientation(playerOnScreen: Boolean) {
    val activity = LocalActivity.current ?: return
    val autoRotate by rememberAutoRotateOn()
    LaunchedEffect(autoRotate, playerOnScreen) {
        if (!playerOnScreen) activity.requestedOrientation = ScreenOrientation.browse(activity)
    }
}
