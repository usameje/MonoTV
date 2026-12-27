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
import tv.own.owntv.features.vod.mono.placeAfterChange
import tv.own.owntv.ui.components.mono.LocalRowRestore
import tv.own.owntv.ui.components.mono.SEE_ALL_FOCUS_KEY

/**
 * Keeps focus in a row while it reloads under the user (after the player, or after "Remove from Continue
 * watching"): a card that moved is brought back into view, and a card that left hands focus to the first one,
 * or [toNeighbour] to the one now in its place. Held by the page, so it also knows when the row's last card left.
 */
@Stable
internal class ContinueRowFocus(private val toNeighbour: Boolean = false) {
    private var keys: List<Any> = emptyList()

    /** The card with focus. It outlives a card that was removed, which is how the row knows it lost it. */
    private var focused: Any? = null
    private var focusedAt = 0
    private var refocus by mutableStateOf<Any?>(null)

    /** The card that ends the row (See all) is none of its [keys]: it never leaves. */
    fun onCardFocused(key: Any) {
        // The focused card just left and Compose put the focus somewhere in the row: [follow] chooses where it belongs.
        if (focused != null && focused !in keys) return
        focused = key.takeIf { it in keys }
        focusedAt = keys.indexOf(key).coerceAtLeast(0)
    }

    /** On the row itself: focus that left a card still in the row left on purpose. */
    val rowModifier: Modifier = Modifier.onFocusChanged { if (!it.hasFocus && focused in keys) focused = null }

    /** The row's [now] cards: where the focused one is, or null after its successor was chosen. */
    internal fun follow(now: List<Any>): Int? {
        keys = now
        val card = focused ?: return null
        val at = now.indexOf(card)
        if (at >= 0) return at.also { focusedAt = it }
        refocus = if (toNeighbour && now.isNotEmpty()) now[now.placeAfterChange(card, focusedAt)] else now.firstOrNull()
        if (now.isNotEmpty()) focused = null
        return null
    }

    /** The card to take focus because the focused one left. */
    internal val successor: Any? get() = refocus

    /** Follows the row's [now] cards; returns the card to take focus and what to call once it has it. */
    @Composable
    fun track(now: List<Any>, list: LazyListState): Pair<Any?, () -> Unit> {
        keys = now
        LaunchedEffect(now) { follow(now)?.let { list.scrollToItem(it) } }
        val page = LocalRowRestore.current
        val lost = refocus
        // The first card stands in for a target that is gone. See all is a place of its own.
        val target = page?.cardKey.let { if (it == SEE_ALL_FOCUS_KEY) it else continueRestoreKey(it, now) }
        return if (lost != null) lost to { refocus = null } else target to (page?.onRestored ?: {})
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
