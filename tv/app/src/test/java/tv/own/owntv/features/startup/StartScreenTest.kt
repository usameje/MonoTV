package tv.own.owntv.features.startup

import android.app.Application
import android.graphics.drawable.ColorDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.toArgb
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowChoreographer
import tv.own.owntv.R
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoThemeId

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = Application::class)
class StartScreenTest {
    private var waiting = true

    /** Real frames, one after the other; otherwise a loop that waits for the next frame never lets the time pass. */
    @Before
    fun realFrames() {
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
    }

    @Test
    fun `every theme starts on its own background`() {
        val app = RuntimeEnvironment.getApplication()
        MonoThemeId.entries.forEach { theme ->
            val attributes = android.view.ContextThemeWrapper(app, theme.startStyle)
                .obtainStyledAttributes(intArrayOf(androidx.core.splashscreen.R.attr.windowSplashScreenBackground))
            assertEquals(theme.name, MonoPalettes.of(theme).background.toArgb(), attributes.getColor(0, 0))
            attributes.recycle()
        }
    }

    @Test
    @Config(sdk = [28])
    fun `the chosen theme is the colour of the next start, from its first frame`() {
        start().use(MonoThemeId.EMERALD)
        waiting = true
        val next = activity()
        val screen = StartScreen(next).also { it.hold(next.installSplashScreen()) { waiting } }

        assertEquals(MonoPalettes.of(MonoThemeId.EMERALD).background.toArgb(), cornerOf(next))

        waiting = false
        frames()
        assertEquals(MonoPalettes.of(MonoThemeId.EMERALD).background.toArgb(), (next.window.decorView.background as ColorDrawable).color)
        assertFalse(screen.swallows(key(SystemClock.uptimeMillis())))
    }

    @Test
    @Config(sdk = [28])
    fun `the content is out of sight and gets no keys until the app is ready`() {
        val activity = activity()
        val screen = StartScreen(activity).also { it.hold(activity.installSplashScreen()) { waiting } }
        val content = activity.findViewById<View>(android.R.id.content)
        frames()
        assertEquals(0f, content.alpha)
        val pressed = SystemClock.uptimeMillis()
        assertTrue(screen.swallows(key(pressed)))

        waiting = false
        frames()
        assertEquals(1f, content.alpha)
        assertTrue("a key held since then", screen.swallows(key(pressed)))
        assertFalse(screen.swallows(key(SystemClock.uptimeMillis())))
    }

    private fun activity(): ComponentActivity =
        Robolectric.buildActivity(ComponentActivity::class.java).also { it.get().setTheme(R.style.Theme_OwnTV_Starting_Eggshell) }.setup().get()

    private fun start(): StartScreen = activity().let { on -> StartScreen(on).also { it.hold(on.installSplashScreen()) { false } } }.also { frames() }

    private fun frames() = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))

    private fun key(downTime: Long) = KeyEvent(downTime, downTime, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 0)

    /** The colour behind the logo, at the corner of the window's own picture. */
    private fun cornerOf(activity: ComponentActivity): Int {
        val picture = activity.window.decorView.background as android.graphics.drawable.LayerDrawable
        return (picture.getDrawable(0) as ColorDrawable).color
    }
}
