package tv.own.owntv.features.library

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.rememberRestedTitle

/** What a Library page needs of the shell around it. */
@Stable
internal class LibraryPageHost(
    /** The item focus goes back to after the player or Details ("" for the first); null when nothing is to be restored. */
    val restoreKey: String?,
    val onRestored: () -> Unit,
    /** Takes what moves focus into the page; it answers false while there is nothing to focus. */
    val setEntry: ((() -> Boolean)?) -> Unit,
    /** Focus goes up out of the page, to the pills. */
    val onUp: () -> Unit,
)

/**
 * A Library page of cards: the focused card's picture and [content] over [rows], one row's title and cards at the top
 * and the next one looking in. [rows] is null while loading; without any row [empty] stands in the middle, with a
 * requester for its button. A card that leaves hands focus to its neighbour, one that changes rows keeps it.
 */
@Composable
internal fun <T : Any> LibraryRowsPage(
    rows: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    host: LibraryPageHost,
    content: @Composable (T) -> HeroContent,
    /** A menu or window is open over the page: the hint bar is away. */
    hintHidden: Boolean,
    empty: @Composable (Modifier, FocusRequester) -> Unit,
    card: @Composable (T) -> Unit,
) {
    val state = remember { CardRowsState() }
    val emptyButton = remember { FocusRequester() }
    val shown by rememberUpdatedState(rows)
    val enter: () -> Boolean = {
        when {
            shown == null -> false
            shown.isNullOrEmpty() -> runCatching { emptyButton.requestFocus() }.getOrDefault(false)
            else -> state.enter()
        }
    }
    DisposableEffect(host.setEntry) {
        host.setEntry(enter)
        onDispose { host.setEntry(null) }
    }
    val moved = rememberMovedCard(state, rows, keyOf)
    val restore = pageRestore(rows, keyOf, host.restoreKey, host.onRestored, moved, enter)
    RestoreGiveUp(pending = host.restoreKey != null) { if (!enter()) host.onUp(); host.onRestored() }
    LostRows(state, rows, moved.value != null) { if (!enter()) host.onUp() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = rememberLibraryLayout(maxHeight)
        PageBackdrop(state, rows, keyOf, layout, content)
        if (rows != null && rows.isEmpty()) {
            empty(Modifier.align(Alignment.Center).padding(top = layout.contentTop.dp / 2), emptyButton)
        } else if (rows != null) {
            RowList(state, rows, keyOf, restore, moved.value != null, host.onUp, hintHidden, maxHeight - layout.rowTop.dp, card)
        }
    }
}

/** Reads the focus on its own: the rows are not composed again with every step. */
@Composable
private fun <T : Any> PageBackdrop(
    state: CardRowsState,
    rows: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    layout: LibraryLayout,
    content: @Composable (T) -> HeroContent,
) {
    val item = remember(rows, state.focusedKey) {
        val all = rows.orEmpty().flatMap { it.items }
        all.firstOrNull { keyOf(it) == state.focusedKey } ?: all.firstOrNull()
    }
    val rested = rememberRestedTitle(item?.let(keyOf), item, firstAtOnce = true)
    LibraryBackdrop(rested?.let { key(keyOf(it)) { content(it) } }, layout)
}

/** The rows over the hint bar's strip. */
@Composable
private fun <T : Any> RowList(
    state: CardRowsState,
    rows: List<LibraryRow<T>>,
    keyOf: (T) -> String,
    restore: RowRestore?,
    moving: Boolean,
    onUp: () -> Unit,
    hintHidden: Boolean,
    /** From the first row's title to the end of the screen. */
    room: Dp,
    card: @Composable (T) -> Unit,
) {
    val hints = remember { MonoHintState() }
    val strip = rememberHintRoom()
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalMonoHint provides hints) {
            CardRows(
                state, rows, keyOf, restore, moving, onUp, height = room - strip,
                modifier = Modifier.align(Alignment.BottomStart).padding(bottom = strip), card = card,
            )
        }
        MonoHintBar(hints.hint.takeUnless { hintHidden }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
}
