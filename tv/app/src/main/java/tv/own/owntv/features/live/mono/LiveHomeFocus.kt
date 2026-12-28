package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveAsks
import tv.own.owntv.core.live.LiveHomeRow
import tv.own.owntv.core.live.LiveHomeRows
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem

/** The card after the last channel of a row with [LiveHomeRow.more], in the place of a channel's id. */
internal const val SEE_ALL_CARD = -1L

/** A card of Home: the row and the place in it, `See all` after the channels. */
internal data class HomePlace(val row: Int, val card: Int)

/** The place of the row's last card: `See all` when there are more channels, else the last channel. */
internal val LiveHomeRow.lastCard: Int get() = (if (more) channels.size else channels.lastIndex).coerceAtLeast(0)

/** Where a key leads on Home. */
internal sealed interface HomeStep {
    data class To(val place: HomePlace) : HomeStep

    /** Up from the first row. */
    data object Above : HomeStep

    /** To the start from the first card. */
    data object Start : HomeStep
    data object Stay : HomeStep
}

/** The last row focus was in, and the last card of each row: by channel, so a row that changed still has it. Up and Down start a row anew. */
internal class LiveHomeMemory {
    private var row: LiveKey? = null
    private var rowAt = 0
    private val cards = HashMap<LiveKey, LiveSpot>()

    /** The list whose row focus is or was in. */
    val list: LiveKey? get() = row

    fun note(rows: List<LiveHomeRow>, key: LiveKey, card: Int) {
        val at = rows.indexOfFirst { it.key == key }.takeIf { it >= 0 } ?: return
        row = key
        rowAt = at
        cards[key] = LiveSpot(rows[at].channels.getOrNull(card)?.id ?: SEE_ALL_CARD, card)
    }

    /** Back from the player: on the channel watched last ([playedId]) when it is in the row that was left. */
    fun played(rows: List<LiveHomeRow>, playedId: Long?) {
        val left = rows.firstOrNull { it.key == row } ?: return
        val at = left.channels.indexOfFirst { it.id == playedId }
        if (at >= 0) note(rows, left.key, at)
    }

    /** The card focus comes back to in [row]: the one used last, or the one now in its place; the last channel for a `See all` that is gone. */
    fun cardIn(row: LiveHomeRow): Int {
        val spot = cards[row.key] ?: return 0
        if (spot.channelId == SEE_ALL_CARD) return row.lastCard
        return row.channels.indexOfFirst { it.id == spot.channelId }.takeIf { it >= 0 } ?: spot.index.coerceIn(0, row.channels.lastIndex.coerceAtLeast(0))
    }

    /** The card focus comes back to; null without rows. */
    fun place(rows: List<LiveHomeRow>): HomePlace? {
        if (rows.isEmpty()) return null
        val at = rows.indexOfFirst { it.key == row }.takeIf { it >= 0 } ?: rowAt.coerceAtMost(rows.lastIndex)
        return HomePlace(at, cardIn(rows[at]))
    }

    /** Down into the rows: the row focus was in starts at its first card. */
    fun restartRow() { row?.let(cards::remove) }

    /** One step from [from]. Up and down go to the first card of the next row. */
    fun step(rows: List<LiveHomeRow>, from: HomePlace, move: GridMove): HomeStep = when (move) {
        GridMove.UP -> if (from.row == 0) HomeStep.Above else HomeStep.To(HomePlace(from.row - 1, 0))
        GridMove.DOWN -> if (from.row >= rows.lastIndex) HomeStep.Stay else HomeStep.To(HomePlace(from.row + 1, 0))
        GridMove.START -> if (from.card == 0) HomeStep.Start else HomeStep.To(from.copy(card = from.card - 1))
        GridMove.END -> if (from.card >= rows[from.row].lastCard) HomeStep.Stay else HomeStep.To(from.copy(card = from.card + 1))
    }

    fun clear() {
        row = null
        rowAt = 0
        cards.clear()
    }
}

/** [rows] without locked lists and without channels of [sealed] categories. */
internal fun closedRows(rows: List<LiveHomeRow>, rail: List<LiveRailItem>, sealed: Set<Long>): List<LiveHomeRow> {
    val locked = rail.filter { it.locked }.mapTo(HashSet()) { it.key }
    return rows.filterNot { it.key in locked }.mapNotNull { row ->
        if (row.channels.none { it.categoryId in sealed }) row
        else row.copy(channels = row.channels.filterNot { it.categoryId in sealed }).takeIf { it.channels.isNotEmpty() }
    }
}

/** The rows of Home, kept while the page is off screen. */
@Stable
internal class LiveHome(private val reader: LiveHomeRows) {
    /** Null until they were read once. */
    var rows by mutableStateOf<List<LiveHomeRow>?>(null)
        private set
    val memory = LiveHomeMemory()

    /** Keeps the rows as the lists are. Nothing of a locked category is in them, also while the PIN has it open. */
    suspend fun follow(asks: Flow<LiveAsks>, rail: Flow<List<LiveRailItem>>) {
        val lists = rail.map { items ->
            val open = items.filterNot { it.locked }
            open.map { it.key } to open.filter { it.favourite }.map { it.key }
        }.distinctUntilChanged()
        combine(asks.map { it.allClosed() }.distinctUntilChanged(), lists, ::Pair).collectLatest { (ask, open) ->
            val (there, favourites) = open
            if (ask.profileId >= 0) reader.of(ask, there, System.currentTimeMillis(), favourites).collect { rows = it }
        }
    }

    /** Back on Home: what was closed meanwhile is gone before the rows are read again. */
    fun close(rail: List<LiveRailItem>, sealed: Set<Long>) { rows = rows?.let { closedRows(it, rail, sealed) } }

    /** Another profile. */
    fun clear() {
        rows = null
        memory.clear()
    }
}

/** One row's cards: where each takes its focus, and how far the row is scrolled. */
@Stable
internal class HomeRowFocus(val state: LazyListState, private val onFocused: (Int, ChannelEntity?) -> Unit) : CardPlace {
    private val cards = HashMap<Int, FocusRequester>()

    override fun requester(index: Int): FocusRequester = cards.getOrPut(index) { FocusRequester() }

    override fun focused(index: Int, channel: ChannelEntity) = onFocused(index, channel)

    fun seeAllFocused(index: Int) = onFocused(index, null)
}

/** Where focus is on Home while it is on screen. Like [LiveCardsFocus], read by no card while it draws. */
@Stable
internal class LiveHomeFocus(private val home: LiveHome, private val scope: CoroutineScope) {
    private val rows: List<LiveHomeRow> get() = home.rows.orEmpty()
    private val rowsFocus = HashMap<LiveKey, HomeRowFocus>()
    val list = LazyListState(home.memory.place(rows)?.row ?: 0)

    /** Focus is in the rows. */
    var inRows = false

    /** The channel focus came to last. */
    var latest by mutableStateOf<CardFocus?>(null)
        private set

    /** Focus should go into the rows as soon as they are there. */
    var entering by mutableStateOf(false)

    /** The card focus is on, or was on last, among the rows of that moment. */
    private var at: HomePlace? = null
    private var step: Job? = null

    /** The card a step is on its way to; a held key goes on from there. */
    private var pending: HomePlace? = null
    private var turn = 0

    fun row(row: LiveHomeRow): HomeRowFocus = rowsFocus.getOrPut(row.key) {
        HomeRowFocus(LazyListState(home.memory.cardIn(row))) { card, channel ->
            home.memory.note(rows, row.key, card)
            at = home.memory.place(rows)
            if (channel != null) latest = CardFocus(channel, ++turn)
        }
    }

    /** The row focus is or was in, when it has [channel]. */
    fun rowOf(channel: ChannelEntity): LiveHomeRow? =
        rows.firstOrNull { it.key == home.memory.list }?.takeIf { row -> row.channels.any { it.id == channel.id } }

    /** The channel under the focus; null on `See all`. */
    fun channel(): ChannelEntity? = home.memory.place(rows)?.let { rows[it.row].channels.getOrNull(it.card) }

    /** Which row focus is in, or on its way to. */
    fun rowAt(): Int = (pending ?: home.memory.place(rows))?.row ?: 0

    /** Where the focused card stands: its middle as a share of the row's width from the start side. */
    fun share(): Float {
        val place = home.memory.place(rows) ?: return 0f
        val info = row(rows[place.row]).state.layoutInfo
        val card = info.visibleItemsInfo.firstOrNull { it.index == place.card } ?: return 0f
        return (card.offset - info.viewportStartOffset + card.size / 2f) / (info.viewportEndOffset - info.viewportStartOffset).coerceAtLeast(1)
    }

    fun move(move: GridMove, exits: LiveStateExits) {
        val from = pending ?: home.memory.place(rows) ?: return
        when (val next = home.memory.step(rows, from, move)) {
            is HomeStep.To -> go(next.place)
            HomeStep.Above -> exits.above()
            HomeStep.Start -> exits.start()
            HomeStep.Stay -> Unit
        }
    }

    /** CH+ and CH-: as with Up and Down. */
    fun toRow(index: Int) { if (index in rows.indices) go(HomePlace(index, 0)) }

    /** Focus goes elsewhere: nothing on its way may bring it back. */
    fun leave() {
        step?.cancel()
        pending = null
        entering = false
    }

    /**
     * The rows changed while focus was in them, and it belongs on [to] now. A card that is gone took the focus with
     * it, and one that moved may be out of sight.
     */
    fun rowsChanged(to: HomePlace?) {
        if (to != null && to == at && inRows) return
        if (to != null) home.memory.note(rows, rows[to.row].key, to.card)
        entering = true
    }

    /** Focus to the card used last, with its row at the top; false when that did not work out. */
    suspend fun arrive(): Boolean {
        val to = home.memory.place(rows) ?: return false
        step?.cancel()
        pending = null
        return settle(to)
    }

    private fun go(to: HomePlace) {
        step?.cancel()
        // The row above stands outside the page: a small push draws it, so focus need not wait for a frame.
        if (!showsRow(to.row)) list.layoutInfo.visibleItemsInfo.firstOrNull()?.let { list.dispatchRawDelta(if (to.row < it.index) -PUSH else PUSH) }
        val here = shows(to) && request(to)
        pending = if (here) null else to
        if (!here) step = scope.launch { settle(to); pending = null }
    }

    private suspend fun settle(to: HomePlace): Boolean {
        repeat(2) {
            val row = rows.getOrNull(to.row)?.let(::row) ?: return false
            list.scrollToItem(to.row)
            withTimeoutOrNull(PLACE_TIMEOUT_MS) {
                row.state.scrollToItem(to.card)
                snapshotFlow { shows(to) }.first { it }
            }
            withFrameNanos { }
            if (shows(to) && request(to)) return true
        }
        return false
    }

    private fun request(to: HomePlace): Boolean {
        val row = rows.getOrNull(to.row) ?: return false
        return runCatching { row(row).requester(to.card).requestFocus() }.getOrDefault(false)
    }

    private fun showsRow(row: Int): Boolean = list.layoutInfo.visibleItemsInfo.any { it.index == row }

    private fun shows(to: HomePlace): Boolean =
        showsRow(to.row) && rows.getOrNull(to.row)?.let { row -> row(row).state.layoutInfo.visibleItemsInfo.any { it.index == to.card } } == true

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L

        /** In pixels: less than any gap, and enough for the next row to be drawn. */
        const val PUSH = 2f
    }
}
