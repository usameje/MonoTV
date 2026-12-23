package tv.own.owntv.features.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.coerceAtLeast
import androidx.compose.ui.unit.dp

/** The space a screen keeps above its highest element under the top tabs; null outside the shell. */
internal val LocalShellTop = staticCompositionLocalOf<Dp?> { null }

/**
 * A distance from a screen's top. Outside the shell a screen keeps [reserve] above its highest element;
 * under the top tabs that element moves up to [LocalShellTop] and everything placed with it ([own])
 * moves up as far.
 */
@Composable
internal fun belowShellTop(own: Dp, reserve: Dp = own): Dp =
    LocalShellTop.current?.let { (own - reserve + it).coerceAtLeast(0.dp) } ?: own
