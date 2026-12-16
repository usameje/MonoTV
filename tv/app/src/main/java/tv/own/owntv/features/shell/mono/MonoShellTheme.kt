package tv.own.owntv.features.shell.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import tv.own.owntv.ui.shared.theme.LocalMonoColors
import tv.own.owntv.ui.shared.theme.LocalMonoTypography
import tv.own.owntv.ui.shared.theme.MonoFormFactor
import tv.own.owntv.ui.shared.theme.MonoPalettes
import tv.own.owntv.ui.shared.theme.MonoTheme
import tv.own.owntv.ui.shared.theme.MonoType
import tv.own.owntv.ui.theme.LocalMainFontFamily
import tv.own.owntv.ui.theme.LocalStagePalette
import tv.own.owntv.ui.theme.OwnTVTheme
import tv.own.owntv.ui.theme.StageColors
import tv.own.owntv.ui.theme.stageAccent

/**
 * The Mono design tokens filled from the theme the app is in: its light or dark palette, its accent and
 * its font. UI zoom, font size and layout direction are already in the locals around the shell.
 */
@Composable
internal fun MonoShellTheme(content: @Composable () -> Unit) {
    val light = LocalStagePalette.current.isLight
    val app = OwnTVTheme.colors
    val base = if (light) MonoPalettes.light(tv.own.owntv.ui.shared.theme.MonoThemeId.MIDNIGHT) else MonoPalettes.MidnightDark
    val colors = base.copy(
        background = LocalStagePalette.current.page,
        surface = app.surfaceContainer,
        surfaceVariant = app.surfaceContainerHighest,
        accent = stageAccent.accent,
        onAccent = stageAccent.onAccent,
        onBackground = StageColors.Text,
        onSurfaceMuted = StageColors.Muted,
    )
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
    MonoTheme(MonoFormFactor.TV, darkTheme = !light) {
        CompositionLocalProvider(LocalMonoColors provides colors, LocalMonoTypography provides type, content = content)
    }
}
