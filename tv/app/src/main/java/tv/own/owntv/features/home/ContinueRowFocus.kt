package tv.own.owntv.features.home

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import tv.own.owntv.ui.components.mono.LocalRowRestore

/**
 * Keeps focus in a Continue watching row while it reloads under the user (after the player, or after "Remove
 * from Continue watching"): a card that moved is brought back into view, and a card that left hands focus to
 * the first one. Held by the page, so it also knows when the row's last card left.
 */
@Stable
internal class ContinueRowFocus {
    private var keys: List<Any> = emptyList()

    /** The card with focus. It outlives a card that was removed, which is how the row knows it lost it. */
    private var focused: Any? = null
    private var refocus by mutableStateOf<Any?>(null)

    fun onCardFocused(key: Any) { focused = key }

    /** On the row itself: focus that left a card still in the row left on purpose. */
    val rowModifier: Modifier = Modifier.onFocusChanged { if (!it.hasFocus && focused in keys) focused = null }

    /** Follows the row's [now] cards; returns the card to take focus and what to call once it has it. */
    @Composable
    fun track(now: List<Any>, list: LazyListState): Pair<Any?, () -> Unit> {
        keys = now
        LaunchedEffect(now) {
            val card = focused ?: return@LaunchedEffect
            val at = now.indexOf(card)
            if (at >= 0) list.scrollToItem(at) else refocus = now.firstOrNull()
        }
        val page = LocalRowRestore.current
        val lost = refocus
        return if (lost != null) lost to { refocus = null } else continueRestoreKey(page?.cardKey, now) to (page?.onRestored ?: {})
    }

    /** On the page: when the row went away with its focused card, [onLost] finds focus another place. */
    @Composable
    fun OnRowGone(isEmpty: Boolean, onLost: () -> Unit) {
        LaunchedEffect(isEmpty) {
            if (!isEmpty || focused == null) return@LaunchedEffect
            keys = emptyList()
            focused = null
            onLost()
        }
    }
}
