package tv.own.owntv.features.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.features.library.CardRowsState
import tv.own.owntv.features.library.ChannelCard
import tv.own.owntv.features.library.FilmCard
import tv.own.owntv.features.library.LibraryInfo
import tv.own.owntv.features.library.ShowCard
import tv.own.owntv.features.library.TitleCards
import tv.own.owntv.features.library.libraryInfoHeight
import tv.own.owntv.features.library.rememberTitleCards
import tv.own.owntv.features.library.titleCardContent
import tv.own.owntv.features.live.mono.rememberLiveMinute
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.SEE_ALL_FOCUS_KEY
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHeroLines
import tv.own.owntv.ui.components.mono.rememberRestedTitle
import tv.own.owntv.ui.shared.search.SearchQueryEditor
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val TOP = 44.dp
private val KEYBOARD_MAX_WIDTH = 384.dp
private val KEYBOARD_MIN_WIDTH = 320.dp
private const val KEYBOARD_WIDTH_PART = 0.42f

/** So many stored posters are read at once; a card further on asks for its own. */
private const val MAX_POSTERS = 120

/** The most lines of a description under the keyboard. */
private const val MAX_OVERVIEW_LINES = 6

/**
 * Search: the field, the keyboard and the words about the focused result at the start, the results beside them.
 * Before anything is typed the searches made before and what is trending stand there.
 */
@Composable
internal fun SearchScreen(state: ShellContentState, onContentFocused: () -> Unit) {
    val vm = state.searchVm
    val page = rememberSearchPage(state)
    val focus = remember { SearchFocus(vm.takeOpenedKey()?.let { vm.targetFor(it) }) }
    val cards = rememberTitleCards(state.movieVm, state.seriesVm)
    val calls = remember(state) { SearchCalls(state) }
    val windows = remember { SearchWindows() }
    // New results start at their first card.
    val browsing = remember(page.query, page.kind) { CardRowsState() }
    val hints = remember { MonoHintState() }
    val now = rememberLiveMinute()
    val look = remember(cards, now, calls, windows) { ResultLook(cards, now, calls::open) { windows.held = it } }
    SearchDataEffects(state, page, cards)
    SearchFocusEffects(focus, page)
    ShellReturn(state, focus)
    SearchBack(vm, page.kind, focus, enabled = !windows.anyOpen)
    BoxWithConstraints(Modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onContentFocused() }) {
        val spacing = MonoThemeTokens.spacing
        val start = min(KEYBOARD_MAX_WIDTH, (maxWidth - spacing.tvSafeHorizontal * 2) * KEYBOARD_WIDTH_PART).coerceAtLeast(KEYBOARD_MIN_WIDTH)
        CompositionLocalProvider(LocalMonoHint provides hints) {
            Row(Modifier.fillMaxSize().padding(top = belowShellTop(TOP, TOP))) {
                KeyboardColumn(vm, page, focus, start) { SearchInfo(page, browsing, cards, now) }
                Spacer(Modifier.width(spacing.md))
                SearchResultColumn(
                    page, focus, browsing, vm, look,
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
        MonoHintBar(hints.hint.takeUnless { windows.anyOpen }, Modifier.align(Alignment.BottomEnd).hintBarPlace())
    }
    SearchOptions(windows, cards, state.liveVm, calls)
}

private fun SearchViewModel.targetFor(key: String): SearchTarget {
    val typed = query.value.trim()
    if (typed.length < MIN_QUERY_LENGTH) return SearchTarget("", null, key)
    return SearchTarget(typed, found.value?.results?.kindOnShow(kind.value), key)
}

@Composable
private fun SearchDataEffects(state: ShellContentState, page: SearchPage, cards: TitleCards) {
    LaunchedEffect(Unit) { state.liveVm.stopPreview() }
    val shown = page.rows.flatMap { it.items }.map { it.card }
    // By their keys: a programme that ends draws its card anew, but asks for nothing.
    LaunchedEffect(shown.map { it.key }) {
        cards.films.postersWanted(shown.filterIsInstance<FilmCard>().map { it.movie }.take(MAX_POSTERS))
        cards.shows.postersWanted(shown.filterIsInstance<ShowCard>().map { it.series }.take(MAX_POSTERS))
        state.liveVm.ensureNowPlaying(shown.filterIsInstance<ChannelCard>().map { it.channel })
    }
}

/** The way in from the top bar, and the way back from the player to the card that was opened. */
@Composable
private fun ShellReturn(state: ShellContentState, focus: SearchFocus) {
    val host = state.host
    DisposableEffect(state, focus) {
        state.searchEntry = { focus.target != null || focus.toKeyboard() }
        onDispose { state.searchEntry = null }
    }
    LaunchedEffect(host.restoreFocus) {
        if (!host.restoreFocus) return@LaunchedEffect
        if (focus.target == null) {
            focus.target = state.searchVm.takeOpenedKey()?.let { state.searchVm.targetFor(it) }
            if (focus.target == null) focus.toKeyboard()
        }
        host.restoreFocus = false
    }
}

/** One step at a time: the [kind] on show, then the text. */
@Composable
private fun SearchBack(vm: SearchViewModel, kind: SearchKind?, focus: SearchFocus, enabled: Boolean) {
    val query by vm.query.collectAsStateWithLifecycle()
    BackHandler(enabled && (kind != null || query.isNotEmpty())) {
        focus.target = null
        if (kind != null) {
            if (!focus.take(focus.markedPill)) focus.toKeyboard()
            vm.setKind(null)
        } else {
            focus.toKeyboard()
            vm.setQuery("")
        }
    }
}

@Composable
private fun KeyboardColumn(vm: SearchViewModel, page: SearchPage, focus: SearchFocus, width: Dp, info: @Composable () -> Unit) {
    val query by vm.query.collectAsStateWithLifecycle()
    val spacing = MonoThemeTokens.spacing
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val layout = rememberSearchLayoutChoice()
    val ways = focus.waysFor(page)
    val type: (String) -> Unit = {
        focus.target = null
        vm.setQuery(it)
    }
    Column(
        Modifier
            .width(width)
            .fillMaxHeight()
            .padding(start = spacing.tvSafeHorizontal, bottom = spacing.tvSafeVertical)
            .onFocusChanged { if (it.hasFocus) focus.inResults = false },
    ) {
        SearchFieldRow(query, type, focus.keyboard.fieldFocus, focus.keyboard.topRowKeyFocus, ways.top, rtl, Modifier.fillMaxWidth())
        Spacer(Modifier.height(spacing.md))
        SearchOnScreenKeyboard(
            layout = layout.layout,
            onKey = { type(SearchQueryEditor.apply(vm.query.value, it)) },
            onOpenLayoutPicker = layout::openPicker,
            targets = focus.keyboard,
            focusToResultsTop = ways.top,
            focusToResultsBody = ways.body,
            uiIsRtl = rtl,
        )
        Spacer(Modifier.height(spacing.lg))
        Box(Modifier.weight(1f)) { info() }
    }
    layout.Picker(focus.keyboard)
}

/** The words about the focused card, or the first one, in what room the keyboard leaves. Reads the focus on its own. */
@Composable
private fun SearchInfo(page: SearchPage, browsing: CardRowsState, cards: TitleCards, now: State<Long>) {
    val focused = browsing.focusedKey
    val item = remember(page, focused) {
        val all = page.rows.flatMap { it.items }
        if (focused == SEE_ALL_FOCUS_KEY) null else all.firstOrNull { it.key == focused } ?: all.firstOrNull()
    }
    val rested = rememberRestedTitle(item?.key, item, firstAtOnce = true) ?: return
    val lines = rememberHeroLines()
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val overview = (MAX_OVERVIEW_LINES downTo 0).firstOrNull { libraryInfoHeight(lines, it) <= maxHeight.value } ?: return@BoxWithConstraints
        key(rested.key) { LibraryInfo(titleCardContent(rested.card, cards, now), overview) }
    }
}
