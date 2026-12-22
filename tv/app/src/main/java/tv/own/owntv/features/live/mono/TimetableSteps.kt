package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Immutable

/** Where focus is beside the category list: a channel's row, a card of the row without a guide, or the message's button. */
internal sealed interface TimetablePlace {
    data class Row(val index: Int) : TimetablePlace
    data class Card(val index: Int) : TimetablePlace
    data object Button : TimetablePlace
}

/** Where a key leads. */
internal sealed interface TimetableStep {
    data class To(val place: TimetablePlace) : TimetableStep

    /** Along the row, one cell on or back. */
    data class Time(val forward: Boolean) : TimetableStep

    /** Up from the first of all: the pills. */
    data object Above : TimetableStep

    /** Towards the start: the category list. */
    data object Start : TimetableStep
    data object Stay : TimetableStep
}

/** The keys through [rows] channels with a guide and the [cards] without one after them; [button] stands there only without rows. */
@Immutable
internal data class TimetableSteps(val rows: Int, val cards: Int, val button: Boolean) {

    /**
     * One key from [from]. [later]: the focused cell is later than now, so the start leads back in time first.
     * [card] is the card used last.
     */
    fun step(from: TimetablePlace, move: GridMove, later: Boolean, card: Int): TimetableStep = when (from) {
        is TimetablePlace.Row -> when (move) {
            GridMove.UP -> if (from.index > 0) row(from.index - 1) else TimetableStep.Above
            GridMove.DOWN -> if (from.index < rows - 1) row(from.index + 1) else card(card)
            GridMove.START -> if (later) TimetableStep.Time(forward = false) else TimetableStep.Start
            GridMove.END -> TimetableStep.Time(forward = true)
        }
        is TimetablePlace.Card -> when (move) {
            GridMove.UP -> if (rows > 0) row(rows - 1) else if (button) TimetableStep.To(TimetablePlace.Button) else TimetableStep.Above
            GridMove.DOWN -> TimetableStep.Stay
            GridMove.START -> if (from.index > 0) card(from.index - 1) else TimetableStep.Start
            GridMove.END -> if (from.index < cards - 1) card(from.index + 1) else TimetableStep.Stay
        }
        TimetablePlace.Button -> when (move) {
            GridMove.UP -> TimetableStep.Above
            GridMove.DOWN -> card(card)
            GridMove.START -> TimetableStep.Start
            GridMove.END -> TimetableStep.Stay
        }
    }

    /** CH+ and CH- count the row of cards as one row, the last. */
    fun jump(index: Int, card: Int): TimetableStep = if (index < rows) row(index.coerceAtLeast(0)) else card(card)

    private fun row(index: Int): TimetableStep = if (index in 0 until rows) TimetableStep.To(TimetablePlace.Row(index)) else TimetableStep.Stay

    private fun card(index: Int): TimetableStep =
        if (cards > 0) TimetableStep.To(TimetablePlace.Card(index.coerceIn(0, cards - 1))) else TimetableStep.Stay
}

/**
 * Which rows a list [room] tall shows: whole ones only. A row takes [row] and each has [gap] after it; [last] is
 * the height of what stands after the last of [rows] rows, 0 for nothing.
 */
@Immutable
internal data class WholeRows(val room: Int, val row: Int, val gap: Int, val rows: Int, val last: Int) {
    /** How many rows fit. */
    val fit: Int = ((room + gap) / (row + gap).coerceAtLeast(1)).coerceAtLeast(1)

    /** How many fit above what stands after them. */
    private val fitAbove: Int = if (last == 0) fit else ((room - last) / (row + gap).coerceAtLeast(1)).coerceAtLeast(0)

    /** The free room under the list's end, so that its end too begins with a whole row. */
    val foot: Int = (if (last == 0) room - minOf(fit, rows) * (row + gap) + gap else room - last - minOf(fitAbove, rows) * (row + gap)).coerceAtLeast(0)

    /** The row the view has to begin with to show the row at [target] whole, when it begins with [first]; [rows] itself is what stands last. */
    fun firstFor(target: Int, first: Int): Int {
        val most = (rows - fitAbove).coerceAtLeast(0)
        return when {
            target >= rows -> most
            target < first -> target
            target > first + fit - 1 -> target - fit + 1
            else -> first
        }.coerceIn(0, if (last == 0) (rows - fit).coerceAtLeast(0) else most)
    }
}
