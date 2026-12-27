package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Immutable

/** Where a key leads. */
internal sealed interface TimetableStep {
    /** To the row of the list's channel number [row]. */
    data class To(val row: Int) : TimetableStep

    /** Along the row, one cell on or back. */
    data class Time(val forward: Boolean) : TimetableStep

    /** Up from the first of all: the pills. */
    data object Above : TimetableStep

    /** Towards the start: the category list. */
    data object Start : TimetableStep
    data object Stay : TimetableStep
}

/** One key from the row [from] of [rows]. [later]: the focused cell is later than now, so the start leads back in time first. */
internal fun timetableStep(rows: Int, from: Int, move: GridMove, later: Boolean): TimetableStep = when (move) {
    GridMove.UP -> if (from > 0) TimetableStep.To(from - 1) else TimetableStep.Above
    GridMove.DOWN -> if (from < rows - 1) TimetableStep.To(from + 1) else TimetableStep.Stay
    GridMove.START -> if (later) TimetableStep.Time(forward = false) else TimetableStep.Start
    GridMove.END -> TimetableStep.Time(forward = true)
}

/** Which rows a list [room] tall shows: whole ones only. A row takes [row] and each has [gap] after it. */
@Immutable
internal data class WholeRows(val room: Int, val row: Int, val gap: Int, val rows: Int) {
    /** How many rows fit. */
    val fit: Int = ((room + gap) / (row + gap).coerceAtLeast(1)).coerceAtLeast(1)

    /** The free room under the list's end, so that its end too begins with a whole row. */
    val foot: Int = (room - minOf(fit, rows) * (row + gap) + gap).coerceAtLeast(0)

    /** The row the view has to begin with to show the row at [target] whole, when it begins with [first]. */
    fun firstFor(target: Int, first: Int): Int = when {
        target < first -> target
        target > first + fit - 1 -> target - fit + 1
        else -> first
    }.coerceIn(0, (rows - fit).coerceAtLeast(0))
}
