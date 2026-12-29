package tv.own.owntv.ui.shared.components

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The vertical distances of a list of rows: Settings, its pages and its menu take them all from here, so that the
 * same thing always has the same room around it. A row keeps its height when the focus comes to it.
 */
object MonoListRhythm {
    /** From the top of a title's line to its letters: what stands beside a title starts this much lower, on the same height. */
    val TitleInk: Dp = 6.dp

    /** From a page's title to its first heading or row. */
    val TitleToContent: Dp = 20.dp

    /** From a group's small heading to its first row. */
    val HeadingToRows: Dp = 8.dp

    /** From one group to the next. */
    val GroupGap: Dp = 20.dp

    /** Between two rows of a group. */
    val RowGap: Dp = 4.dp

    /** Above and below what is written in a row, and the least height of a row of one line. */
    val RowPadding: Dp = 10.dp
    val RowMinHeight: Dp = 44.dp

    /** From a row's name to its second line. */
    val LineGap: Dp = 3.dp

    /** From the last row to the buttons. */
    val RowsToButtons: Dp = 20.dp

    /** From a page that has the screen for itself to the upper and lower edge. */
    val ScreenEdge: Dp = 28.dp
}
