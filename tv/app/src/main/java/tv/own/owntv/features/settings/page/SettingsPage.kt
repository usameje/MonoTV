package tv.own.owntv.features.settings.page

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.library.libraryPageStart
import tv.own.owntv.features.library.onUpKey
import tv.own.owntv.features.library.rememberLibraryTop
import tv.own.owntv.features.library.successorOf
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.MonoPageHeading
import tv.own.owntv.ui.components.mono.SIDE_MENU_WIDTH
import tv.own.owntv.ui.components.mono.SideMenu
import tv.own.owntv.ui.components.mono.SideMenuItem
import tv.own.owntv.ui.components.mono.hintBarPlace
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.components.mono.towardsStart
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.settings.mono.MonoSettingsSearchField

private val CARDS_WIDTH = 480.dp
private val EXPLANATION_WIDTH = MonoSidePanelDefaults.SettledAsideWidth

/** How long the page waits for the row it came from before it takes the first one. */
private const val ROW_FRAMES = 20

/**
 * Settings: the places in a menu at the start side, the open one's rows in cards beside it, and at the end side what
 * the row with the focus does. [cardsOf] gives a place's rows, for the page and for the search alike.
 */
@Composable
internal fun SettingsPage(
    state: SettingsPageState,
    cardsOf: @Composable (SettingsPlace) -> List<SettingsCard>,
    onFocusBar: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    /** The page's own way in for the shell; false while there is nothing to focus. */
    onEntryHook: ((() -> Boolean)?) -> Unit = {},
    places: List<SettingsPlace> = SettingsPlace.entries,
    /** The profile over the menu. */
    who: SettingsWho? = null,
) {
    val cards = if (state.place == SettingsPlace.SEARCH) searchCards(state.query, cardsOf) else cardsOf(state.place)
    val rows = cards.flatMap { it.rows }
    var rowsFocused by remember { mutableStateOf(false) }
    // From the rows to the menu, and from there out: one step at a time.
    BackHandler { if (!rowsFocused || !runCatching { state.menu.requestFocus() }.getOrDefault(false)) onBack() }
    MenuFocus(state)
    RowFocus(state, rows.map { it.key })
    androidx.compose.runtime.DisposableEffect(Unit) {
        onEntryHook { enterPage(state) }
        onDispose { onEntryHook(null) }
    }
    val explained = if (rowsFocused || state.sheet != null) rows.firstOrNull { it.key == state.row } else null
    SettingsFrame(explained, modifier, menu = { SettingsMenu(state, places, who, onFocusBar) }) { place ->
        SettingsColumn(state, cards, onFocusBar, place.onFocusChanged { rowsFocused = it.hasFocus })
    }
}

/** A menu at the start side, a column of rows beside it, what the focused one does at the end side, and the hint for OK. */
@Composable
internal fun SettingsFrame(explained: SettingsRow?, modifier: Modifier, menu: @Composable () -> Unit, column: @Composable (Modifier) -> Unit) =
    SettingsFrame(modifier, menu, explained?.let { row -> { SettingsExplanation(row) } }, column)

@Composable
internal fun SettingsFrame(
    modifier: Modifier,
    menu: @Composable () -> Unit,
    explanation: (@Composable () -> Unit)?,
    column: @Composable (Modifier) -> Unit,
) {
    val hints = remember { MonoHintState() }
    CompositionLocalProvider(LocalMonoHint provides hints) {
        BoxWithConstraints(modifier.fillMaxSize()) {
            val spacing = MonoThemeTokens.spacing
            val room = maxWidth - libraryPageStart - spacing.tvSafeHorizontal
            val wide = room >= CARDS_WIDTH * 0.75f + spacing.xxl + EXPLANATION_WIDTH
            menu()
            Row(
                Modifier
                    .padding(start = libraryPageStart, end = spacing.tvSafeHorizontal, top = rememberLibraryTop(), bottom = rememberHintRoom())
                    .fillMaxSize(),
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                column(Modifier.weight(1f, fill = false).widthIn(max = CARDS_WIDTH).fillMaxHeight())
                if (wide) {
                    Box(Modifier.padding(start = spacing.xxl, top = MonoListRhythm.TitleInk).width(EXPLANATION_WIDTH).fillMaxHeight()) {
                        explanation?.invoke()
                    }
                }
            }
            MonoHintBar(hints.hint, Modifier.align(Alignment.BottomEnd).hintBarPlace())
        }
    }
}

/** Into the rows when the user was there, else on the open place in the menu. */
private fun enterPage(state: SettingsPageState): Boolean {
    if (state.wantsRows || state.sheet != null) return true
    val row = state.row
    if (state.inRows && row != null && state.focus(row)) return true
    return runCatching { state.menu.requestFocus() }.getOrDefault(false)
}

/** Settings was just opened: the focus goes on the open place in the menu. */
@Composable
private fun MenuFocus(state: SettingsPageState) = LaunchedEffect(Unit) {
    repeat(ROW_FRAMES) {
        if (!state.wantsMenu || state.wantsRows) return@LaunchedEffect
        withFrameNanos { }
        if (runCatching { state.menu.requestFocus() }.getOrDefault(false)) state.wantsMenu = false
    }
}

/** Brings the focus into the rows when the page wants it there, and to a neighbour when its row goes away. */
@Composable
private fun RowFocus(state: SettingsPageState, keys: List<String>) {
    val overlay = state.sheet != null || state.sub != null
    LaunchedEffect(state.wantsRows, state.place, keys, overlay) {
        if (!state.wantsRows || overlay) return@LaunchedEffect
        repeat(ROW_FRAMES) {
            withFrameNanos { }
            val row = state.row
            val entered = when {
                row != null -> row in keys && state.focus(row)
                state.place == SettingsPlace.SEARCH -> runCatching { state.search.requestFocus() }.getOrDefault(false)
                else -> keys.isNotEmpty() && state.focus(keys.first())
            }
            if (entered) {
                state.wantsRows = false
                return@LaunchedEffect
            }
        }
        val fallback = keys.firstOrNull()
        if (fallback == null || !state.focus(fallback)) runCatching { state.menu.requestFocus() }
        state.wantsRows = false
    }
    val before = remember { mutableStateOf(state.place to keys) }
    LaunchedEffect(state.place, keys) {
        val (place, old) = before.value
        before.value = state.place to keys
        val row = state.row ?: return@LaunchedEffect
        if (place != state.place || !state.inRows || state.wantsRows || row !in old || row in keys) return@LaunchedEffect
        val next = successorOf(row, old, keys)
        withFrameNanos { }
        if (next == null || !state.focus(next)) runCatching { state.menu.requestFocus() }
    }
}

@Composable
internal fun SettingsMenu(
    state: SettingsPageState,
    places: List<SettingsPlace>,
    who: SettingsWho?,
    onFocusBar: () -> Unit,
    onInto: (SettingsPlace) -> Unit = state::enter,
) {
    Column(
        // The portrait stands on that height, and its row a little over it.
        Modifier.settingsMenuPlace().offset(y = if (who != null) -MonoThemeTokens.spacing.sm else 0.dp).width(SIDE_MENU_WIDTH).onFocusChanged { if (it.hasFocus) state.inRows = false },
        verticalArrangement = Arrangement.spacedBy(MonoListRhythm.GroupGap),
    ) {
        if (who != null) ProfileRow(who, Modifier.focusRequester(state.header).profileKeys(state, onFocusBar) { onInto(state.place) })
        SideMenu(
            items = places.map { SideMenuItem(it, stringResource(it.title), it.icon) },
            open = state.place,
            openRow = state.menu,
            onOpen = state::show,
            onInto = onInto,
            onUp = { if (who == null || !runCatching { state.header.requestFocus() }.getOrDefault(false)) onFocusBar() },
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}

/** The profile's keys, as an item of the menu has them. */
@Composable
private fun Modifier.profileKeys(state: SettingsPageState, onFocusBar: () -> Unit, onInto: () -> Unit): Modifier {
    val back = towardsStart()
    return onPreviewKeyEvent { e ->
        val action: () -> Unit = when (e.key) {
            Key.DirectionUp -> onFocusBar
            Key.DirectionDown -> ({ runCatching { state.menu.requestFocus() } })
            Key.DirectionLeft -> ({ if (back != FocusDirection.Left) onInto() })
            Key.DirectionRight -> ({ if (back != FocusDirection.Right) onInto() })
            else -> return@onPreviewKeyEvent false
        }
        if (e.type == KeyEventType.KeyDown) action()
        true
    }
}

/** At the start side, from the height the page's title and the explanation start at too. */
@Composable
internal fun Modifier.settingsMenuPlace(): Modifier = this
    .padding(start = MonoThemeTokens.spacing.tvSafeHorizontal, top = rememberLibraryTop() + MonoListRhythm.TitleInk, bottom = MonoListRhythm.ScreenEdge)
    .fillMaxHeight()
    .wrapContentHeight(Alignment.Top)

/** The open place's name over its cards; the search has its field in between. */
@Composable
private fun SettingsColumn(state: SettingsPageState, cards: List<SettingsCard>, onFocusBar: () -> Unit, modifier: Modifier) {
    val back = if (towardsStart() == FocusDirection.Left) Key.DirectionLeft else Key.DirectionRight
    val searching = state.place == SettingsPlace.SEARCH
    Column(
        modifier
            .onFocusChanged { if (it.hasFocus) state.inRows = true }
            .onPreviewKeyEvent { e ->
                if (e.key != back) return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown) runCatching { state.menu.requestFocus() }
                true
            }
            .focusGroup(),
    ) {
        MonoPageHeading(stringResource(state.place.title))
        if (searching) SettingsSearchField(state, onFocusBar)
        if (searching && cards.isEmpty()) {
            if (state.query.isBlank()) {
                SettingsTips()
            } else {
                MonoText(
                    stringResource(R.string.settings_no_settings_match, state.query),
                    style = MonoThemeTokens.typography.body,
                    color = MonoThemeTokens.colors.onSurfaceMuted,
                )
            }
        }
        key(state.place) {
            SettingsCards(
                cards, state, rememberScrollState(),
                onUp = { if (searching) runCatching { state.search.requestFocus() } else onFocusBar() },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SettingsSearchField(state: SettingsPageState, onFocusBar: () -> Unit) {
    MonoSettingsSearchField(
        query = state.query,
        onQueryChange = { state.query = it },
        placeholder = stringResource(R.string.settings_search_empty_hint),
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = MonoListRhythm.GroupGap)
            .onUpKey(onFocusBar)
            .focusRequester(state.search)
            .onFocusChanged { if (it.hasFocus) state.row = null },
    )
}

/** Every place's rows that fit [query], under the place's name. */
@Composable
private fun searchCards(query: String, cardsOf: @Composable (SettingsPlace) -> List<SettingsCard>): List<SettingsCard> {
    if (query.isBlank()) return emptyList()
    return SettingsPlace.groups.mapNotNull { place ->
        val found = settingsMatching(cardsOf(place).flatMap { it.rows }, query)
        if (found.isEmpty()) null else SettingsCard(stringResource(place.title), found)
    }
}
