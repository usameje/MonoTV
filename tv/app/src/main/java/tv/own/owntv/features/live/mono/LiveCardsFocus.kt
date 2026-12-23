package tv.own.owntv.features.live.mono

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.features.live.LivePerf

/** A channel took focus; [turn] tells two visits of the same one apart, so a failed preview is tried again. */
internal data class CardFocus(val channel: ChannelEntity, val turn: Int)

/** Where a channel card takes its focus, and whom it tells: the grid, or a row of Home. */
internal interface CardPlace {
    fun requester(index: Int): FocusRequester
    fun focused(index: Int, channel: ChannelEntity)
}

/**
 * Where focus is in the card grid. No card and no part of the page reads it while drawing: a card knows its own
 * focus, and the hero waits for focus to rest. So a step redraws the two cards it touches.
 */
@Stable
internal class LiveCardsFocus(val grid: LazyGridState, private val scope: CoroutineScope) : CardPlace {
    /** The card focus is on, or was on last. */
    var index = 0
        private set
    var inGrid = false

    /** The channel focus came to last; null until it has been in this list. */
    var latest by mutableStateOf<CardFocus?>(null)
        private set

    /** Focus should go into the grid as soon as the list has the card; null when nothing waits. */
    var entering by mutableStateOf<LiveEntry?>(null)

    /** How far off screen the next row may lie and still be brought in before focus goes to it; in pixels. */
    var reach = 0f

    private val cards = HashMap<Int, FocusRequester>()
    private var step: Job? = null

    /** The card a step is on its way to; a held key goes on from there. */
    private var pending: Int? = null
    private var turn = 0

    override fun requester(index: Int): FocusRequester = cards.getOrPut(index) { FocusRequester() }

    fun request(index: Int): Boolean = runCatching { requester(index).requestFocus() }.getOrDefault(false)

    override fun focused(index: Int, channel: ChannelEntity) {
        this.index = index
        latest = CardFocus(channel, ++turn)
    }

    /** The focused channel stands at [index] now; its card kept the focus. */
    fun movedTo(index: Int) { this.index = index }

    /** Another list is on screen. */
    fun reset() {
        leave()
        index = 0
        latest = null
    }

    /** Focus goes elsewhere: nothing on its way may bring it back. */
    fun leave() {
        step?.cancel()
        pending = null
        entering = null
    }

    /** One step from the card focus is on, or on its way to. */
    fun move(steps: LiveGridSteps, move: GridMove, exits: LiveGridExits) {
        val from = pending ?: index
        when (val next = steps.step(from, move)) {
            is GridStep.To -> go(next.index, next.reveal)
            GridStep.Above -> { leave(); exits.above(steps.columnOf(from)) }
            GridStep.Start -> { leave(); exits.start() }
            GridStep.Stay -> Unit
        }
    }

    fun jump(steps: LiveGridSteps, index: Int) {
        steps.nearest(index)?.let { go(it, steps.revealOf(it)) }
    }

    private fun go(target: Int, reveal: Int) {
        val pressedAt = LivePerf.pressed()
        step?.cancel()
        // Only whole rows stand on screen, so the next one is often just outside: a small push draws it.
        if (!grid.shows(target)) grid.layoutInfo.visibleItemsInfo.firstOrNull()?.let { grid.dispatchRawDelta(if (target < it.index) -reach else reach) }
        // The usual case: the card is drawn, so it takes focus in this very frame and the grid follows.
        val here = grid.shows(target) && (reveal == target || grid.showsWhole(reveal)) && request(target)
        pending = if (here) null else target
        step = scope.launch {
            if (!here) {
                grid.scrollToItem(reveal)
                withTimeoutOrNull(PLACE_TIMEOUT_MS) { snapshotFlow { grid.shows(target) }.first { it } }
                withFrameNanos { }
                request(target)
                pending = null
            }
            withFrameNanos { }
            LivePerf.focusStep(target, pressedAt)
        }
    }

    private companion object {
        const val PLACE_TIMEOUT_MS = 500L
    }
}
