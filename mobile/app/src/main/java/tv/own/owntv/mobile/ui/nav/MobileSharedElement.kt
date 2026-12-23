package tv.own.owntv.mobile.ui.nav

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.runtime.compositionLocalOf

/**
 * The two scopes a shared element needs, carried as composition locals.
 *
 * They could be parameters, but they would be parameters on every screen between the navigation graph
 * and the one tile that uses them — six signatures widened so that two of them can be read. Locals are
 * what a cross-cutting scope is for.
 *
 * Both are null wherever no transition is running (a preview, a bottom sheet in its
 * own window), and a shared element then does nothing at all.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransition = compositionLocalOf<SharedTransitionScope?> { null }

val LocalNavAnimatedScope = compositionLocalOf<AnimatedVisibilityScope?> { null }
