package tv.own.owntv.features.live.mono

import tv.own.owntv.core.live.LiveKey

/** The card focus was last on in a list: the channel, and its place for when it is gone. */
internal data class LiveSpot(val channelId: Long, val index: Int)

/**
 * Where focus was in each list of the active profile. It outlives the page, so the player, a panel, Back and
 * another tab all come back to the same card.
 */
internal class LiveFocusMemory {
    private val spots = HashMap<LiveKey, LiveSpot>()

    fun note(key: LiveKey, channelId: Long, index: Int) { spots[key] = LiveSpot(channelId, index) }

    fun at(key: LiveKey): LiveSpot? = spots[key]

    /** The list starts over: its first card is next. */
    fun restart(key: LiveKey) { spots.remove(key) }

    /** Another profile. */
    fun clear() = spots.clear()

    /**
     * Back from the player: on the channel watched last ([playedId]) when [indexOf] finds it in this list, else
     * on the card that was left.
     */
    fun afterPlayer(key: LiveKey, playedId: Long?, indexOf: (Long) -> Int?): LiveSpot? =
        playedId?.let { id -> indexOf(id)?.let { LiveSpot(id, it) } } ?: at(key)

    /** Where focus will go in the list [key]: [afterPlayer] on the way back from it, else the card used last. Null: the first. */
    fun next(key: LiveKey, afterPlayer: Boolean, playedId: Long?, indexOf: (Long) -> Int?): LiveSpot? =
        if (afterPlayer) afterPlayer(key, playedId, indexOf) else at(key)
}

/** What focus wants in the grid: the channel, when it is known by id, else the card nearest to [index]. */
internal data class GridTarget(val index: Int = 0, val channelId: Long? = null) {
    companion object {
        fun of(spot: LiveSpot?) = if (spot == null) GridTarget() else GridTarget(spot.index, spot.channelId)
    }
}

/**
 * Where focus goes when the list changed under it; null when its channel ([spot]) still stands there. A channel
 * that is not among the loaded rows went where the user [moved] it, else it left, and the card now in its place is next.
 * [at] is the channel of a row, null when that row is not in memory.
 */
internal fun followInGrid(spot: LiveSpot, moved: LiveSpot?, count: Int, at: (Int) -> Long?, indexOf: (Long) -> Int?): GridTarget? {
    val here = if (spot.index < count) at(spot.index) else null
    if (count == 0 || here == spot.channelId) return null
    val index = indexOf(spot.channelId) ?: moved?.takeIf { it.channelId == spot.channelId }?.index
    return when {
        index != null -> GridTarget(index, spot.channelId)
        spot.index < count && here == null -> null
        else -> GridTarget(spot.index, spot.channelId)
    }
}

/** What is known of the row focus wants. */
internal enum class RowState {
    /** The list is being read. */
    LOADING,

    /** The list ended without a channel, or is closed. */
    EMPTY,

    /** The list is there, but this row is not in memory: it was dropped, or never read. */
    MISSING,
    READY,
}

/** What [enterGrid] needs of the grid on screen. */
internal interface GridPort {
    fun state(index: Int): RowState

    /** Reads the list again around [index]. */
    fun reload(index: Int)

    /** Returns once [state] of [index] is no longer [old]. */
    suspend fun awaitChange(index: Int, old: RowState)
    fun indexOf(channelId: Long): Int?
    fun nearest(index: Int): Int?

    /** Scrolls the card into view and returns once it is placed; false when it never was. */
    suspend fun show(index: Int): Boolean
    fun focus(index: Int): Boolean
}

/** The card focus lands on for [target]. The page's first preview shows the same one, so it is asked here too. */
internal fun GridPort.cardFor(target: GridTarget): Int? = target.channelId?.let(::indexOf) ?: nearest(target.index)

/**
 * Focus into the grid. A row that is no longer in memory is read again first, and focus waits for it; before,
 * the list only scrolled there and focus asked for a card that was not drawn. False when there is no card.
 */
internal suspend fun enterGrid(grid: GridPort, target: GridTarget): Boolean {
    var asked = false
    while (true) {
        val state = grid.state(target.index)
        when (state) {
            RowState.READY -> break
            RowState.EMPTY -> return false
            RowState.MISSING -> if (!asked) { asked = true; grid.reload(target.index) }
            RowState.LOADING -> Unit
        }
        grid.awaitChange(target.index, state)
    }
    val card = grid.cardFor(target) ?: return false
    repeat(2) { if (grid.show(card) && grid.focus(card)) return true }
    return false
}
