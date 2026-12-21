package tv.own.owntv.ui.components.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.layout.onPlaced
import kotlinx.coroutines.delay

/** How long a pending restore waits for its target to appear before the screen gives up on it. */
internal const val RESTORE_GIVE_UP_MS = 1_500L

/**
 * Focus restore without polling: the target asks for focus itself, once, on the frame after it was first
 * placed. A lazy list composes the target only after it was scrolled to, so the screen scrolls first and
 * this node does the rest whenever it appears. [onRestored] runs once focus is taken; it is not called
 * when [active] is false or when the request fails (the screen's [RestoreGiveUp] covers that).
 */
internal fun Modifier.restoreFocusWhenPlaced(
    active: Boolean,
    requester: FocusRequester,
    onRestored: () -> Unit,
): Modifier = if (!active) this else composed {
    var placed by remember { mutableStateOf(false) }
    LaunchedEffect(placed) {
        if (!placed) return@LaunchedEffect
        withFrameNanos { }
        if (runCatching { requester.requestFocus() }.getOrDefault(false)) onRestored()
    }
    focusRequester(requester).onPlaced { placed = true }
}

/**
 * The one timer of a restore: when the target never shows (the title left the list, the row is gone),
 * [onGiveUp] runs after [RESTORE_GIVE_UP_MS] so the pending target does not outlive its screen.
 * It is a single wait, cancelled the moment [pending] turns false.
 */
@Composable
internal fun RestoreGiveUp(pending: Boolean, onGiveUp: () -> Unit) {
    LaunchedEffect(pending) {
        if (!pending) return@LaunchedEffect
        delay(RESTORE_GIVE_UP_MS)
        onGiveUp()
    }
}

/**
 * A row page's pending focus restore (a [HeroPage]'s rows): the row [rowKey] at [rowIndex] on the page
 * (-1 while it is not there yet) and the card [cardKey] in it. The page scrolls the row in, the row's
 * [ContentRow] scrolls the card in and the card takes focus when placed ([restoreFocusWhenPlaced]); then
 * [onRestored] runs. If it never shows, [onGiveUp] runs once after [RESTORE_GIVE_UP_MS].
 */
class RowRestore(
    val rowKey: Any,
    val rowIndex: Int,
    val cardKey: Any,
    val onRestored: () -> Unit,
    val onGiveUp: () -> Unit,
)

/** The [RowRestore] of the row being composed, or null: a [ContentRow]'s default restore target. */
internal val LocalRowRestore = compositionLocalOf<RowRestore?> { null }
