package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val ARROW = 14.dp

/**
 * A panel's long list between two small arrows that say more lies that way. Focus stays in the middle until the
 * list ends; only whole rows are drawn, and none touches an arrow. The arrows take no focus. They have their room
 * only while the list scrolls, but then at both ends at all times, so nothing moves when one goes. The [rowCount]
 * rows are [rowHeight] tall, or taller where a name wraps, and [rowGap] apart; a list that scrolls is as tall as
 * a whole number of them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoPanelList(
    state: LazyListState,
    rowCount: Int,
    modifier: Modifier = Modifier,
    rowHeight: Dp = MonoSidePanelDefaults.RowHeight,
    rowGap: Dp = MonoSidePanelDefaults.RowGap,
    rows: LazyListScope.() -> Unit,
) {
    val more by remember(state) { derivedStateOf { state.layoutInfo.pickerMore() } }
    // The height without the arrows, as last measured.
    val room = remember { mutableIntStateOf(Int.MAX_VALUE) }
    // Rows that wrap can fill a list which their number alone does not.
    var overflows by remember { mutableStateOf(false) }
    LaunchedEffect(state) { snapshotFlow { state.layoutInfo.needsMoreThan(room.intValue) }.collect { overflows = it } }
    Layout(
        modifier = modifier,
        content = {
            MoreArrow(OwnTVIcon.CHEVRON_UP, MonoSidePanelDefaults.ArrowRoom, ARROW) { more.above }
            CompositionLocalProvider(LocalBringIntoViewSpec provides centreScrollSpec) {
                LazyColumn(
                    state = state,
                    contentPadding = PaddingValues(vertical = rowGap),
                    verticalArrangement = Arrangement.spacedBy(rowGap),
                    modifier = Modifier.wholeRowsOnly(state, rowGap),
                    content = rows,
                )
            }
            MoreArrow(OwnTVIcon.CHEVRON_DOWN, MonoSidePanelDefaults.ArrowRoom, ARROW) { more.below }
        },
    ) { (up, list, down), constraints ->
        val gap = rowGap.roundToPx()
        val arrow = MonoSidePanelDefaults.ArrowRoom.roundToPx()
        // The gap at a list's two ends is there for the arrows; without them it is outside of the list.
        val whole = if (constraints.hasBoundedHeight) constraints.maxHeight + gap * 2 else Int.MAX_VALUE
        room.intValue = whole
        val row = rowHeight.roundToPx()
        val scrolls = whole != Int.MAX_VALUE && (overflows || rowsTall(rowCount, row, gap, edge = gap) > whole)
        val height = when {
            scrolls -> wholeRowsHeight((constraints.maxHeight - arrow * 2).coerceAtLeast(0), rowCount, row, gap, gap)
            whole == Int.MAX_VALUE -> Constraints.Infinity
            else -> whole
        }
        val rowsPart = list.measure(constraints.copy(minHeight = 0, maxHeight = height))
        val arrows = listOf(up, down).map { it.measure(Constraints.fixed(rowsPart.width, if (scrolls) arrow else 0)) }
        val tall = if (scrolls) rowsPart.height + arrow * 2 else (rowsPart.height - gap * 2).coerceAtLeast(0)
        layout(rowsPart.width, tall.coerceIn(constraints.minHeight, constraints.maxHeight)) {
            rowsPart.placeRelative(0, if (scrolls) arrow else -gap)
            if (scrolls) {
                arrows[0].placeRelative(0, 0)
                arrows[1].placeRelative(0, arrow + rowsPart.height)
            }
        }
    }
}

/** Opens a [MonoPanelList] with the row at [selectedIndex] in the middle, then gives [focus] the focus. */
@Composable
internal fun OpenAtSelection(listState: LazyListState, selectedIndex: Int, focus: FocusRequester) {
    LaunchedEffect(Unit) {
        listState.showCentred(selectedIndex)
        runCatching { focus.requestFocus() }
    }
}

/** Brings the row at [index] of a [MonoPanelList] to the middle. */
internal suspend fun LazyListState.showCentred(index: Int) {
    if (index > 0) runCatching { scrollToItem(index) }
    withFrameNanos { }
    val shown = layoutInfo
    val row = shown.visibleItemsInfo.firstOrNull { it.index == index } ?: return
    val room = shown.viewportEndOffset - shown.viewportStartOffset
    // The list itself stops at its two ends, so there is no empty room near them.
    scrollBy(toCentre((row.offset - shown.viewportStartOffset).toFloat(), row.size.toFloat(), room.toFloat()))
}

/** Only a sign, in the middle of its [room], which it has also while it is not [shown]: it takes no focus. */
@Composable
internal fun MoreArrow(icon: OwnTVIcon, room: Dp, size: Dp, modifier: Modifier = Modifier, shown: () -> Boolean) {
    Box(modifier.fillMaxWidth().height(room), contentAlignment = Alignment.Center) {
        OwnTVIcon(icon, MonoThemeTokens.colors.onSurfaceMuted, Modifier.requiredSize(size).graphicsLayer { alpha = if (shown()) 1f else 0f })
    }
}

/** One clip over the whole list, read while drawing. */
private fun Modifier.wholeRowsOnly(state: LazyListState, gap: Dp): Modifier = drawWithContent {
    val info = state.layoutInfo
    val edges = info.visibleItemsInfo.map { (it.offset - info.viewportStartOffset).let { top -> top..top + it.size } }
    val whole = wholeRows(edges, size.height.toInt(), gap.roundToPx())
    clipRect(top = whole.first.toFloat(), bottom = whole.last.toFloat()) { this@drawWithContent.drawContent() }
}
