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
import tv.own.owntv.core.live.LiveGuideGroups
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.CursorPlace
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps

/** Focus came to the channel [id], at [listed] in the whole list; [turn] tells two visits of the same one apart. */
internal data class TimetableStop(val id: Long, val listed: Int, val turn: Int)

/** Where focus goes for [target]: to its channel on whichever side it stands, else to the nearest, and to the first without a wish. */
internal fun LiveGuideGroups.placeFor(target: GridTarget): TimetablePlace? {
    if (isEmpty) return null
    val id = target.channelId?.let { wanted -> if (placeOf(wanted) != null) wanted else nearest(target.index) }
        ?: return if (withGuide.isNotEmpty()) TimetablePlace.Row(0) else TimetablePlace.Card(0)
    val row = withGuide.indexOf(id)
    return if (row >= 0) TimetablePlace.Row(row) else TimetablePlace.Card(withoutGuide.indexOf(id))
}

/** Where focus is after its list changed: [place], null when no channel is left, and whether it has to be [sent] on. */
internal data class GuideFollow(val place: TimetablePlace?, val sent: Boolean)

/** The list that focus was [left] in, at [place], has these channels now. */
internal fun LiveGuideGroups.followed(left: TimetableStop, place: TimetablePlace): GuideFollow {
    val next = placeFor(GridTarget(left.listed, left.id))
    return GuideFollow(next, sent = next != place || placeOf(left.id) == null)
}

/**
 * Where focus is in the timetable. A row knows its own focus and only the hero reads [stop], so a step redraws
 * the two rows it touches.
 */
@Stable
internal class TimetableFocus(private val vm: TimetableViewModel, private val scope: CoroutineScope) {
    // Back on the page, the rows stand where they were left.
    val rows = LazyListState(vm.firstRow)
    val cards = LazyListState()
    val button = FocusRequester()

    /** Which rows show; null until the list was measured. */
    var whole by mutableStateOf<WholeRows?>(null)

    /** Where focus is, or was last. */
    var place: TimetablePlace = TimetablePlace.Row(0)
        private set

    /** Where the focused cell or card stands, as a share of the page's width [pane]: for the way up. */
    fun shareIn(pane: Dp): Float = when (val at = place) {
        is TimetablePlace.Row -> LiveGuideMetrics.stripShare(cellMiddle(), pane)
        is TimetablePlace.Card -> LiveGuideMetrics.timetableShare(cards.middleOf(at.index), pane)
        TimetablePlace.Button -> LiveGuideMetrics.timetableShare(1f, pane)
    }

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

    /** The card "without a guide" focus is on or was last; null on a row. */
    fun focusedCard(): Int? = stop?.let { (place as? TimetablePlace.Card)?.index }

    /** Focus should come here as soon as the list is read; null when nothing waits. */
    var entering by mutableStateOf<LiveEntry?>(null)

    private var card = 0
    private var turn = 0
    private var step: Job? = null

    /** Where a step is on its way to; a held key goes on from there. */
    private var pending: TimetablePlace? = null
    private val requesters = HashMap<Long, FocusRequester>()
    private var shownKey: LiveKey? = null

    fun requester(id: Long): FocusRequester = requesters.getOrPut(id) { FocusRequester() }

    fun focused(place: TimetablePlace, id: Long?) {
        active = true
        this.place = place
        if (place is TimetablePlace.Card) card = place.index
        if (id != null) stop = TimetableStop(id, vm.list?.groups?.placeOf(id) ?: 0, ++turn)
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

    /** The cell focus is on; null on a card, and while the guide is read. */
    fun cell(): TimetableCell? = if (place is TimetablePlace.Row) stop?.let { vm.loader.row(it.id).cells?.at(vm.time.cursorMs) } else null

    /** Where the time focus is on stands, seen from now. */
    fun cursorPlace(nowMs: Long): CursorPlace = LiveSteps.placeOf(vm.time.cursorMs, cell()?.programme, nowMs)

    fun channel(): ChannelEntity? = stop?.let { vm.loader.row(it.id).channel }

    /** One key; [above] and [start] are the ways out. */
    fun move(move: GridMove, above: () -> Unit, start: () -> Unit) {
        val now = System.currentTimeMillis()
        val steps = steps() ?: return
        when (val next = steps.step(pending ?: place, move, later = cursorPlace(now) == CursorPlace.LATER, card)) {
            is TimetableStep.To -> go(next.place)
            is TimetableStep.Time -> stop?.let { vm.loader.row(it.id).cells }?.let { vm.time.step(it, next.forward, now) }
            TimetableStep.Above -> { leave(); above() }
            TimetableStep.Start -> { leave(); start() }
            TimetableStep.Stay -> Unit
        }
    }

    /** CH+ and CH-: the row to go on from, and the way to one. */
    val rowIndex: Int get() = (place as? TimetablePlace.Row)?.index ?: steps()?.rows ?: 0
    val lastRow: Int get() = steps()?.let { it.rows - 1 + if (it.cards > 0) 1 else 0 } ?: 0

    fun jump(index: Int) { (steps()?.jump(index, card) as? TimetableStep.To)?.let { go(it.place) } }

    private fun steps(): TimetableSteps? = vm.list?.groups?.let { TimetableSteps(it.withGuide.size, it.withoutGuide.size, button = it.withGuide.isEmpty()) }

    private fun go(target: TimetablePlace) {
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
            LivePerf.focusStep((target as? TimetablePlace.Row)?.index ?: 0, pressedAt)
        }
    }

    /** Brings [target] into view and gives it focus; false when it did not take it. */
    suspend fun arrive(target: TimetablePlace): Boolean {
        if (target != TimetablePlace.Button && vm.list?.groups?.withGuide?.isNotEmpty() == true) {
            val whole = withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { whole }.first { it != null } } ?: return false
            val first = whole.firstFor((target as? TimetablePlace.Row)?.index ?: whole.rows, rows.firstVisibleItemIndex)
            if (first != rows.firstVisibleItemIndex || rows.firstVisibleItemScrollOffset != 0) rows.scrollToItem(first)
        }
        if (target is TimetablePlace.Card && !cards.shows(target.index)) cards.scrollToItem(target.index)
        withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { drawn(target) }.first { it } }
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
            place = TimetablePlace.Row(0)
            card = 0
            stop = null
            if (first) return
            vm.time.toNow(nowMs)
            rows.requestScrollToItem(0)
            cards.requestScrollToItem(0)
            return
        }
        val left = stop ?: return
        val now = list.groups.followed(left, place)
        now.place?.let { place = it }
        // Also when the last channel went: the way in then leads to the pills or the category list.
        if (active && now.sent) entering = LiveEntry(list.key, GridTarget(left.listed, left.id))
    }

    private fun drawn(target: TimetablePlace): Boolean = when (target) {
        is TimetablePlace.Row -> rows.shows(target.index)
        is TimetablePlace.Card -> cards.shows(target.index)
        TimetablePlace.Button -> true
    }

    private fun inPlace(target: TimetablePlace): Boolean {
        if (!drawn(target)) return false
        if (vm.list?.groups?.withGuide?.isEmpty() != false) return true
        val whole = whole ?: return false
        val first = whole.firstFor((target as? TimetablePlace.Row)?.index ?: whole.rows, rows.firstVisibleItemIndex)
        return first == rows.firstVisibleItemIndex && rows.firstVisibleItemScrollOffset == 0
    }

    private fun ask(target: TimetablePlace): Boolean {
        val groups = vm.list?.groups ?: return false
        val requester = when (target) {
            is TimetablePlace.Row -> groups.withGuide.getOrNull(target.index)?.let(::requester)
            is TimetablePlace.Card -> groups.withoutGuide.getOrNull(target.index)?.let(::requester)
            TimetablePlace.Button -> button
        } ?: return false
        return runCatching { requester.requestFocus() }.getOrDefault(false)
    }

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L
    }
}

internal fun LazyListState.shows(index: Int): Boolean = layoutInfo.visibleItemsInfo.any { it.index == index }

/** The middle of the item at [index] as a share of the list's width, from its start side. */
private fun LazyListState.middleOf(index: Int): Float {
    val item = layoutInfo.visibleItemsInfo.firstOrNull { it.index == index } ?: return 0.5f
    val room = (layoutInfo.viewportEndOffset - layoutInfo.viewportStartOffset).coerceAtLeast(1)
    return ((item.offset - layoutInfo.viewportStartOffset + item.size / 2f) / room).coerceIn(0f, 1f)
}
