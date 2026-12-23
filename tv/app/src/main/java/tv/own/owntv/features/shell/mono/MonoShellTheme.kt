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
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoShapes
import tv.own.owntv.ui.shared.theme.MonoSpacing
import tv.own.owntv.ui.shared.theme.MonoThemeId
import tv.own.owntv.ui.shared.theme.MonoType
import tv.own.owntv.ui.shared.theme.MonoTypography
import tv.own.owntv.ui.theme.LocalMainFontFamily

/** The size of the new TV UI at 100% UI zoom: a 1080p TV is then about 1185 x 667 dp. The owner chose it on the TV. */
internal const val MONO_TV_BASE_SCALE = 0.81f

/**
 * The TV's UI zoom while nothing is saved, and what Reset gives: 100% is the size every layout is designed
 * for (drawn at [MONO_TV_BASE_SCALE]). The one source; core gets it through `coreModule`.
 */
internal const val MONO_TV_DEFAULT_ZOOM = 100

/** [UiZoom.LOW_RAM_WARN] for the new TV UI: the zoom step at which things are as small as they were there at that one. */
private const val MONO_TV_LOW_RAM_ZOOM = 95

/** Below this UI zoom a TV with little memory is warned: the new UI draws smaller at the same zoom, so it warns earlier. */
internal fun lowRamZoom(monoUi: Boolean): Int = if (monoUi) MONO_TV_LOW_RAM_ZOOM else UiZoom.LOW_RAM_WARN

/** [lowRamZoom] of the UI on screen, provided at the Activity root beside its density. */
internal val LocalLowRamZoom = staticCompositionLocalOf { UiZoom.LOW_RAM_WARN }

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
 * Root-only Mono design tokens filled from the resolved [themeId] and the user's font family. Screens,
 * detached details, and popups inherit these locals directly without re-collecting DataStore.
 */
@Composable
internal fun MonoShellTheme(
    themeId: MonoThemeId,
    content: @Composable () -> Unit,
) {
    val colors = MonoPalettes.of(themeId)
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
