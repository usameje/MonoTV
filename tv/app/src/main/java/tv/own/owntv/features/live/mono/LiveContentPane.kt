package tv.own.owntv.features.live.mono

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FOCUS_ROOM
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The chosen list's name. */
@Composable
internal fun selectedLabel(state: LivePageState): CategoryLabel {
    val items by state.liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by state.liveVm.selectedKey.collectAsStateWithLifecycle()
    return items.firstOrNull { it.key == selectedKey }?.let { monoCategoryLabel(it) } ?: CategoryLabel(stringResource(R.string.content_category_all_channels))
}

/** The cards of the chosen list, or what stands in their place. */
@Composable
internal fun LiveContentArea(state: LivePageState, modifier: Modifier) {
    val liveVm = state.liveVm
    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()
    val noPlaylist by liveVm.noPlaylist.collectAsStateWithLifecycle()
    val rows = rememberLiveRows(liveVm, selectedKey, state.fit.columns)
    val content = LiveContent.of(noPlaylist, sealed, rows.count, rows.loading)
    SideEffect {
        state.content = content
        state.contentKey = selectedKey
    }
    LiveCards(state, state.listed, rows, content, modifier) { LivePageMessage(state, content, selectedKey) }
}

/** The grid of [deck] with [rows], or the [message] in its place. */
@Composable
internal fun LiveCards(state: LivePageState, deck: LiveDeck, rows: LiveRows, content: LiveContent, modifier: Modifier, message: @Composable () -> Unit) {
    SideEffect { deck.port.rows = rows }
    // Off screen nothing waits for these rows: on the way back focus asks for those drawn then.
    DisposableEffect(deck, rows) { onDispose { if (deck.port.rows === rows) deck.port.rows = null } }
    ListChangeEffect(state, deck, rows)
    ListFollowEffect(state, deck, rows)
    LiveNowInfoEffect(state.liveVm, rows, deck.slot)
    BoxWithConstraints(modifier) {
        val gap = MonoThemeTokens.spacing.lg
        val measures = with(LocalDensity.current) {
            CardRows(constraints.maxHeight.toFloat(), CardSizes.liveChannelHeight.toPx(), gap.toPx(), GRID_TOP.toPx(), FOCUS_ROOM.toPx())
        }
        when (content) {
            LiveContent.CARDS -> LiveChannelGrid(rows, deck.slot, state.fit, measures, rememberChPaging(), state.exits, Modifier.fillMaxSize())
            LiveContent.LOADING -> LiveGridSkeleton(state.fit, measures.whole)
            else -> message()
        }
    }
}

/** What stands in the place of the cards or the timetable. */
@Composable
internal fun LivePageMessage(state: LivePageState, content: LiveContent, list: LiveKey) = LiveStateMessage(
    content = content,
    list = list,
    category = monoCategoryText(selectedLabel(state)),
    query = state.page.search.query,
    button = state.stateButton,
    exits = state.messageExits,
    onEnterPin = state::enterPin,
    onSearch = { state.overlay.searchOpen = true },
    onAddPlaylist = { state.host.onAddPlaylist() },
    onCategories = state::pickFromButton,
)

/** Another list starts at its own place, and the card focus is on is remembered for the way back. */
@Composable
private fun ListChangeEffect(state: LivePageState, deck: LiveDeck, rows: LiveRows) {
    var shown by remember(state) { mutableStateOf(rows.key) }
    LaunchedEffect(rows.key) {
        if (rows.key == shown) return@LaunchedEffect
        shown = rows.key
        deck.listChanged(rows.key)
        runCatching { deck.cards.grid.scrollToItem(state.page.memory.at(rows.key)?.index ?: 0) }
    }
    LaunchedEffect(rows, deck) {
        snapshotFlow { deck.cards.latest }.collect { focus ->
            if (focus != null && rows.at(deck.cards.index)?.id == focus.channel.id) {
                state.page.memory.note(rows.key, focus.channel.id, deck.cards.index)
            }
        }
    }
    LaunchedEffect(rows.key, rows.count > 0) { if (rows.count > 0) LivePerf.rowsShown(rows.key, rows.count) }
}

/**
 * The same list changed, by a move, a hidden channel or a sync: focus stays with its channel, and goes to the card
 * now in its place when the channel is gone.
 */
@Composable
private fun ListFollowEffect(state: LivePageState, deck: LiveDeck, rows: LiveRows) {
    val loaded = rows.channels.itemSnapshotList
    val cards = deck.cards
    // Asked before the new cards are drawn: one that is gone takes the focus with it.
    val had = remember(deck, loaded) { cards.inGrid }
    LaunchedEffect(state, deck, loaded) {
        val left = cards.latest?.channel?.id ?: return@LaunchedEffect
        if (state.page.memory.at(rows.key)?.channelId != left) return@LaunchedEffect
        if (rows.count == 0) {
            if (!had || cards.entering != null) return@LaunchedEffect
            // The last channel went: only the whole answer tells where focus can go.
            if (snapshotFlow { state.content }.first { it != LiveContent.LOADING }.hasNoChannel) {
                cards.inGrid = false
                state.enterCards()
            }
            return@LaunchedEffect
        }
        val to = followInGrid(LiveSpot(left, cards.index), deck.moved, rows.count, { rows.at(it)?.id }, rows::indexOf) ?: return@LaunchedEffect
        deck.moved = null
        if (to.channelId != null && rows.at(to.index)?.id == to.channelId) cards.movedTo(to.index)
        state.page.memory.note(rows.key, left, to.index)
        if (had && cards.entering == null && !state.overlay.hasAnyModal) state.enter(to)
    }
}
