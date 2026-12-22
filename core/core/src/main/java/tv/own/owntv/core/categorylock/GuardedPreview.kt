package tv.own.owntv.core.categorylock

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A preview that asks before it plays: nothing changes until [mayPlay] says yes, so a screen that still
 * remembers an item from before a relock or a profile switch cannot start it. One already running is
 * stopped when its category is sealed. Main thread only.
 */
class GuardedPreview<T : Any>(
    private val scope: CoroutineScope,
    sealedCategoryIds: Flow<Set<Long>>,
    categoryOf: (T) -> Long?,
    /** Reads the locks and the profile fresh. */
    private val mayPlay: suspend (T) -> Boolean,
    /** Shows the item; false when it did not take the preview (something else plays). */
    private val start: (T) -> Boolean,
    private val stop: () -> Unit,
) {
    private val _shown = MutableStateFlow<T?>(null)

    /** What the preview shows; null before one started and once it ended. */
    val shown: StateFlow<T?> = _shown.asStateFlow()

    private var check: Job? = null

    init {
        scope.launch {
            _shown.whileSealed(sealedCategoryIds, categoryOf).collect {
                if (_shown.value == it) { ended(); stop() }
            }
        }
    }

    /** Previews [item] if it may play now; the latest request wins. */
    fun request(item: T) {
        check?.cancel()
        check = scope.launch { if (mayPlay(item) && start(item)) _shown.value = item }
    }

    /** The preview stopped, or a tune took over: a check still running must not start one. */
    fun ended() {
        check?.cancel()
        _shown.value = null
    }
}
