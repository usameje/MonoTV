package tv.own.owntv.features.library

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.features.home.ContinueRowFocus
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.LocalRowRestore
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.PinToTop
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.RowRestore
import tv.own.owntv.ui.components.mono.WholeInViewElement
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.rememberRestedTitle
import tv.own.owntv.ui.components.mono.softRowsEnd
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What a Library page needs of the shell around it. */
@Stable
internal class LibraryPageHost(
    /** The item focus goes back to after the player or Details ("" for the first); null when nothing is to be restored. */
    val restoreKey: String?,
    val onRestored: () -> Unit,
    /** Takes what moves focus into the page; it answers false while there is nothing to focus. */
    val setEntry: ((() -> Boolean)?) -> Unit,
    /** Focus goes up out of the page, to the bar. */
    val onUp: () -> Unit,
    /** Focus goes to the menu: back towards the start, or because the page has nothing to take it. */
    val onMenu: () -> Unit,
)

/** A titled row of cards; it is only made with at least one of [items]. */
internal data class LibraryRow<T>(val key: String, val title: String, val items: List<T>, val gap: Dp? = CardSizes.homePosterGap)

/** The row that holds card [key]: its index, or null. */
internal fun <T> List<LibraryRow<T>>.rowOf(key: String?, keyOf: (T) -> String): Int? =
    if (key == null) null else indexOfFirst { row -> row.items.any { keyOf(it) == key } }.takeIf { it >= 0 }

/** The page's focus, kept apart from its rows so that a focus step redraws no card. */
@Stable
internal class LibraryRowsState {
    val list = LazyListState()
    val firstRow = FocusRequester()
    var browsing by mutableStateOf(false)

    /** The page's pill had the focus later than its rows. */
    var onPill = false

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

/**
 * A Library page of cards: the focused card's picture and [content] over [rows], beside the menu: one row's title and cards at the top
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
    /** The page's own pill, over the cards. */
    tool: LibraryTool? = null,
    card: @Composable (T) -> Unit,
) {
    val state = remember { LibraryRowsState() }
    val emptyButton = remember { FocusRequester() }
    val pill = remember { FocusRequester() }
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
    val restore = pageRestore(rows, keyOf, host, moved, enter)
    RestoreGiveUp(pending = host.restoreKey != null) { if (!enter()) host.onMenu(); host.onRestored() }
    LostRows(state, rows, moved.value != null) { if (!enter()) host.onMenu() }
    LaunchedEffect(state.browsing, restore?.rowIndex) {
        val row = restore?.rowIndex
        // Away from the rows the page stands at its first one: that is where focus comes in.
        if (row != null) runCatching { state.list.scrollToItem(row) } else if (!state.browsing) state.list.scrollToItem(0)
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = rememberLibraryLayout(maxHeight, tool != null)
        PageBackdrop(state, rows, keyOf, layout, content)
        if (rows != null && rows.isEmpty()) {
            empty(Modifier.align(Alignment.Center).besideMenu(layout).emptyWays(upFrom(tool, pill, host), host.onMenu), emptyButton)
        } else if (rows != null) {
            RowList(state, rows, keyOf, restore, moved.value != null, upFrom(tool, pill, host), host.onMenu, hintHidden, maxHeight - layout.rowTop.dp, card)
        }
        if (tool != null) LibraryToolRow(tool, pill, layout, onDown = { enter() }, onUp = host.onUp, Modifier.onFocusChanged { if (it.hasFocus) state.onPill = true })
    }
    LaunchedEffect(tool == null, rows?.isEmpty()) {
        if (tool != null || rows == null || !state.onPill) return@LaunchedEffect
        // What the pill did took it off the page, with the focus: "Clear" with everything gone.
        state.onPill = false
        withFrameNanos { }
        withFrameNanos { }
        if (!enter()) host.onMenu()
    }
}

/** The key of a focused card that went to another row, until it has the focus there again. */
@Composable
private fun <T> rememberMovedCard(state: LibraryRowsState, rows: List<LibraryRow<T>>?, keyOf: (T) -> String): MutableState<String?> {
    // Seen while composing, before the card leaves its old row and takes the focus with it. One still on its way stays.
    return remember(rows) {
        val to = rows?.rowOf(state.focusedKey, keyOf)
        val moves = state.browsing && to != null && rows[to].key != state.focusedRow
        mutableStateOf(if (moves) state.focusedKey else state.moved?.value).also { state.moved = it }
    }
}

private fun <T> pageRestore(
    rows: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    host: LibraryPageHost,
    moved: MutableState<String?>,
    enter: () -> Boolean,
): RowRestore? {
    if (rows.isNullOrEmpty()) return null
    val target = host.restoreKey ?: moved.value ?: return null
    // An item that is gone leaves the place to the page's first card.
    val row = rows.rowOf(target, keyOf) ?: 0
    val done = { if (host.restoreKey != null) host.onRestored() else moved.value = null }
    val card = target.takeIf { rows.rowOf(it, keyOf) != null } ?: keyOf(rows[row].items.first())
    return RowRestore(rows[row].key, row, card, onRestored = done, onGiveUp = { enter(); done() })
}

/** A row went away with its focused card. */
@Composable
private fun <T> LostRows(state: LibraryRowsState, rows: List<LibraryRow<T>>?, moving: Boolean, onLost: suspend () -> Unit) {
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

/** Reads the focus on its own: the rows are not composed again with every step. */
@Composable
private fun <T : Any> PageBackdrop(
    state: LibraryRowsState,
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

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun <T : Any> RowList(
    state: LibraryRowsState,
    rows: List<LibraryRow<T>>,
    keyOf: (T) -> String,
    restore: RowRestore?,
    moving: Boolean,
    onUp: () -> Unit,
    onMenu: () -> Unit,
    hintHidden: Boolean,
    /** From the first row's title to the end of the screen. */
    room: Dp,
    card: @Composable (T) -> Unit,
) {
    val hints = remember { MonoHintState() }
    val height = room - rememberHintRoom()
    val background = MonoThemeTokens.colors.background
    val back = towardsStart()
    Box(Modifier.fillMaxSize()) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides PinToTop, LocalMonoHint provides hints) {
            LazyColumn(
                state = state.list,
                // Room for the last row to stand at the top like any other.
                contentPadding = PaddingValues(bottom = height),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    // What scrolls away ends here, before the menu.
                    .padding(start = libraryPageStart - MonoThemeTokens.spacing.lg)
                    .padding(bottom = room - height)
                    .fillMaxWidth()
                    .height(height)
                    .softRowsEnd({ state.list.layoutInfo }, background) { true }
                    .onFocusChanged {
                        state.browsing = it.hasFocus
                        if (it.hasFocus) state.onPill = false
                    }
                    .focusProperties { onExit = { if (requestedFocusDirection in MOVES) cancelFocusChange() } }
                    .focusGroup(),
            ) {
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    val first = if (index > 0) Modifier else Modifier.focusRequester(state.firstRow).onUpKey(onUp)
                    val toMenu = Modifier.focusProperties { onExit = { if (requestedFocusDirection == back) onMenu() } }.focusGroup()
                    Box(first.then(toMenu).then(WholeInViewElement)) {
                        CompositionLocalProvider(LocalRowRestore provides restore?.takeIf { it.rowKey == row.key }) {
                            CardRow(state, row, keyOf, moving, card)
                        }
                    }
                }
            }
        }
        MonoHintBar(hints.hint.takeUnless { hintHidden }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
}

@Composable
private fun <T : Any> CardRow(state: LibraryRowsState, row: LibraryRow<T>, keyOf: (T) -> String, moving: Boolean, card: @Composable (T) -> Unit) {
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
        listState = list,
        onItemFocused = {
            focus.onCardFocused(it)
            state.focusedRow = row.key
            state.focusedKey = it as String
        },
        restoreKey = target.takeUnless { waived },
        onRestored = done,
        startPadding = MonoThemeTokens.spacing.lg,
        cardGap = row.gap ?: MonoThemeTokens.spacing.lg,
        itemContent = card,
    )
}

private val MOVES = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)

/** The middle of what the menu leaves of the page. */
@Composable
internal fun Modifier.besideMenu(layout: LibraryLayout): Modifier =
    padding(start = layout.start, end = MonoThemeTokens.spacing.tvSafeHorizontal, top = layout.contentTop.dp / 2)

/** The ways out of an empty page's button. */
@Composable
internal fun Modifier.emptyWays(onUp: () -> Unit, onMenu: () -> Unit): Modifier {
    val back = towardsStart()
    return onUpKey(onUp).focusProperties {
        onExit = {
            if (requestedFocusDirection == back) onMenu() else if (requestedFocusDirection in MOVES) cancelFocusChange()
        }
    }.focusGroup()
}

/** Up leaves the page here instead of going to whatever is nearest. */
internal fun Modifier.onUpKey(onUp: () -> Unit): Modifier = onPreviewKeyEvent {
    if (it.key != Key.DirectionUp) return@onPreviewKeyEvent false
    if (it.type == KeyEventType.KeyDown) onUp()
    true
}
