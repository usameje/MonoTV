package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** In the top-tab shell, the space a screen keeps above its highest element; null under the dock. */
internal val LocalShellTop = staticCompositionLocalOf<Dp?> { null }

/**
 * A distance from a screen's top. Under the dock a screen keeps [reserve] above its highest element, for
 * the clock and the pills there; the top-tab shell has neither, so that element moves up to
 * [LocalShellTop] and everything placed with it ([own]) moves up as far.
 */
@Composable
internal fun belowShellTop(own: Dp, reserve: Dp = own): Dp =
    LocalShellTop.current?.let { (own - reserve + it).coerceAtLeast(0.dp) } ?: own
