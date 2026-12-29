package tv.own.owntv.features.library

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.softRowsEnd
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Focus of a [LibraryList], by item key. */
@Stable
internal class LibraryListState {
    val list = LazyListState()
    var hasFocus = false

    /** The item with focus last. */
    var focusedKey: String? = null

    /** The items as they were drawn last, titles left out. */
    var keys: List<String> = emptyList()
    private val requesters = HashMap<String, FocusRequester>()

    fun requester(key: String) = requesters.getOrPut(key) { FocusRequester() }

    /** Focus on [key], the list's [index]th line, titles counted; the list goes there first when it is out of sight. */
    suspend fun focus(key: String, index: Int): Boolean {
        if (request(key)) return true
        list.scrollToItem((index - 1).coerceAtLeast(0))
        withFrameNanos { }
        return request(key)
    }

    fun request(key: String): Boolean = runCatching { requester(key).requestFocus() }.getOrDefault(false)
}

/** What takes the focus when [focused] is not in [now] any more: what moved into its place in [before], else the last one. */
internal fun successorOf(focused: String, before: List<String>, now: List<String>): String? =
    if (focused in now) focused else now.getOrNull(before.indexOf(focused).coerceIn(0, now.lastIndex.coerceAtLeast(0)))

/** The line an item is on, with the titles of the groups counted. */
internal fun <T> lineOf(key: String, groups: List<LibraryRow<T>>, keyOf: (T) -> String): Int {
    var line = 0
    groups.forEach { group ->
        if (group.title.isNotEmpty()) line++
        group.items.forEach { if (keyOf(it) == key) return line else line++ }
    }
    return 0
}

/** A Library page that is one list: titled [groups] of rows beside the menu. Null while loading; without a row, [empty]. */
@Composable
internal fun <T : Any> LibraryListPage(
    groups: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    host: LibraryPageHost,
    hintHidden: Boolean,
    empty: @Composable (Modifier, FocusRequester) -> Unit,
    row: @Composable (T, Modifier) -> Unit,
) {
    val hints = remember { MonoHintState() }
    val emptyButton = remember { FocusRequester() }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val layout = rememberLibraryLayout(maxHeight, tool = false)
        CompositionLocalProvider(LocalMonoHint provides hints) {
            LibraryList(
                groups = groups,
                keyOf = keyOf,
                host = host,
                enterEmpty = { runCatching { emptyButton.requestFocus() }.getOrDefault(false) },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = layout.start, end = MonoThemeTokens.spacing.tvSafeHorizontal)
                    .padding(top = layout.contentTop.dp, bottom = rememberHintRoom()),
                exits = setOf(towardsStart()),
                row = row,
            )
            if (groups != null && groups.isEmpty()) empty(Modifier.align(Alignment.Center).besideMenu(layout).emptyWays(host.onUp, host.onMenu), emptyButton)
        }
        MonoHintBar(hints.hint.takeUnless { hintHidden }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
}

/**
 * The rows themselves. A row that leaves hands focus to the one that takes its place, one that moves keeps it, and
 * after the player it is back on the row that was played.
 */
@Composable
internal fun <T : Any> LibraryList(
    groups: List<LibraryRow<T>>?,
    keyOf: (T) -> String,
    host: LibraryPageHost,
    enterEmpty: () -> Boolean,
    modifier: Modifier = Modifier,
    /** The directions that may lead out of the list, up out of it aside. */
    exits: Set<FocusDirection> = emptySet(),
    /** Up from the first row. */
    onUp: () -> Unit = host.onUp,
    state: LibraryListState = remember { LibraryListState() },
    softEnd: Boolean = true,
    heading: @Composable (text: String, first: Boolean) -> Unit = { text, first -> GroupTitle(text, first) },
    row: @Composable (T, Modifier) -> Unit,
) {
    val keys = remember(groups) { groups.orEmpty().flatMap { group -> group.items.map(keyOf) } }
    val background = MonoThemeTokens.colors.background
    ListFocus(state, groups, keys, keyOf, host, enterEmpty)
    LazyColumn(
        state = state.list,
        modifier = modifier
            .softRowsEnd({ state.list.layoutInfo }, background) { softEnd }
            .onFocusChanged { state.hasFocus = it.hasFocus }
            .focusProperties { onExit = { if (requestedFocusDirection in ALL_MOVES - exits) cancelFocusChange() } }
            .focusGroup(),
    ) {
        groups.orEmpty().forEachIndexed { at, group ->
            group(group, first = at == 0, keyOf, heading) { item ->
                val key = keyOf(item)
                val up = if (key == keys.firstOrNull()) Modifier.onUpKey(onUp) else Modifier
                row(item, up.focusRequester(state.requester(key)).onFocusChanged { if (it.hasFocus) state.focusedKey = key })
            }
        }
    }
}

private fun <T : Any> LazyListScope.group(
    group: LibraryRow<T>,
    first: Boolean,
    keyOf: (T) -> String,
    heading: @Composable (String, Boolean) -> Unit,
    row: @Composable (T) -> Unit,
) {
    if (group.title.isNotEmpty()) item(key = "title:${group.key}") { heading(group.title, first) }
    items(group.items, key = keyOf) { row(it) }
}

@Composable
private fun GroupTitle(text: String, first: Boolean) {
    val spacing = MonoThemeTokens.spacing
    Box(Modifier.padding(top = if (first) 0.dp else spacing.lg, bottom = spacing.sm)) {
        MonoText(text, style = MonoThemeTokens.typography.heading, maxLines = 1)
    }
}

@Composable
private fun <T : Any> ListFocus(
    state: LibraryListState,
    groups: List<LibraryRow<T>>?,
    keys: List<String>,
    keyOf: (T) -> String,
    host: LibraryPageHost,
    enterEmpty: () -> Boolean,
) {
    val scope = rememberCoroutineScope()
    val loaded = groups != null
    // While composing, before a row that is gone takes the focus with it.
    val next = remember(keys) {
        val focused = state.focusedKey
        val before = state.keys
        state.keys = keys
        when {
            !state.hasFocus || focused == null || host.restoreKey != null -> null
            else -> successorOf(focused, before, keys) ?: NOTHING_LEFT
        }
    }
    val enter: () -> Boolean = {
        val key = state.focusedKey?.takeIf { it in keys } ?: keys.firstOrNull()
        when {
            key != null -> state.request(key) || keys.first().let(state::request).also { shown -> if (!shown) scope.launch { state.focus(keys.first(), 0) } }
            loaded -> enterEmpty()
            else -> false
        }
    }
    val latest by rememberUpdatedState(enter)
    DisposableEffect(host.setEntry) {
        host.setEntry { latest() }
        onDispose { host.setEntry(null) }
    }
    DisposableEffect(state) { onDispose { state.hasFocus = false } }
    LaunchedEffect(keys) {
        if (next == null) return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        when {
            next == NOTHING_LEFT -> if (!latest()) host.onMenu()
            !state.hasFocus || state.focusedKey != next -> state.focus(next, lineOf(next, groups.orEmpty(), keyOf))
        }
    }
    LaunchedEffect(host.restoreKey, keys) {
        val key = (host.restoreKey ?: return@LaunchedEffect).takeIf { it in keys } ?: keys.firstOrNull() ?: return@LaunchedEffect
        withFrameNanos { }
        if (state.focus(key, lineOf(key, groups.orEmpty(), keyOf))) host.onRestored()
    }
    RestoreGiveUp(pending = host.restoreKey != null) { if (!latest()) host.onMenu(); host.onRestored() }
}

private const val NOTHING_LEFT = ""
internal val ALL_MOVES = setOf(FocusDirection.Left, FocusDirection.Right, FocusDirection.Up, FocusDirection.Down)
