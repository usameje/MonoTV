package tv.own.owntv.ui.shared.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf

/** Target device form factor controlling the active [MonoTypography] ramp. */
enum class MonoFormFactor {
    TV,
    MOBILE,
}

val LocalMonoColors = staticCompositionLocalOf { MonoPalettes.MidnightDark }
val LocalMonoTypography = staticCompositionLocalOf { MonoType.Tv }
val LocalMonoShapes = staticCompositionLocalOf { MonoShapes() }
val LocalMonoSpacing = staticCompositionLocalOf { MonoSpacing() }
val LocalMonoFormFactor = staticCompositionLocalOf { MonoFormFactor.TV }

/** Provides [MonoColors], [MonoTypography], [MonoShapes], and [MonoSpacing] to descendants. */
@Composable
fun MonoTheme(
    formFactor: MonoFormFactor,
    themeId: MonoThemeId = MonoThemeId.MIDNIGHT,
    darkTheme: Boolean = true,
    content: @Composable () -> Unit,
) {
    val colors = MonoPalettes.of(themeId, darkTheme)
    val typography = when (formFactor) {
        MonoFormFactor.TV -> MonoType.Tv
        MonoFormFactor.MOBILE -> MonoType.Mobile
    }
    CompositionLocalProvider(
        LocalMonoColors provides colors,
        LocalMonoTypography provides typography,
        LocalMonoShapes provides MonoShapes(),
        LocalMonoSpacing provides MonoSpacing(),
        LocalMonoFormFactor provides formFactor,
        content = content,
    )
}

/** Read-only accessors for MonoTV's design tokens inside composables. */
object MonoThemeTokens {
    val colors: MonoColors
        @Composable @ReadOnlyComposable get() = LocalMonoColors.current

    val typography: MonoTypography
        @Composable @ReadOnlyComposable get() = LocalMonoTypography.current

    val shapes: MonoShapes
        @Composable @ReadOnlyComposable get() = LocalMonoShapes.current

    val spacing: MonoSpacing
        @Composable @ReadOnlyComposable get() = LocalMonoSpacing.current

    val formFactor: MonoFormFactor
        @Composable @ReadOnlyComposable get() = LocalMonoFormFactor.current
}
