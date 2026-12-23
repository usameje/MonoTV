package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

private const val MINUTE_MS = 60_000L

/** One step through a gap that is longer than the view. */
private const val GAP_STEP_MS = 30 * MINUTE_MS

/** How much time shows before the cell the view was moved for, and before now. */
private const val LEAD_MS = 10 * MINUTE_MS

/** How far now may walk into the view before the view goes after it. */
private const val DRIFT_MS = 25 * MINUTE_MS

/**
 * The timetable's clock hand: the time focus is on ([cursorMs]) and the time the view begins at ([startMs]), the
 * same for all rows. Until the user chooses another time, both run with the clock.
 */
@Stable
internal class TimetableTime(nowMs: Long) {
    var window by mutableStateOf(TimeWindow.around(nowMs))
        private set
    var cursorMs by mutableLongStateOf(nowMs)
        private set
    var startMs by mutableLongStateOf(nowMs - LEAD_MS)
        private set

    /** The user chose another time than now. */
    var moved = false
        private set

    /** The clock went on. The window goes with it, and keeps the time the user is at. */
    fun tick(nowMs: Long) {
        window = TimeWindow.around(nowMs).let { if (moved) it.including(cursorMs) else it }
        if (moved) return
        cursorMs = nowMs
        if (nowMs - startMs !in LEAD_MS..DRIFT_MS) startMs = nowMs - LEAD_MS
    }

    fun toNow(nowMs: Long) {
        moved = false
        startMs = nowMs - LEAD_MS
        tick(nowMs)
    }

    /** To [timeMs], also on a day the window did not reach yet. */
    fun goTo(timeMs: Long, nowMs: Long) {
        if (timeMs in nowMs - MINUTE_MS..nowMs + MINUTE_MS) return toNow(nowMs)
        moved = true
        window = TimeWindow.around(nowMs).including(timeMs)
        cursorMs = timeMs
        startMs = inWindow(timeMs - LEAD_MS)
    }

    /** One step along the focused row [cells], [forward] or back; it never passes what is on now. */
    fun step(cells: List<TimetableCell>, forward: Boolean, nowMs: Long) {
        // At now the hand stands where the clock last ticked, a little behind the key.
        val from = if (moved) cursorMs else nowMs
        val next = nextCursor(cells, from, forward, startMs, nowMs) ?: return
        if (next == nowMs) return toNow(nowMs)
        val inGap = cells.indexAt(next) == cells.indexAt(from)
        moved = true
        startMs = inWindow(if (inGap) startMs + (next - from) else cells.at(next)?.let { shown(it, next) } ?: startMs)
        cursorMs = next
    }

    /** The view with [cell] in it; of a gap only the half hour focus is in, however long the gap is. */
    private fun shown(cell: TimetableCell, cursor: Long): Long =
        if (cell.programme != null) revealed(startMs, cell.from, cell.to)
        else revealed(startMs, maxOf(cell.from, cursor), minOf(cell.to, cursor + GAP_STEP_MS))

    private fun inWindow(start: Long) = start.coerceIn(window.from, (window.to - SPAN_MS).coerceAtLeast(window.from))

    companion object {
        /** How much time shows at once. */
        const val SPAN_MS = 90 * MINUTE_MS

        /** Where the view that begins at [start] has to begin to show the cell [from] to [to]; its beginning before its end. */
        fun revealed(start: Long, from: Long, to: Long): Long = when {
            from < start -> from - LEAD_MS
            to > start + SPAN_MS -> minOf(from - LEAD_MS, to + LEAD_MS - SPAN_MS)
            else -> start
        }

        /**
         * The time one step from [cursor]: the next cell, or half an hour on inside a gap that goes on past the
         * view. Reaching or passing what is on now is now itself, but the way on out of the cell now is in passes
         * nothing. Null at the end of the time there is.
         */
        fun nextCursor(cells: List<TimetableCell>, cursor: Long, forward: Boolean, viewStart: Long, nowMs: Long): Long? {
            val at = cells.indexAt(cursor)
            val cell = cells.getOrNull(at) ?: return null
            val gap = cell.programme == null
            val next = if (forward) {
                if (gap && cell.to > viewStart + SPAN_MS && cursor + GAP_STEP_MS < cell.to) cursor + GAP_STEP_MS
                else cells.getOrNull(at + 1)?.from ?: return null
            } else {
                if (gap && cell.from < viewStart && cursor - GAP_STEP_MS > cell.from) cursor - GAP_STEP_MS
                else cells.getOrNull(at - 1)?.let { if (it.programme == null) maxOf(it.from, it.to - GAP_STEP_MS) else it.from } ?: return null
            }
            // On the way back a gap at now is walked through; from earlier it is now like a programme.
            val onAir = cells.at(next)?.let { it != cell && (it.programme != null || forward) && nowMs in it.from until it.to } == true
            val passed = if (forward) nowMs in cell.to..next else nowMs in next until cursor
            return if (onAir || passed) nowMs else next
        }
    }
}
