package tv.own.owntv.features.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.features.home.ContinueRowFocus
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.LocalRowRestore
import tv.own.owntv.ui.components.mono.PinToTop
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.components.mono.WholeInViewElement
import tv.own.owntv.ui.components.mono.softRowsEnd
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A titled row of cards; it is only made with at least one of [items]. */
internal data class LibraryRow<T>(
    val key: String,
    val title: String,
    val items: List<T>,
    val gap: Dp? = CardSizes.homePosterGap,
    /** Where a row that is cut short leads. */
    val seeAll: SeeAll? = null,
)

/** The row that holds card [key]: its index, or null. */
internal fun <T> List<LibraryRow<T>>.rowOf(key: String?, keyOf: (T) -> String): Int? =
    if (key == null) null else indexOfFirst { row -> row.items.any { keyOf(it) == key } }.takeIf { it >= 0 }

/** The focus of a page's [CardRows], kept apart from the rows so that a focus step redraws no card. */
@Stable
internal class CardRowsState {
    val list = LazyListState()
    val firstRow = FocusRequester()
    var browsing by mutableStateOf(false)

    /** The row and card with focus last. */
    var focusedRow: String? = null
    var focusedKey by mutableStateOf<String?>(null)

    /** See [rememberMovedCard]. */
    var moved: MutableState<String?>? = null
    private val rows = HashMap<String, ContinueRowFocus>()

    fun focusOf(row: String) = rows.getOrPut(row) { ContinueRowFocus(toNeighbour = true) }

    /** The rows that were on the page at some time. */
    val known: List<String> get() = rows.keys.sorted()

    fun enter(): Boolean = runCatching { firstRow.requestFocus(FocusDirection.Down) }.getOrDefault(false)
}

/** The key of a focused card that went to another row, until it has the focus there again. */
@Composable
internal fun <T> rememberMovedCard(state: CardRowsState, rows: List<LibraryRow<T>>?, keyOf: (T) -> String): MutableState<String?> {
    // Seen while composing, before the card leaves its old row and takes the focus with it. One still on its way stays.
    return remember(rows) {
        val to = rows?.rowOf(state.focusedKey, keyOf)
        val moves = state.browsing && to != null && rows[to].key != state.focusedRow
        mutableStateOf(if (moves) state.focusedKey else state.moved?.value).also { state.moved = it }
    }
}

internal fun <T> pageRestore(
    rows: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    /** See [LibraryPageHost.restoreKey]. */
    restoreKey: String?,
    onRestored: () -> Unit,
    moved: MutableState<String?>,
    enter: () -> Boolean,
): RowRestore? {
    if (rows.isNullOrEmpty()) return null
    val target = restoreKey ?: moved.value ?: return null
    // An item that is gone leaves the place to the page's first card.
    val row = rows.rowOf(target, keyOf) ?: 0
    val done = { if (restoreKey != null) onRestored() else moved.value = null }
    val card = target.takeIf { rows.rowOf(it, keyOf) != null } ?: keyOf(rows[row].items.first())
    return RowRestore(rows[row].key, row, card, onRestored = done, onGiveUp = { enter(); done() })
}

/** A row went away with its focused card. */
@Composable
internal fun <T> LostRows(state: CardRowsState, rows: List<LibraryRow<T>>?, moving: Boolean, onLost: suspend () -> Unit) {
    var lost by remember { mutableStateOf(0) }
    if (rows != null) state.known.forEach { name ->
        key(name) { state.focusOf(name).OnRowGone(rows.none { it.key == name }) { if (!moving) lost++ } }
    }
    LaunchedEffect(lost) {
        if (lost == 0) return@LaunchedEffect
        // The rows that follow, or the empty page's button, have to be there first.
        withFrameNanos { }
        withFrameNanos { }
        onLost()
    }
}

/**
 * The rows of a page of cards, for [height]: the focused one stands at the top with its title, the next one looks in.
 * Up from the first row calls [onUp]; without one the focus search finds the way. [toStart] is what stands before the
 * rows and takes the focus from a first card.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun <T : Any> CardRows(
    state: CardRowsState,
    rows: List<LibraryRow<T>>,
    keyOf: (T) -> String,
    restore: RowRestore?,
    moving: Boolean,
    onUp: (() -> Unit)?,
    height: Dp,
    modifier: Modifier = Modifier,
    startPadding: Dp = MonoThemeTokens.spacing.tvSafeHorizontal,
    toStart: FocusRequester? = null,
    card: @Composable (T) -> Unit,
) {
    LaunchedEffect(state.browsing, restore?.rowIndex) {
        val row = restore?.rowIndex
        // Away from the rows the page stands at its first one: that is where focus comes in.
        if (row != null) runCatching { state.list.scrollToItem(row) } else if (!state.browsing) state.list.scrollToItem(0)
    }
    val background = MonoThemeTokens.colors.background
    val before = if (LocalLayoutDirection.current == LayoutDirection.Rtl) FocusDirection.Right else FocusDirection.Left
    val ways = setOfNotNull(before.takeIf { toStart != null }, FocusDirection.Up.takeIf { onUp == null })
    CompositionLocalProvider(LocalBringIntoViewSpec provides PinToTop) {
        LazyColumn(
            state = state.list,
            // Room for the last row to stand at the top like any other.
            contentPadding = PaddingValues(bottom = height),
            modifier = modifier
                .fillMaxWidth()
                .height(height)
                .softRowsEnd({ state.list.layoutInfo }, background) { true }
                .onFocusChanged { state.browsing = it.hasFocus }
                .focusProperties {
                    if (toStart != null) onEnter = { if (requestedFocusDirection in MOVES) state.enter() }
                    onExit = { if (requestedFocusDirection in MOVES && requestedFocusDirection !in ways) cancelFocusChange() }
                }
                .focusGroup(),
        ) {
            itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                val up = onUp?.let { Modifier.onUpKey(it) } ?: Modifier
                val first = if (index > 0) Modifier else Modifier.focusRequester(state.firstRow).then(up).focusGroup()
                Box(first.then(WholeInViewElement)) {
                    CompositionLocalProvider(LocalRowRestore provides restore?.takeIf { it.rowKey == row.key }) {
                        CardRow(state, row, keyOf, moving, startPadding, toStart, card)
                    }
                }
            }
        }
    }
}

@Composable
private fun <T : Any> CardRow(
    state: CardRowsState,
    row: LibraryRow<T>,
    keyOf: (T) -> String,
    moving: Boolean,
    startPadding: Dp,
    toStart: FocusRequester?,
    card: @Composable (T) -> Unit,
) {
    val list = rememberLazyListState()
    val focus = state.focusOf(row.key)
    val (target, done) = focus.track(row.items.map(keyOf), list)
    // The focused card is on its way to another row: this one chooses no successor.
    val waived = moving && LocalRowRestore.current == null && target != null
    if (waived) LaunchedEffect(target) { done() }
    ContentRow(
        title = row.title,
        items = row.items,
        key = keyOf,
        modifier = focus.rowModifier,
        seeAll = row.seeAll,
        listState = list,
        onItemFocused = {
            focus.onCardFocused(it)
            state.focusedRow = row.key
            state.focusedKey = it as String
        },
        restoreKey = target.takeUnless { waived },
        onRestored = done,
        startPadding = startPadding,
        cardGap = row.gap ?: MonoThemeTokens.spacing.lg,
    ) { item ->
        val first = toStart != null && item == row.items.first()
        Box(if (first) Modifier.focusProperties { start = toStart } else Modifier) { card(item) }
    }
}

/** The keys that move the focus, unlike a call that asks for it. */
internal val MOVES = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)

/** Up leaves the page here instead of going to whatever is nearest. */
internal fun Modifier.onUpKey(onUp: () -> Unit): Modifier = onPreviewKeyEvent {
    if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
    if (it.type == KeyEventType.KeyDown) onUp()
    true
}
