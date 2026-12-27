package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.withContext
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.GuidePlausibility
import tv.own.owntv.core.live.SHORT_GUIDE_KEPT_MS

/** What the timetable reads. */
internal interface TimetableReads {
    suspend fun channels(ids: List<Long>): List<ChannelEntity>

    /** The stored guide of all of [channels], in one read. */
    suspend fun guide(channels: List<ChannelEntity>, window: TimeWindow): Map<Long, List<EpgProgrammeEntity>>

    /** One channel's guide with the provider's own short one after it: a network request. */
    suspend fun withShortGuide(channel: ChannelEntity, window: TimeWindow): List<EpgProgrammeEntity>

    /** Whether a channel's provider can still fill its row; asks no provider. */
    suspend fun mayFill(): (ChannelEntity) -> Boolean
}

/** One channel as far as it is read. Only its own row looks at it. */
@Stable
internal class TimetableRow(val id: Long) {
    var channel by mutableStateOf<ChannelEntity?>(null)

    /** Null until its guide was read. */
    var cells by mutableStateOf<List<TimetableCell>?>(null)

    /** Neither the stored guide nor its provider has a programme for it. Not said while one of them may still have. */
    var noGuide by mutableStateOf(false)

    /** The [TimetableLoader.turn] its channel was read in, and its guide was. */
    var channelIn = NEVER
    var readIn = NEVER

    /** Its guide as its provider completed it, and when it did; 0 when it is to be asked again. */
    var short: List<EpgProgrammeEntity> = emptyList()
    var askedAt = 0L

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
 * once scrolling has stopped: one read for all rows that need it, never one per row. The providers' short guides
 * come last, for the rows on screen alone and one after the other ([followShort]). Used on the main thread.
 */
@Stable
internal class TimetableLoader(private val reads: TimetableReads, private val settleMs: Long = SETTLE_MS, private val restMs: Long = REST_MS) {
    private val rows = object : LinkedHashMap<Long, TimetableRow>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: Map.Entry<Long, TimetableRow>): Boolean = size > KEPT
    }

    /** The rows on screen once their stored guide is there; null while they move. */
    private val settled = MutableStateFlow<RowsOnScreen?>(null)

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
        settled.value = null
        readChannels(shown)
        delay(settleMs)
        readGuide(shown)
        settled.value = shown
    }

    private suspend fun readGuide(shown: RowsOnScreen) {
        val due = shown.reach(NEAR).map(::row).filter { it.readIn != shown.turn || it.window != shown.window }
        val channels = due.mapNotNull { it.channel }
        if (channels.isEmpty()) return
        val guide = reads.guide(channels, shown.window)
        // A short guide on show goes on after the stored one, so the row is not blank until its provider was asked again.
        val short = due.associate { it.id to it.short }
        val cells = withContext(Dispatchers.Default) {
            channels.associate { it.id to cellsOf(guide[it.id].orEmpty().goingOnWith(short[it.id].orEmpty()), shown.window) }
        }
        val mayFill = reads.mayFill()
        for (row in due) {
            val read = cells[row.id] ?: continue
            if (row.readIn != shown.turn) row.askedAt = 0
            row.take(read, shown.turn, shown.window)
            // One that is read again goes on saying it until there is something.
            row.noGuide = read.noProgramme() && (row.noGuide || row.channel?.let(mayFill) != true)
        }
    }

    /**
     * The rows on screen whose stored guide has ended or never was: their providers' short ones, once the rows rest.
     * One request at a time and for no other row; what is not answered when the rows move is given up. A row that
     * was asked is left alone for as long as the answer is kept.
     */
    suspend fun followShort(nowMs: () -> Long): Unit = settled.collectLatest { shown ->
        if (shown == null) return@collectLatest
        delay(restMs)
        for (id in shown.reach(0)) fillShort(row(id), shown, nowMs())
    }

    private suspend fun fillShort(row: TimetableRow, shown: RowsOnScreen, nowMs: Long) {
        val channel = row.channel ?: return
        val cells = row.cells ?: return
        if (nowMs - row.askedAt < SHORT_GUIDE_KEPT_MS) return
        val goesOn = (cells.lastOrNull { it.programme != null }?.to ?: 0L) > nowMs
        // One from before is asked for again: the channel's guide or its clock may have been changed since.
        if (goesOn && (row.short.isEmpty() || row.askedAt != 0L)) return
        val found = reads.withShortGuide(channel, shown.window)
        val read = withContext(Dispatchers.Default) { cellsOf(found, shown.window) }
        // Only now it counts as asked: a row given up on the way is asked again when it is back.
        row.short = found
        row.askedAt = nowMs
        row.take(read, shown.turn, shown.window)
        row.noGuide = read.noProgramme()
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

    private fun List<TimetableCell>.noProgramme() = none { it.programme != null }

    private fun cellsOf(programmes: List<EpgProgrammeEntity>, window: TimeWindow) =
        timetableCells(programmes.filter(GuidePlausibility::believable), window)

    private fun List<EpgProgrammeEntity>.goingOnWith(short: List<EpgProgrammeEntity>): List<EpgProgrammeEntity> {
        if (short.isEmpty()) return this
        val end = filter(GuidePlausibility::believable).maxOfOrNull { it.stopMs } ?: 0L
        return this + short.filter { it.startMs >= end }
    }

    private companion object {
        const val SETTLE_MS = 150L

        /** How long the rows rest before a provider is asked. */
        const val REST_MS = 500L
        const val NEAR = 4
        const val AHEAD = 20

        /** More than one read ahead needs, few enough to keep. */
        const val KEPT = 160
    }
}
