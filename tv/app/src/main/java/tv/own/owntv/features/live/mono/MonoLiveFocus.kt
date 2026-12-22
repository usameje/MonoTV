package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.GridEntry
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.channelRowFrom
import tv.own.owntv.features.live.nearestChannelRow

/** The list's rows: channels, and the [headings] between them, which focus passes over. */
@Stable
internal class MonoLiveRows(val channels: LazyPagingItems<ChannelEntity>, val headings: Map<Long, ChannelHeading>) {
    val count: Int get() = channels.itemCount

    /** More may come: the first page is being read, or the pages read so far held nothing to show. */
    val loading: Boolean
        get() = channels.loadState.refresh is LoadState.Loading || (count == 0 && !channels.loadState.append.endOfPaginationReached)

    fun headingAt(index: Int): ChannelHeading? =
        if (index in 0 until count) channels.peek(index)?.let { headings[it.id] } else null

    private fun isHeading(index: Int) = headingAt(index) != null

    /** The channel's row nearest to [index]; null when there is no channel. */
    fun nearest(index: Int): Int? = nearestChannelRow(index, count, ::isHeading)

    /** The next channel's row from [index] on in [direction] (1 or -1), or null past the end. */
    fun from(index: Int, direction: Int): Int? = channelRowFrom(index, direction, count, ::isHeading)

    fun isLoaded(index: Int): Boolean = index in 0 until count && channels.peek(index) != null

    fun indexOf(channelId: Long): Int? = channels.itemSnapshotList.indexOfFirst { it?.id == channelId }.takeIf { it >= 0 }
}

/** Where focus is in the grid. The rows read it one by one, so a step redraws two rows and not the page. */
@Stable
internal class MonoGridFocus(val list: LazyListState) {
    var row by mutableIntStateOf(0)
    var active by mutableStateOf(false)
    var channel by mutableStateOf<ChannelEntity?>(null)

    /** The programme under the time cursor in the focused row; null in a gap. */
    var programme by mutableStateOf<EpgProgrammeEntity?>(null)

    /** The row focus should enter at as soon as the list has rows; null when nothing waits. */
    var entering by mutableStateOf<Int?>(null)

    /** The channel [entering] is for, when it is known: its row counts, wherever it is by then. */
    var enteringId: Long? = null

    /** The step from row to row that is still on its way. */
    var step: Job? = null

    /** Focus goes elsewhere: nothing on its way may bring it back. */
    fun leave() {
        step?.cancel()
        entering = null
        enteringId = null
    }

    private val rows = HashMap<Int, FocusRequester>()

    fun requester(index: Int): FocusRequester = rows.getOrPut(index) { FocusRequester() }

    fun isOn(index: Int): Boolean = active && row == index
}

@Composable
internal fun MonoLiveLifecycleEffects(
    liveVm: LiveViewModel,
    rows: MonoLiveRows,
    grid: MonoGridFocus,
    rail: LiveListFocus,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    selectedKey: LiveKey,
    activePreview: ChannelEntity?,
    effectivePreview: Boolean,
    contentFocused: Boolean,
    restoreFocus: Boolean,
    previewChannel: ChannelEntity?,
    overlay: MonoLiveOverlayState,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    onRestored: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(timeline.windowStart, timeline.timelinePx) {
        if (timeline.timelinePx > 0) timeline.scrollToTime(System.currentTimeMillis())
    }
    LaunchedEffect(timeline.cursorMs, timeline.timelinePx) { timeline.ensureCursorVisible() }
    LaunchedEffect(nowMs, timeline) { timeline.follow(System.currentTimeMillis()) }
    LaunchedEffect(activePreview?.id, effectivePreview) {
        if (!effectivePreview) return@LaunchedEffect
        val ch = activePreview ?: return@LaunchedEffect
        delay(MonoLiveMetrics.PreviewDebounceMs)
        liveVm.playPreview(ch)
    }
    DisposableEffect(onEntryHook, rows) {
        onEntryHook?.invoke {
            val target = rows.nearest(grid.row)
            if (target == null) rail.request()
            else {
                grid.row = target
                scope.launch { if (!scrollAndFocusRow(grid, target)) rail.request() }
            }
            true
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    LaunchedEffect(restoreFocus, rows) {
        if (!restoreFocus) return@LaunchedEffect
        val playedId = previewChannel?.id ?: grid.channel?.id
        grid.entering = playedId?.let(rows::indexOf) ?: grid.row
    }
    var shownKey by remember { mutableStateOf(selectedKey) }
    LaunchedEffect(selectedKey) {
        if (selectedKey == shownKey) return@LaunchedEffect
        shownKey = selectedKey
        grid.row = 0
        grid.channel = null
        grid.programme = null
        timeline.toNow(System.currentTimeMillis())
        runCatching { grid.list.scrollToItem(0) }
    }
    EnterGridEffect(rows, grid, rail, contentFocused, liveVm::reopen) { if (restoreFocus) onRestored() }
    FocusAfterModalEffect(rows, grid, rail, overlay)
    LaunchedEffect(selectedKey, rows.count > 0) { if (rows.count > 0) LivePerf.rowsShown(selectedKey, rows.count) }
}

/** Answers [MonoGridFocus.entering]: into the grid once it has a channel, back to the list when it has none. */
@Composable
private fun EnterGridEffect(rows: MonoLiveRows, grid: MonoGridFocus, rail: LiveListFocus, contentFocused: Boolean, reload: (Int) -> Unit, onDone: () -> Unit) {
    LaunchedEffect(grid.entering, rows, rows.count, rows.loading) {
        val wanted = grid.entering ?: return@LaunchedEffect
        val target = grid.enteringId?.let(rows::indexOf) ?: rows.nearest(wanted)
        // A row that is no longer in memory cannot take focus: it is read again first.
        val dropped = target != null && !rows.isLoaded(target)
        if (dropped && !rows.loading) reload(target)
        when (LiveSteps.enterGrid(target.takeUnless { dropped }, rows.loading || dropped)) {
            // Focus has to be somewhere while the rows are read.
            GridEntry.WAIT -> { if (!contentFocused) rail.request(); return@LaunchedEffect }
            GridEntry.CATEGORY_LIST -> rail.request()
            GridEntry.ENTER -> {
                grid.row = target!!
                if (!scrollAndFocusRow(grid, target)) rail.request()
            }
        }
        grid.entering = null
        grid.enteringId = null
        onDone()
    }
}

/** A closed menu or dialog gives focus back to where it was opened: the category list or the grid. */
@Composable
private fun FocusAfterModalEffect(rows: MonoLiveRows, grid: MonoGridFocus, rail: LiveListFocus, overlay: MonoLiveOverlayState) {
    var opened by remember { mutableStateOf(false) }
    var fromList by remember { mutableStateOf(false) }
    val open = overlay.hasAnyModal
    val overList = overlay.categoryMenuFor != null || overlay.sortPickerOpen || overlay.filterDialogOpen
    LaunchedEffect(open, overList) {
        if (open) { opened = true; fromList = overList; return@LaunchedEffect }
        if (!opened) return@LaunchedEffect
        opened = false
        delay(60)
        val target = rows.nearest(grid.row)
        if (fromList || target == null || !scrollAndFocusRow(grid, target)) rail.request()
    }
}
