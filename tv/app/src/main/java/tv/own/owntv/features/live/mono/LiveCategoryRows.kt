package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MoreArrow
import tv.own.owntv.ui.components.mono.pickerMore
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * How many categories show: as many as the timetable shows whole rows in its room [timetable], and one more where that
 * one and the [arrow] under it still stand in [list], the room down to the TV's safe edge.
 */
internal fun categoryRowsFit(timetable: Int, list: Int, row: Int, gap: Int, arrow: Int): Int {
    val fit = WholeRows(timetable, row, gap, rows = 0, last = 0).fit
    return if ((fit + 1) * (row + gap) + arrow <= list) fit + 1 else fit
}

/** The category the list begins with when the one at [at] has the focus: that one in the middle, until the list ends. */
internal fun firstCategoryFor(at: Int, fit: Int, count: Int): Int = (at - (fit - 1) / 2).coerceIn(0, (count - fit).coerceAtLeast(0))

/**
 * The categories beside the timetable, each on the line of a channel row: the same ruler, row and gap, and only ever
 * scrolled by whole rows ([LiveCategoryFocus.show]). The upper arrow stands on the ruler's line, the lower one under
 * the last row. [modifier] gives the height of the whole pane, down to the screen's edge.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun GuideCategoryRows(focus: LiveCategoryFocus, modifier: Modifier, rows: LazyListScope.() -> Unit) {
    val more by remember(focus) { derivedStateOf { focus.list.layoutInfo.pickerMore() } }
    val gap = LiveGuideMetrics.RowGap
    val ruler = LiveGuideMetrics.rulerHeight()
    val rowHeight = LiveGuideMetrics.rowHeight()
    val hintRoom = rememberHintRoom()
    val safe = MonoThemeTokens.spacing.tvSafeVertical
    BoxWithConstraints(modifier) {
        val density = LocalDensity.current
        val room = constraints.maxHeight
        val height = with(density) {
            val under = room - ruler.roundToPx() - gap.roundToPx()
            val fit = categoryRowsFit(under - hintRoom.roundToPx(), under - safe.roundToPx(), rowHeight.roundToPx(), gap.roundToPx(), ARROW.roundToPx())
            SideEffect { focus.fit = fit }
            (fit * (rowHeight.roundToPx() + gap.roundToPx()) - gap.roundToPx()).toDp()
        }
        Column {
            MoreArrow(OwnTVIcon.CHEVRON_UP, room = ruler, size = ARROW) { more.above }
            CompositionLocalProvider(LocalBringIntoViewSpec provides StandStill) {
                LazyColumn(
                    state = focus.list,
                    verticalArrangement = Arrangement.spacedBy(gap),
                    userScrollEnabled = false,
                    modifier = Modifier.padding(top = gap).fillMaxWidth().height(height),
                    content = rows,
                )
            }
            MoreArrow(OwnTVIcon.CHEVRON_DOWN, room = ARROW, size = ARROW, Modifier.padding(top = gap)) { more.below }
        }
    }
}

private val ARROW = 12.dp
