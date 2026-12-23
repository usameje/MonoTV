package tv.own.owntv.features.live.mono

import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** How long the cards on screen must stay the same before their guide is read. */
private const val SETTLE_MS = 150L

/**
 * What is on now, for the cards on screen: one read for all of them once scrolling stops, and one for each new
 * [minute]. Nothing is read while the cards still change, and nothing per card.
 */
internal suspend fun <T> readNowInfo(
    visible: Flow<List<T>>,
    minute: Flow<Long>,
    settleMs: Long = SETTLE_MS,
    /** Reads what is not known yet. */
    ensure: (List<T>) -> Unit,
    /** Reads all of them again: programmes change on the minute. */
    refresh: (List<T>) -> Unit,
) = coroutineScope {
    var shown = emptyList<T>()
    launch {
        visible.distinctUntilChanged().collectLatest { cards ->
            delay(settleMs)
            shown = cards
            if (cards.isNotEmpty()) ensure(cards)
        }
    }
    launch { minute.distinctUntilChanged().drop(1).collect { if (shown.isNotEmpty()) refresh(shown) } }
}
