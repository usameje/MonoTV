package tv.own.owntv.features.search

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import tv.own.owntv.ui.components.mono.RestoreGiveUp

/** The parts of the page focus moves between, and the card it is on its way to. */
@Stable
internal class SearchFocus(opened: SearchTarget?) {
    val keyboard = SearchKeyboardFocus()
    val pills = FocusRequester()

    /** The pill of the kind on show; before a search, the first pill. */
    val markedPill = FocusRequester()
    val results = FocusRequester()
    val clear = FocusRequester()

    var target by mutableStateOf(opened)

    /** Focus was last in the results. Compose drops it without a word when the card that has it goes away. */
    var inResults = false

    fun toKeyboard(): Boolean = take(keyboard.firstKeyFocus) || take(keyboard.fieldFocus)

    fun take(place: FocusRequester): Boolean = runCatching { place.requestFocus() }.getOrDefault(false)

    /** The target card's key while [page] is the one it is on. */
    fun keyOn(page: SearchPage): String? = target?.takeIf { it.query == page.query && it.kind == page.kind }?.key
}

/** Where the keyboard leads to: its [top] line, which stands beside the pills, and the lines under it. */
internal class KeyboardWays(val top: FocusRequester, val body: FocusRequester)

/** Only to what is on the page: a requester without a place would throw. */
internal fun SearchFocus.waysFor(page: SearchPage): KeyboardWays {
    val body = when {
        page.stage == SearchStage.EMPTY -> clear
        page.rows.isNotEmpty() -> results
        page.hasPills -> pills
        else -> FocusRequester.Cancel
    }
    return KeyboardWays(if (page.hasPills) pills else body, body)
}

@Composable
internal fun SearchFocusEffects(focus: SearchFocus, page: SearchPage) {
    LaunchedEffect(focus) {
        if (focus.target != null) return@LaunchedEffect
        withFrameNanos { }
        focus.toKeyboard()
    }
    RestoreGiveUp(pending = focus.target != null) {
        focus.target = null
        focus.toKeyboard()
    }
    // New results for what was typed last, and hiding the last card of a kind or of all, change the page under the focus.
    LaunchedEffect(page.stage, page.query, page.kind) {
        if (page.stage == SearchStage.EMPTY && (focus.inResults || focus.keyOn(page) != null)) {
            withFrameNanos { }
            focus.target = null
            focus.take(focus.clear)
        } else if (focus.inResults && focus.target == null) {
            if (page.rows.isEmpty()) focus.toKeyboard() else focus.target = SearchTarget(page.query, page.kind)
        }
    }
}
