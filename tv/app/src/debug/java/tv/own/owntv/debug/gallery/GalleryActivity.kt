package tv.own.owntv.debug.gallery

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.AnimationLevel
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.theme.LocalAnimationLevel

/** Hosts the gallery at the size the app itself has: the user's UI Zoom, font size and animations. */
class GalleryActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val start = GalleryStart(
            theme = MonoThemeId.entries.firstOrNull { it.slug == intent.getStringExtra("theme") } ?: MonoThemeId.MIDNIGHT,
            dark = !intent.getBooleanExtra("light", false),
            rtl = intent.getBooleanExtra("rtl", false),
            state = GalleryState.entries.firstOrNull {
                it.name.equals(intent.getStringExtra("state"), ignoreCase = true)
            },
        )
        setContent {
            val settings: SettingsRepository = koinInject()
            val zoom by settings.uiZoomPercent.collectAsStateWithLifecycle(initialValue = UiZoom.DEFAULT)
            val font by settings.fontCustomization.collectAsStateWithLifecycle(initialValue = null)
            val animations by settings.animationLevel.collectAsStateWithLifecycle(initialValue = AnimationLevel.FULL)
            val base = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(
                    base.density * UiZoom.factor(zoom),
                    base.fontScale * UiFontScale.factor(
                        // "font" tries another size without changing the user's setting.
                        intent.getIntExtra("font", font?.sizePercent ?: UiFontScale.DEFAULT),
                    ),
                ),
                // Still for adb: uiautomator cannot read a screen on which a title keeps scrolling.
                LocalAnimationLevel provides
                    if (intent.getBooleanExtra("still", false)) AnimationLevel.OFF else animations,
            ) {
                GalleryScreen(start)
            }
        }
    }
}
