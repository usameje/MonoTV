package tv.own.owntv.features.search

import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts

/** A key of the search keyboard; the row after the characters holds the actions (language, space, delete, clear). */
internal data class KeyPlace(val row: Int, val col: Int)

internal enum class KeyStep { UP, DOWN, LEFT, RIGHT }

/** Where a direction key leads from a key. */
internal sealed interface KeyTarget {
    data class Key(val place: KeyPlace) : KeyTarget

    /** The text field over the keyboard. */
    data object Field : KeyTarget

    /** What stands under the last row. */
    data object Below : KeyTarget

    /** What stands beside the keyboard, at the end of the reading direction. */
    data object Results : KeyTarget

    /** The keyboard has no say; the page decides. */
    data object Free : KeyTarget
}

/**
 * The keys keep their places from left to right in every language, so only the way to the results follows the
 * app's direction ([uiIsRtl]). [rowSizes] counts the keys of every row, the actions last.
 */
internal fun keyTarget(from: KeyPlace, step: KeyStep, rowSizes: List<Int>, uiIsRtl: Boolean): KeyTarget {
    val size = rowSizes[from.row]
    fun inRow(row: Int) = KeyTarget.Key(KeyPlace(row, SearchKeyboardLayouts.adjacentColumn(from.col, size, rowSizes[row])))
    return when (step) {
        KeyStep.UP -> if (from.row == 0) KeyTarget.Field else inRow(from.row - 1)
        KeyStep.DOWN -> if (from.row == rowSizes.lastIndex) KeyTarget.Below else inRow(from.row + 1)
        KeyStep.LEFT -> when {
            from.col > 0 -> KeyTarget.Key(from.copy(col = from.col - 1))
            uiIsRtl -> KeyTarget.Results
            else -> KeyTarget.Free
        }
        KeyStep.RIGHT -> when {
            from.col < size - 1 -> KeyTarget.Key(from.copy(col = from.col + 1))
            !uiIsRtl -> KeyTarget.Results
            else -> KeyTarget.Free
        }
    }
}
