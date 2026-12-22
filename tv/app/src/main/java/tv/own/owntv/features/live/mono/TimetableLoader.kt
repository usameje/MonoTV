package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.GuidePlausibility

/** What the timetable reads. */
internal interface TimetableReads {
    suspend fun channels(ids: List<Long>): List<ChannelEntity>

    /** The stored guide of all of [channels], in one read. */
    suspend fun guide(channels: List<ChannelEntity>, window: TimeWindow): Map<Long, List<EpgProgrammeEntity>>

    /** One channel's guide with the provider's own short one after it: a network request. */
    suspend fun withShortGuide(channel: ChannelEntity, window: TimeWindow): List<EpgProgrammeEntity>
}

/** One channel as far as it is read. Only its own row looks at it. */
@Stable
internal class TimetableRow(val id: Long) {
    var channel by mutableStateOf<ChannelEntity?>(null)

    /** Null until its guide was read. */
    var cells by mutableStateOf<List<TimetableCell>?>(null)

    /** The [TimetableLoader.turn] its channel was read in, its guide was, and its short guide was asked in. */
    var channelIn = NEVER
    var readIn = NEVER
    var askedIn = NEVER

    /** The time its guide was read for. */
    var window: TimeWindow? = null

    private companion object {
        const val NEVER = -1
    }
}

/** The rows on screen: the places [first] to [last] of [ids]. */
internal data class RowsOnScreen(val ids: LongArray, val first: Int, val last: Int, val turn: Int, val window: TimeWindow) {
    fun reach(rows: Int): List<Long> =
        if (ids.isEmpty() || last < first) emptyList()
        else ids.asList().subList((first - rows).coerceIn(0, ids.size), (last + 1 + rows).coerceIn(0, ids.size))

    // The array is kept from one list to the next, so its identity says enough.
    override fun equals(other: Any?): Boolean = other is RowsOnScreen && ids === other.ids && first == other.first &&
        last == other.last && turn == other.turn && window == other.window

    override fun hashCode(): Int = ((System.identityHashCode(ids) * 31 + first) * 31 + last) * 31 + turn
}

/**
 * Reads the channels and the guide of the rows on screen. The names come as soon as a row comes near, the guide
 * once scrolling has stopped: one read for all rows that need it, never one per row. Used on the main thread.
 */
@Stable
internal class TimetableLoader(private val reads: TimetableReads, private val settleMs: Long = SETTLE_MS) {
    private val rows = object : LinkedHashMap<Long, TimetableRow>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, TimetableRow>): Boolean = size > KEPT
    }

    /** Counts up when what was read is no longer sure: another list, a new guide, another day. */
    var turn by mutableIntStateOf(0)
        private set

    /** Everything is read again as it comes on screen; until then the rows keep what they show. */
    fun again() { turn++ }

    /** Another profile's names and guides are nobody's business any more. */
    fun clear() {
        rows.clear()
        turn++
    }

    fun row(id: Long): TimetableRow = rows.getOrPut(id) { TimetableRow(id) }

    fun peek(id: Long): TimetableRow? = rows[id]

    /** Keeps the rows [onScreen] filled. */
    suspend fun follow(onScreen: Flow<RowsOnScreen>) = onScreen.distinctUntilChanged().collectLatest { shown ->
        readChannels(shown)
        delay(settleMs)
        val due = shown.reach(NEAR).map(::row).filter { it.readIn != shown.turn || it.window != shown.window }
        val channels = due.mapNotNull { it.channel }
        if (channels.isEmpty()) return@collectLatest
        val guide = reads.guide(channels, shown.window)
        val cells = withContext(Dispatchers.Default) { channels.associate { it.id to cellsOf(guide[it.id].orEmpty(), shown.window) } }
        for (row in due) {
            row.take(cells[row.id] ?: continue, shown.turn, shown.window)
            // A short guide it had is gone with this, and may be asked for again.
            row.askedIn = shown.turn - 1
        }
    }

    /** Keeps the cards [onScreen] filled: they have no guide to read. */
    suspend fun followCards(onScreen: Flow<RowsOnScreen>) = onScreen.distinctUntilChanged().collectLatest(::readChannels)

    /**
     * The focused row after its rest: when its stored guide has ended, the provider's short one. Once for each
     * turn, and for no other row.
     */
    suspend fun fillFocused(id: Long, window: TimeWindow, nowMs: Long) {
        val row = peek(id) ?: return
        val channel = row.channel ?: return
        val cells = row.cells ?: return
        val now = turn
        if (row.askedIn == now || (cells.lastOrNull { it.programme != null }?.to ?: 0L) > nowMs) return
        row.askedIn = now
        val found = reads.withShortGuide(channel, window)
        if (found.isNotEmpty() && turn == now) row.take(withContext(Dispatchers.Default) { cellsOf(found, window) }, now, window)
    }

    private suspend fun readChannels(shown: RowsOnScreen) {
        if (shown.reach(NEAR).none { row(it).stale(shown.turn) }) return
        // One read for a few screens, so a held key does not read at every row.
        val wanted = shown.reach(AHEAD).filter { row(it).stale(shown.turn) }
        val found = reads.channels(wanted).associateBy { it.id }
        for (id in wanted) row(id).let { row -> found[id]?.let { row.channel = it }; row.channelIn = shown.turn }
    }

    private fun TimetableRow.stale(turn: Int) = channel == null || channelIn != turn

    private fun TimetableRow.take(cells: List<TimetableCell>, turn: Int, window: TimeWindow) {
        if (this.cells != cells) this.cells = cells
        this.window = window
        readIn = turn
    }

    private fun cellsOf(programmes: List<EpgProgrammeEntity>, window: TimeWindow) =
        timetableCells(programmes.filter(GuidePlausibility::believable), window)

    private companion object {
        const val SETTLE_MS = 150L
        const val NEAR = 4
        const val AHEAD = 20

        /** More than one read ahead needs, few enough to keep. */
        const val KEPT = 160
    }
}
