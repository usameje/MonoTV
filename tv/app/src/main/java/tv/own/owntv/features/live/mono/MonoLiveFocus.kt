package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.paging.compose.LazyPagingItems
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.ChannelHeading
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.channelRowFrom
import tv.own.owntv.features.live.nearestChannelRow

/** The list's rows: channels, and the [headings] between them, which focus passes over. */
internal class MonoLiveRows(val channels: LazyPagingItems<ChannelEntity>, val headings: Map<Long, ChannelHeading>) {
    val count: Int get() = channels.itemCount

    fun headingAt(index: Int): ChannelHeading? =
        if (index in 0 until count) channels.peek(index)?.let { headings[it.id] } else null

    private fun isHeading(index: Int) = headingAt(index) != null

    /** The channel's row nearest to [index]; null when there is no channel. */
    fun nearest(index: Int): Int? = nearestChannelRow(index, count, ::isHeading)

    /** The next channel's row from [index] on in [direction] (1 or -1), or null past the end. */
    fun from(index: Int, direction: Int): Int? = channelRowFrom(index, direction, count, ::isHeading)

    fun indexOf(channelId: Long): Int? = channels.itemSnapshotList.indexOfFirst { it?.id == channelId }.takeIf { it >= 0 }
}

@Composable
internal fun MonoLiveLifecycleEffects(
    liveVm: LiveViewModel,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    selectedKey: LiveKey,
    activePreview: ChannelEntity?,
    effectivePreview: Boolean,
    restoreFocus: Boolean,
    previewChannel: ChannelEntity?,
    focusedChannel: ChannelEntity?,
    focusedRow: Int,
    hasAnyModal: Boolean,
    gridListState: LazyListState,
    railFocus: FocusRequester,
    rowFocus: (Int) -> FocusRequester,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    onFocusedRow: (Int) -> Unit,
    onRestored: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(timeline.windowStart, timeline.timelinePx) {
        if (timeline.timelinePx > 0) timeline.scrollToTime(System.currentTimeMillis())
    }
    LaunchedEffect(timeline.cursorMs, timeline.timelinePx) { timeline.ensureCursorVisible() }
    LaunchedEffect(activePreview?.id, effectivePreview) {
        if (!effectivePreview) return@LaunchedEffect
        val ch = activePreview ?: return@LaunchedEffect
        delay(MonoLiveMetrics.PreviewDebounceMs)
        liveVm.playPreview(ch)
    }
    DisposableEffect(onEntryHook, rows.count, rows.headings) {
        onEntryHook?.invoke {
            val target = rows.nearest(focusedRow)
            if (target != null) {
                onFocusedRow(target)
                scope.launch { scrollAndFocusRow(gridListState, target, rowFocus) }
                true
            } else {
                runCatching { railFocus.requestFocus() }.getOrDefault(false)
            }
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    LaunchedEffect(restoreFocus, rows.count) {
        if (!restoreFocus || rows.count == 0) return@LaunchedEffect
        val targetId = previewChannel?.id ?: focusedChannel?.id
        val idx = targetId?.let(rows::indexOf) ?: rows.nearest(focusedRow) ?: return@LaunchedEffect
        onFocusedRow(idx)
        delay(60)
        scrollAndFocusRow(gridListState, idx, rowFocus)
        onRestored()
    }
    LaunchedEffect(selectedKey) {
        onFocusedRow(0)
        timeline.cursorMs = System.currentTimeMillis()
        timeline.scrollToTime(timeline.cursorMs)
        runCatching { gridListState.scrollToItem(0) }
    }
    var hadModal by remember { mutableStateOf(false) }
    LaunchedEffect(hasAnyModal) {
        if (hasAnyModal) { hadModal = true; return@LaunchedEffect }
        if (!hadModal) return@LaunchedEffect
        hadModal = false
        delay(60)
        val target = rows.nearest(focusedRow)
        if (target != null) {
            scrollAndFocusRow(gridListState, target, rowFocus)
        } else {
            runCatching { railFocus.requestFocus() }
        }
    }
}

internal fun focusGridOrRail(
    scope: CoroutineScope,
    rows: MonoLiveRows,
    index: Int,
    gridListState: LazyListState,
    railFocus: FocusRequester,
    rowFocus: (Int) -> FocusRequester,
    onFocusedRow: (Int) -> Unit,
) {
    val target = rows.nearest(index)
    if (target == null) {
        runCatching { railFocus.requestFocus() }
        return
    }
    onFocusedRow(target)
    scope.launch { scrollAndFocusRow(gridListState, target, rowFocus) }
}
