package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import kotlinx.coroutines.flow.map
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveHomeRow

/** Answers [LiveHomeFocus.entering]: to the card used last once the rows are there, else to the message's button or the pill. */
@Composable
internal fun EnterHomeEffect(state: LivePageState) {
    val focus = state.home
    val home = state.page.home
    val rows = home.rows
    LaunchedEffect(state, focus.entering, rows, state.content) {
        if (!focus.entering || (rows == null && !state.content.hasButton)) return@LaunchedEffect
        // The rows, or the message in their place, are drawn first.
        withFrameNanos { }
        // The answer before was still about the list that was left.
        if (focus.entering && home.rows == null && !state.content.hasButton) return@LaunchedEffect
        val entered = if (state.content.hasButton) state.ask(state.stateButton) else focus.arrive()
        focus.entering = false
        if (!entered) state.stayInPills()
        if (state.calls.restoreFocus) state.calls.onRestored()
    }
}

/** Back from the player: the channel watched last when it is in the row that was left, else the card that was left. */
@Composable
internal fun HomeAfterPlayerEffect(state: LivePageState) {
    val home = state.page.home
    val ready = home.rows != null || state.content.hasButton
    LaunchedEffect(state, state.calls.restoreFocus, ready) {
        if (!state.calls.restoreFocus || !ready) return@LaunchedEffect
        home.memory.played(home.rows.orEmpty(), state.liveVm.previewChannel.value?.id)
        state.home.entering = true
    }
}

/** A row that changes under the focus keeps it, on the same channel or the one now in its place; the other rows show their own card. */
@Composable
internal fun HomeRowsChangeEffect(state: LivePageState, rows: List<LiveHomeRow>) {
    val focus = state.home
    val memory = state.page.home.memory
    // Asked before the new rows are drawn: a card that is gone takes the focus with it.
    val back = remember(state, rows) { focus.inRows to memory.place(rows) }
    LaunchedEffect(state, rows) {
        val (had, to) = back
        if (had) focus.rowsChanged(to)
        val here = to?.row.takeIf { had }
        rows.forEachIndexed { at, row -> if (at != here) focus.row(row).state.requestScrollToItem(memory.cardIn(row)) }
    }
}

/** What is on now, for the cards on screen of all rows: one read when scrolling stops and one each minute. */
@Composable
internal fun HomeNowInfoEffect(state: LivePageState) {
    val focus = state.home
    LaunchedEffect(state) {
        readNowInfo(
            visible = snapshotFlow {
                val rows = state.page.home.rows.orEmpty()
                focus.list.layoutInfo.visibleItemsInfo.mapNotNull { rows.getOrNull(it.index) }
                    .map { row -> row to focus.row(row).state.layoutInfo.visibleItemsInfo.map { it.index } }
            }.map { shown -> shown.flatMap { (row, cards) -> cards.mapNotNull(row.channels::getOrNull) }.distinctBy { it.id } },
            minute = snapshotFlow { state.slot.now.value },
            ensure = state.liveVm::ensureNowPlaying,
            refresh = state.liveVm::refreshNowPlaying,
        )
    }
}

/** The channel focus will enter on Home, before it was there. */
internal fun LivePageState.homeCandidate(): ChannelEntity? {
    val rows = page.home.rows.orEmpty()
    val place = page.home.memory.place(rows) ?: return null
    val row = rows[place.row]
    val played = liveVm.previewChannel.value?.id.takeIf { calls.restoreFocus }
    return row.channels.firstOrNull { it.id == played } ?: row.channels.getOrNull(place.card) ?: row.channels.lastOrNull()
}
