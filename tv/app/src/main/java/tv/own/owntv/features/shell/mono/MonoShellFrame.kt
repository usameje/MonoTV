package tv.own.owntv.features.shell.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.zIndex
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

private const val BAR_FADE_MS = 200

/** Who has focus, as far as the bar's rules need to know. */
internal class MonoFocus {
    /**
     * True while the user is on the bar (or Library's pills) by intent: the screens may not take focus
     * then, however late they load. Down, the icons and whatever opens a screen by itself let go.
     */
    var held = false
    var bar = false
    var pills = false

    /** Focus was last held on a Library pill, not on the bar. */
    var onPills = false
    var browse = false

    /** Up is down on the remote, so a focus move now is the user's way to the bar. */
    var movingUp = false

    fun barOpen(): Boolean = barMayTakeFocus(bar, held, movingUp)
}

/** Whether the page on show has sent the top bar away, as Live and the hero pages do while focus is in them. */
@Stable
internal class MonoBarFade {
    var away by mutableStateOf(false)
}

/** The page sends the bar away while [away]; a page that leaves the screen gives it back. */
@Composable
internal fun BarAwayEffect(fade: MonoBarFade, away: () -> Boolean) {
    val now by rememberUpdatedState(away)
    LaunchedEffect(fade) { snapshotFlow { now() }.collect { fade.away = it } }
    DisposableEffect(fade) { onDispose { fade.away = false } }
}

/**
 * The top bar, the audio bar and the page. The bar is composed here once for every page and never inside one:
 * a bar that went with its page took the focus with it at every tab.
 *
 * With [barOver] the page starts at the top and the bar lies over it, else the page starts below the bar.
 */
@Composable
internal fun MonoShellFrame(
    barOver: Boolean,
    barShown: Boolean,
    fade: MonoBarFade,
    bar: @Composable () -> Unit,
    audioBar: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    page: @Composable () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val alpha = animateFloatAsState(if (fade.away) 0f else 1f, ownTvTween(BAR_FADE_MS))
    Layout(
        modifier = modifier,
        content = {
            Box(Modifier.zIndex(1f).graphicsLayer { this.alpha = alpha.value }) {
                if (barShown) Box(Modifier.padding(top = spacing.tvSafeVertical, bottom = spacing.sm)) { bar() }
            }
            Box { audioBar() }
            Box { page() }
        },
    ) { measurables, constraints ->
        val loose = constraints.copy(minWidth = 0, minHeight = 0)
        val top = measurables[0].measure(loose)
        val audio = measurables[1].measure(loose)
        val pageTop = audio.height + if (barOver) 0 else top.height
        val room = (constraints.maxHeight - pageTop).coerceAtLeast(0)
        val below = measurables[2].measure(constraints.copy(minHeight = room, maxHeight = room))
        layout(constraints.maxWidth, constraints.maxHeight) {
            top.placeRelative(0, if (barOver) audio.height else 0)
            audio.placeRelative(0, if (barOver) 0 else top.height)
            below.placeRelative(0, pageTop)
        }
    }
}
