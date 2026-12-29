package tv.own.owntv.features.startup

import android.content.Context
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.SystemClock
import android.view.ContextThemeWrapper
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.toArgb
import androidx.core.content.edit
import androidx.core.splashscreen.SplashScreen
import tv.own.owntv.R
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

/**
 * The screen with the logo while the app starts, in the background colour of the chosen theme.
 *
 * Android draws it before any code of the app runs. From Android 12 on it can be told for the next start which
 * colour to use. Before that it only knows the manifest's one, a dark grey near all themes; so there this draws
 * the same picture itself, in the theme's colour, with the first frame of the window, and keeps the app's content
 * out of sight until it is ready.
 */
internal class StartScreen(private val activity: ComponentActivity, private val ownPicture: Boolean = Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
    private val prefs = activity.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** The theme of the last start, read at once: the settings themselves arrive too late for the first frame. */
    private var theme = MonoThemeId.fromSlug(prefs.getString(KEY_THEME, null))
    private var holding = false
    private var shownAt = 0L

    /** Stays until [wait] is false for the first time. */
    fun hold(splash: SplashScreen, wait: () -> Boolean) {
        if (!ownPicture) {
            splash.setKeepOnScreenCondition(wait)
            return
        }
        holding = true
        activity.window.setBackgroundDrawable(startPicture(activity, theme))
        content().alpha = 0f
        showWhenReady(wait)
    }

    private fun showWhenReady(wait: () -> Boolean) {
        activity.window.decorView.postOnAnimation {
            if (activity.isDestroyed) return@postOnAnimation
            if (wait()) return@postOnAnimation showWhenReady(wait)
            holding = false
            shownAt = SystemClock.uptimeMillis()
            content().alpha = 1f
            paintWindow()
        }
    }

    /** Sets the app's content; where this draws the start screen itself, only once that is on the TV. */
    fun setContent(content: @Composable () -> Unit) {
        if (!holding) return activity.setContent(content = content)
        // The first of these frames draws the window, so the second one comes after it.
        val decor = activity.window.decorView
        decor.postOnAnimation { decor.postOnAnimation { if (!activity.isDestroyed) activity.setContent(content = content) } }
    }

    /** [chosen] is the theme in use: this window's colour now, and the start screen's from the next start on. */
    fun use(chosen: MonoThemeId) {
        theme = chosen
        if (prefs.getString(KEY_THEME, null) != chosen.slug) prefs.edit { putString(KEY_THEME, chosen.slug) }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) activity.splashScreen.setSplashScreenTheme(chosen.startStyle)
        if (!holding) paintWindow()
    }

    /** A key pressed while the content can't be seen must not reach it, nor its release afterwards. */
    fun swallows(event: KeyEvent): Boolean = holding || event.downTime < shownAt

    private fun paintWindow() = activity.window.setBackgroundDrawable(ColorDrawable(MonoPalettes.of(theme).background.toArgb()))

    private fun content(): View = activity.window.decorView.findViewById(android.R.id.content)

    private companion object {
        const val PREFS = "start_screen"
        const val KEY_THEME = "theme"
    }
}

/** What Android itself would draw for [theme] before the app runs: the logo on its background. */
internal fun startPicture(context: Context, theme: MonoThemeId): Drawable? {
    val attributes = ContextThemeWrapper(context, theme.startStyle).obtainStyledAttributes(intArrayOf(android.R.attr.windowBackground))
    return try {
        attributes.getDrawable(0)
    } finally {
        attributes.recycle()
    }
}

internal val MonoThemeId.startStyle: Int
    get() = when (this) {
        MonoThemeId.MIDNIGHT -> R.style.Theme_OwnTV_Starting_Eggshell_Midnight
        MonoThemeId.GRAPHITE -> R.style.Theme_OwnTV_Starting_Eggshell_Graphite
        MonoThemeId.VIOLET -> R.style.Theme_OwnTV_Starting_Eggshell_Violet
        MonoThemeId.EMERALD -> R.style.Theme_OwnTV_Starting_Eggshell_Emerald
        MonoThemeId.AMBER -> R.style.Theme_OwnTV_Starting_Eggshell_Amber
        MonoThemeId.ROSE -> R.style.Theme_OwnTV_Starting_Eggshell_Rose
    }
