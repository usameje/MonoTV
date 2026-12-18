package tv.own.owntv.features.shell.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.Density
import tv.own.owntv.core.theme.UiFontScale
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.LocalMonoFormFactor
import tv.own.owntv.ui.shared.theme.LocalMonoShapes
import tv.own.owntv.ui.shared.theme.LocalMonoSpacing
import tv.own.owntv.ui.shared.theme.LocalMonoTypography
import tv.own.owntv.ui.shared.theme.MonoColors
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoShapes
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoType
import tv.own.owntv.ui.shared.theme.MonoTypography
import tv.own.owntv.ui.theme.LocalMainFontFamily
import tv.own.owntv.ui.theme.LocalStagePalette

/** Baseline scale so Mono TV renders at its natural 90% design proportions when UI Zoom is 100%. */
internal const val MONO_TV_BASE_SCALE = 0.90f

/** Default UI Zoom percentage presented to Mono TV users (maps to [MONO_TV_BASE_SCALE]). */
internal const val MONO_TV_DEFAULT_ZOOM = 100

/** Active resolved [MonoThemeId] provided once at the Activity root by [MonoShellTheme]. */
internal val LocalMonoThemeId = staticCompositionLocalOf { MonoThemeId.MIDNIGHT }

private val MonoThemeShapes = MonoShapes()
private val MonoThemeSpacing = MonoSpacing()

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

internal fun resolveMonoThemeColors(themeId: MonoThemeId, darkTheme: Boolean): MonoColors =
    MonoPalettes.of(themeId, darkTheme)

internal fun resolveMonoShellBackground(monoUi: Boolean, monoBg: Color, stagePage: Color): Color =
    if (monoUi) monoBg else stagePage

internal fun monoTvTypography(font: FontFamily): MonoTypography = MonoType.Tv.run {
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

/**
 * Root-only Mono design tokens filled from the resolved [themeId], active dark/light mode
 * ([LocalStagePalette]), and user font family. Screens, detached details, and popups inherit
 * these locals directly without re-collecting DataStore.
 */
@Composable
internal fun MonoShellTheme(
    themeId: MonoThemeId,
    content: @Composable () -> Unit,
) {
    val darkTheme = !LocalStagePalette.current.isLight
    val colors = resolveMonoThemeColors(themeId, darkTheme)
    val font = LocalMainFontFamily.current
    val type = remember(font) { monoTvTypography(font) }
    CompositionLocalProvider(
        LocalMonoThemeId provides themeId,
        LocalMonoColors provides colors,
        LocalMonoTypography provides type,
        LocalMonoShapes provides MonoThemeShapes,
        LocalMonoSpacing provides MonoThemeSpacing,
        LocalMonoFormFactor provides MonoFormFactor.TV,
        content = content,
    )
}
