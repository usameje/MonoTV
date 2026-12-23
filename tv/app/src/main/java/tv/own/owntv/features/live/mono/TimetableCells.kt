package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.database.entity.EpgProgrammeEntity

private const val MINUTE_MS = 60_000L
private const val HALF_HOUR_MS = 30 * MINUTE_MS
private const val HOUR_MS = 60 * MINUTE_MS

/** A break this short between two programmes is the feed's rounding, no gap of its own. */
private const val NO_GAP_MS = 2 * MINUTE_MS

/** The time the timetable knows. */
@Immutable
internal data class TimeWindow(val from: Long, val to: Long) {
    operator fun contains(time: Long): Boolean = time in from until to

    /** This window, and the two hours before and after [time] when it lies outside. */
    fun including(time: Long): TimeWindow = if (time in this) this else TimeWindow(
        minOf(from, aligned(time) - PAST_MS), maxOf(to, aligned(time) + PAST_MS + HALF_HOUR_MS),
    )

    companion object {
        private const val PAST_MS = 2 * HOUR_MS
        private const val FUTURE_MS = 72 * HOUR_MS

        fun around(nowMs: Long) = TimeWindow(aligned(nowMs) - PAST_MS, aligned(nowMs) + FUTURE_MS)

        private fun aligned(time: Long) = time - time % HALF_HOUR_MS
    }
}

/** A piece of a channel's time: a programme, or a gap where its guide says nothing. */
@Immutable
internal data class TimetableCell(val from: Long, val to: Long, val programme: EpgProgrammeEntity?)

/**
 * [programmes] as cells that cover [window] from end to end, so every moment of a row has one cell and focus is
 * never beside one. Where two programmes overlap, the later one starts when the earlier one ends.
 */
internal fun timetableCells(programmes: List<EpgProgrammeEntity>, window: TimeWindow): List<TimetableCell> {
    val cells = ArrayList<TimetableCell>(programmes.size + 2)
    var until = window.from
    for (programme in programmes.sortedBy { it.startMs }) {
        val to = programme.stopMs.coerceAtMost(window.to)
        val from = programme.startMs.coerceAtLeast(until)
        if (to <= from) continue
        if (from - until > NO_GAP_MS) cells += TimetableCell(until, from, null)
        cells += TimetableCell(if (from - until > NO_GAP_MS) from else until, to, programme)
        until = to
    }
    if (until < window.to) cells += TimetableCell(until, window.to, null)
    return cells
}

/** The place of the cell at [time] in these cells; the nearest one for a time outside them, -1 for none at all. */
internal fun List<TimetableCell>.indexAt(time: Long): Int {
    if (isEmpty()) return -1
    val found = binarySearch { it.from.compareTo(time) }
    return (if (found >= 0) found else -found - 2).coerceAtLeast(0)
}

internal fun List<TimetableCell>.at(time: Long): TimetableCell? = getOrNull(indexAt(time))

/** Where a cell stands in the strip, in pixels from its left edge; [fromCut] and [toCut]: it goes on past the strip's start or end. */
@Immutable
internal data class CellPlace(val left: Float, val right: Float, val fromCut: Boolean, val toCut: Boolean)

/**
 * The part of the time [from] to [to] that a strip [width] wide shows, when it shows [span] from [start] on.
 * Time runs from left to right, and in a right-to-left layout from right to left. Null when nothing of it shows.
 */
internal fun placeCell(from: Long, to: Long, start: Long, span: Long, width: Float, rtl: Boolean): CellPlace? {
    if (to <= start || from >= start + span || to <= from) return null
    val near = (from - start).coerceAtLeast(0L).toFloat() / span * width
    val far = (to - start).coerceAtMost(span).toFloat() / span * width
    return CellPlace(
        left = if (rtl) width - far else near, right = if (rtl) width - near else far,
        fromCut = from < start, toCut = to > start + span,
    )
}

/** A time written in the ruler; [x] is its left edge from the ruler's left. */
@Immutable
internal data class RulerMark(val time: Long, val x: Float)

/** The ruler's times, and the time now, which has a pill of its own; null while now is out of view. */
@Immutable
internal data class RulerMarks(val times: List<RulerMark>, val now: RulerMark?)

/**
 * The half hours a ruler [width] wide shows. Each begins where its time is; the pill is centred on now and kept
 * inside. A time the pill would touch, or that would be cut at the end, is left out. [labelWidth] is one time's.
 */
internal fun rulerMarks(nowMs: Long, start: Long, span: Long, width: Float, labelWidth: Float, pillWidth: Float, gap: Float, rtl: Boolean): RulerMarks {
    fun along(time: Long) = (time - start).toFloat() / span * width
    // Worked out from the start side, and turned over at the very end.
    fun mark(time: Long, at: Float, size: Float) = RulerMark(time, if (rtl) width - at - size else at)
    val pill = if (nowMs in start..start + span) (along(nowMs) - pillWidth / 2).coerceIn(0f, (width - pillWidth).coerceAtLeast(0f)) else null
    val first = start + (HALF_HOUR_MS - start % HALF_HOUR_MS) % HALF_HOUR_MS
    val times = generateSequence(first) { it + HALF_HOUR_MS }.takeWhile { it < start + span }
        .map { it to along(it) }
        .filter { (_, at) -> at + labelWidth <= width && (pill == null || at + labelWidth + gap <= pill || at >= pill + pillWidth + gap) }
        .map { (time, at) -> mark(time, at, labelWidth) }
        .toList()
    return RulerMarks(times, pill?.let { mark(nowMs, it, pillWidth) })
}
