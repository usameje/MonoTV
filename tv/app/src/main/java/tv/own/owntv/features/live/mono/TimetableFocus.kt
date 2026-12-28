package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.live.LiveListChannels
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps

/** Focus came to the channel [id], at [listed] in the whole list; [turn] tells two visits of the same one apart. */
internal data class TimetableStop(val id: Long, val listed: Int, val turn: Int)

/** The row focus goes to for [target]: its channel's, else the nearest one, and the first without a wish. */
internal fun LiveListChannels.rowFor(target: GridTarget): Int? {
    if (isEmpty) return null
    val id = target.channelId?.let { wanted -> if (placeOf(wanted) != null) wanted else nearest(target.index) } ?: return 0
    return ids.indexOf(id)
}

/** Where focus is after its list changed: [row], null when no channel is left, and whether it has to be [sent] on. */
internal data class GuideFollow(val row: Int?, val sent: Boolean)

/** The list that focus was [left] in, at [row], has these channels now. */
internal fun LiveListChannels.followed(left: TimetableStop, row: Int): GuideFollow {
    val next = rowFor(GridTarget(left.listed, left.id))
    return GuideFollow(next, sent = next != row || placeOf(left.id) == null)
}

/**
 * Where focus is in the timetable. A row knows its own focus and only the hero reads [stop], so a step redraws
 * the two rows it touches.
 */
@Stable
internal class TimetableFocus(private val vm: TimetableViewModel, private val scope: CoroutineScope) {
    // Back on the page, the rows stand where they were left.
    val rows = LazyListState(vm.firstRow)

    /** Which rows show; null until the list was measured. */
    var whole by mutableStateOf<WholeRows?>(null)

    /** The row focus is on, or was last. */
    var row = 0
        private set

    /** Where the focused cell stands, as a share of the page's width [pane]: for the way up. */
    fun shareIn(pane: Dp): Float = LiveGuideMetrics.stripShare(cellMiddle(), pane)

    private fun cellMiddle(): Float {
        val cell = cell() ?: return 0.5f
        val shown = placeCell(cell.from, cell.to, vm.time.startMs, TimetableTime.SPAN_MS, width = 1f, rtl = false) ?: return 0.5f
        return (shown.left + shown.right) / 2
    }

    /** Focus is here, and was not sent elsewhere: when its row goes, it goes to the next one. */
    var active = false
        private set

    /** The channel focus came to last; null until it has been in this list. */
    var stop by mutableStateOf<TimetableStop?>(null)
        private set

    /** Focus should come here as soon as the list is read; null when nothing waits. */
    var entering by mutableStateOf<LiveEntry?>(null)

    private var turn = 0
    private var step: Job? = null

    /** Where a step is on its way to; a held key goes on from there. */
    private var pending: Int? = null
    private val requesters = HashMap<Long, FocusRequester>()
    private var shownKey: LiveKey? = null

    fun requester(id: Long): FocusRequester = requesters.getOrPut(id) { FocusRequester() }

    fun focused(row: Int, id: Long) {
        active = true
        this.row = row
        stop = TimetableStop(id, vm.list?.channels?.placeOf(id) ?: 0, ++turn)
    }

    /** Focus goes elsewhere: nothing on its way may bring it back. */
    fun leave() {
        active = false
        stay()
        entering = null
    }

    private fun stay() {
        step?.cancel()
        pending = null
    }

    /** The cell focus is on; null while the guide is read. */
    fun cell(): TimetableCell? = stop?.let { vm.loader.row(it.id).cells?.at(vm.time.cursorMs) }

    /** Where the time focus is on stands, seen from now. */
    fun cursorPlace(nowMs: Long): CursorPlace = LiveSteps.placeOf(vm.time.cursorMs, cell()?.programme, nowMs)

    fun channel(): ChannelEntity? = stop?.let { vm.loader.row(it.id).channel }

    /** One key; [above] and [start] are the ways out. */
    fun move(move: GridMove, above: () -> Unit, start: () -> Unit) {
        val now = System.currentTimeMillis()
        val rows = vm.list?.channels?.ids?.size ?: return
        when (val next = timetableStep(rows, pending ?: row, move, later = cursorPlace(now) == CursorPlace.LATER)) {
            is TimetableStep.To -> go(next.row)
            is TimetableStep.Time -> stop?.let { vm.loader.row(it.id).cells }?.let { vm.time.step(it, next.forward, now) }
            TimetableStep.Above -> { leave(); above() }
            TimetableStep.Start -> { leave(); start() }
            TimetableStep.Stay -> Unit
        }
    }

    val lastRow: Int get() = (vm.list?.channels?.ids?.size ?: 0) - 1

    /** CH+ and CH-. */
    fun jump(index: Int) { if (lastRow >= 0) go(index.coerceIn(0, lastRow)) }

    private fun go(target: Int) {
        val pressedAt = LivePerf.pressed()
        step?.cancel()
        // The usual case: the row is drawn and the list stands right, so it takes focus in this very frame.
        val here = inPlace(target) && ask(target)
        pending = if (here) null else target
        step = scope.launch {
            if (!here) {
                arrive(target)
                pending = null
            }
            withFrameNanos { }
            LivePerf.focusStep(target, pressedAt)
        }
    }

    /** Brings the row [target] into view and gives it focus; false when it did not take it. */
    suspend fun arrive(target: Int): Boolean {
        val whole = withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { whole }.first { it != null } } ?: return false
        val first = whole.firstFor(target, rows.firstVisibleItemIndex)
        if (first != rows.firstVisibleItemIndex || rows.firstVisibleItemScrollOffset != 0) rows.scrollToItem(first)
        withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { rows.shows(target) }.first { it } }
        withFrameNanos { }
        return ask(target)
    }

    /**
     * The list on screen is [list] now. Another one starts at its beginning and at now. In the same one focus
     * stays with its channel, and is sent after it when that stands elsewhere now or is gone.
     */
    fun follow(list: TimetableList, nowMs: Long) {
        if (list.key != shownKey) {
            val first = shownKey == null
            shownKey = list.key
            stay()
            row = 0
            stop = null
            if (first) return
            vm.time.toNow(nowMs)
            rows.requestScrollToItem(0)
            return
        }
        val left = stop ?: return
        val now = list.channels.followed(left, row)
        now.row?.let { row = it }
        // Also when the last channel went: the way in then leads to the pills or the category list.
        if (active && now.sent) entering = LiveEntry(list.key, GridTarget(left.listed, left.id))
    }

    private fun inPlace(target: Int): Boolean {
        if (!rows.shows(target)) return false
        val first = (whole ?: return false).firstFor(target, rows.firstVisibleItemIndex)
        return first == rows.firstVisibleItemIndex && rows.firstVisibleItemScrollOffset == 0
    }

    private fun ask(target: Int): Boolean {
        val id = vm.list?.channels?.ids?.getOrNull(target) ?: return false
        return runCatching { requester(id).requestFocus() }.getOrDefault(false)
    }

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L
    }
}

internal fun LazyListState.shows(index: Int): Boolean = layoutInfo.visibleItemsInfo.any { it.index == index }
