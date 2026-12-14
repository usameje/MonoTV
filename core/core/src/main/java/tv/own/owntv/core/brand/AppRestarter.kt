package tv.own.owntv.core.brand

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process

/**
 * Restarts the host app through [AppRestartActivity] (in its own `:restart` process) and provides
 * the host app's launcher component to core callers (notifications, restart).
 */
object AppRestarter {

    /**
     * The host app's `MainActivity` class name. Assigned in `Application.onCreate` before Koin starts,
     * like the other core hooks.
     */
    var mainActivityClass: String = ""

    /** Returns the launcher [MainActivity] component. */
    fun launchComponent(context: Context): ComponentName =
        ComponentName(context.packageName, mainActivityClass)

    /**
     * "Restart now" for a setting that applies at start (the FFmpeg audio decoder): hands off to
     * [AppRestartActivity], which ends this process and opens the app again. The caller must have
     * finished saving the choice first.
     */
    fun restart(activity: Activity) {
        activity.startActivity(
            Intent(activity, AppRestartActivity::class.java)
                .putExtra(AppRestartActivity.EXTRA_PID, Process.myPid())
                .putExtra(AppRestartActivity.EXTRA_COMPONENT, launchComponent(activity).flattenToString())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        activity.finishAffinity()
    }

    /**
     * True inside [AppRestartActivity]'s own process. The app's `Application.onCreate` returns straight
     * away there: that process lives a few milliseconds and must not start Koin, workers or playback.
     */
    fun isRestartProcess(context: Context): Boolean {
        val name = if (android.os.Build.VERSION.SDK_INT >= 28) {
            Application.getProcessName()
        } else {
            runCatching { java.io.File("/proc/self/cmdline").readText().trimEnd('\u0000') }.getOrDefault("")
        }
        return name == context.packageName + RESTART_PROCESS
    }

    /** Must match `android:process` of [AppRestartActivity] in core's manifest. */
    private const val RESTART_PROCESS = ":restart"
}
