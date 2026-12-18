package tv.own.owntv.features.shell.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.Density
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.theme.MonoThemeSlug
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.LocalMonoTypography
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoType
import tv.own.owntv.ui.theme.LocalMainFontFamily
import tv.own.owntv.ui.theme.LocalStagePalette

/** Baseline scale so Mono TV renders at its natural 90% design proportions when UI Zoom is 100%. */
internal const val MONO_TV_BASE_SCALE = 0.90f

/** Default UI Zoom percentage presented to Mono TV users (maps to [MONO_TV_BASE_SCALE]). */
internal const val MONO_TV_DEFAULT_ZOOM = 100

/**
 * Computes the root [Density] for TV. Applied once at the Activity root (never inside nested
 * [MonoShellTheme] calls) so screens, overlays, and popups scale uniformly without double-scaling.
 */
internal fun monoTvDensity(
    base: Density,
    uiZoomPercent: Int,
    fontSizePercent: Int,
    monoUi: Boolean,
): Density = Density(
    density = base.density * UiZoom.factor(uiZoomPercent) * if (monoUi) MONO_TV_BASE_SCALE else 1f,
    fontScale = base.fontScale * UiFontScale.factor(fontSizePercent),
)

/**
 * The Mono design tokens filled from the persisted [MonoThemeId] (plus dark/light from
 * [LocalStagePalette]) and the user's font family. UI zoom, font size and layout direction are
 * already in the locals around the shell.
 */
@Composable
internal fun MonoShellTheme(content: @Composable () -> Unit) {
    val settings: SettingsRepository = koinInject()
    val slug by settings.monoTheme.collectAsStateWithLifecycle(initialValue = MonoThemeSlug.DEFAULT)
    val themeId = MonoThemeId.fromSlug(slug)
    val darkTheme = !LocalStagePalette.current.isLight
    val colors = MonoPalettes.of(themeId, darkTheme)
    val font = LocalMainFontFamily.current
    val type = MonoType.Tv.run {
        copy(
            display = display.copy(fontFamily = font),
            title = title.copy(fontFamily = font),
            heading = heading.copy(fontFamily = font),
            body = body.copy(fontFamily = font),
            label = label.copy(fontFamily = font),
            meta = meta.copy(fontFamily = font),
            cardTitle = cardTitle.copy(fontFamily = font),
            button = button.copy(fontFamily = font),
            clock = clock.copy(fontFamily = font),
        )
    }
    MonoTheme(MonoFormFactor.TV, themeId = themeId, darkTheme = darkTheme) {
        CompositionLocalProvider(LocalMonoColors provides colors, LocalMonoTypography provides type, content = content)
    }
}
