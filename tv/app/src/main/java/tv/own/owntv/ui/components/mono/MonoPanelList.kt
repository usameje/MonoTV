package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The rows of a [MonoPanelList]: their height, the gap between them and at both ends, and the arrows' room and size. */
internal class PanelRows(val height: Dp, val gap: Dp, val arrowRoom: Dp, val arrow: Dp) {
    companion object {
        val PANEL = PanelRows(MonoSidePanelDefaults.RowHeight, gap = 4.dp, arrowRoom = 14.dp, arrow = 14.dp)

        /** For a list that stands on the page and has little height. */
        val COMPACT = PanelRows(MonoSidePanelDefaults.CompactRowHeight, gap = 0.dp, arrowRoom = 10.dp, arrow = 12.dp)
    }
}

/**
 * A panel's long list between two small arrows that say more lies that way. Focus stays in the middle until the
 * list ends; only whole rows are drawn, and none touches an arrow. The arrows take no focus and have their
 * room at all times, so nothing moves when one goes. [rowCount] is given when all rows are single
 * [MonoSidePanelItem]s: the list is then as tall as a whole number of them.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoPanelList(
    state: LazyListState,
    modifier: Modifier = Modifier,
    rowCount: Int? = null,
    size: PanelRows = PanelRows.PANEL,
    rows: LazyListScope.() -> Unit,
) {
    val more by remember(state) { derivedStateOf { state.layoutInfo.pickerMore() } }
    Column(modifier) {
        MoreArrow(OwnTVIcon.CHEVRON_UP, size) { more.above }
        CompositionLocalProvider(LocalBringIntoViewSpec provides centreScrollSpec) {
            LazyColumn(
                state = state,
                contentPadding = PaddingValues(vertical = size.gap),
                verticalArrangement = Arrangement.spacedBy(size.gap),
                modifier = Modifier.weight(1f, fill = false).wholeRowsTall(rowCount, size).wholeRowsOnly(state, size),
                content = rows,
            )
        }
        MoreArrow(OwnTVIcon.CHEVRON_DOWN, size) { more.below }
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

/** Only a sign: it takes no focus. */
@Composable
private fun MoreArrow(icon: OwnTVIcon, size: PanelRows, shown: () -> Boolean) {
    Box(Modifier.fillMaxWidth().height(size.arrowRoom), contentAlignment = Alignment.Center) {
        OwnTVIcon(icon, MonoThemeTokens.colors.onSurfaceMuted, Modifier.requiredSize(size.arrow).graphicsLayer { alpha = if (shown()) 1f else 0f })
    }
}

private fun Modifier.wholeRowsTall(count: Int?, size: PanelRows): Modifier = if (count == null) this else layout { measurable, constraints ->
    val room = constraints.maxHeight
    val height = if (!constraints.hasBoundedHeight) room else {
        wholeRowsHeight(room, count, size.height.roundToPx(), size.gap.roundToPx(), size.gap.roundToPx())
    }
    val list = measurable.measure(constraints.copy(minHeight = constraints.minHeight.coerceAtMost(height), maxHeight = height))
    layout(list.width, list.height) { list.place(0, 0) }
}

/** One clip over the whole list, read while drawing. */
private fun Modifier.wholeRowsOnly(state: LazyListState, rows: PanelRows): Modifier = drawWithContent {
    val info = state.layoutInfo
    val edges = info.visibleItemsInfo.map { (it.offset - info.viewportStartOffset).let { top -> top..top + it.size } }
    val whole = wholeRows(edges, size.height.toInt(), rows.gap.roundToPx())
    clipRect(top = whole.first.toFloat(), bottom = whole.last.toFloat()) { this@drawWithContent.drawContent() }
}
