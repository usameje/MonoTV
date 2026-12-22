package tv.own.owntv.core.home.mono

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The live channel an engine is on ([contentKey]) and the best picture of it this device can play, null while
 * that is unknown or must not count: a file of a fixed length (a provider's filler clip) or a saved copy.
 */
data class LivePicture(val contentKey: String, val size: Pair<Int, Int>? = null)

/**
 * Stores the real quality of live channels, from every engine that plays one: preview, full screen or a
 * Multiview tile. Nothing is opened or asked to learn it.
 *
 * A size counts after [HOLD_MS] of playing without a change, a smaller one than stored after [HOLD_SMALLER_MS]
 * (some providers send a "channel offline" picture as a normal stream). At most one write per visit; a visit
 * lasts until the engine goes to another channel or stops, not over a reconnect.
 */
class LiveQualityRecorder(
    private val store: VideoResolutionStore,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    // Main, as in [VideoResolutionRecorder]: the engines change what they say on the main thread.
    private val scope by lazy { CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate) }

    /** For an engine as old as the app; one that comes and goes calls [watch] in its own scope. */
    fun attach(pictures: Flow<LivePicture?>, playing: Flow<Boolean>) {
        scope.launch { watch(pictures, playing) }
    }

    /** Follows one engine until cancelled. [playing] is false while it is paused, loading or failed. */
    suspend fun watch(pictures: Flow<LivePicture?>, playing: Flow<Boolean>) {
        var visit = Visit(null)
        combine(pictures, playing, ::Pair).collectLatest { (picture, plays) ->
            if (picture?.contentKey != visit.contentKey) visit = Visit(picture?.contentKey)
            val size = picture?.size ?: return@collectLatest
            if (size != visit.size) {
                visit.size = size
                visit.heldMs = 0
            }
            if (plays && !visit.done) hold(visit, size)
        }
    }

    private suspend fun hold(visit: Visit, size: Pair<Int, Int>) {
        val key = visit.key ?: return
        val from = clock()
        val before = visit.heldMs
        try {
            if (before < HOLD_MS) {
                delay(HOLD_MS - before)
                write(visit, key, size, smaller = false)
            }
            if (!visit.done) {
                delay((HOLD_SMALLER_MS - maxOf(before, HOLD_MS)).coerceAtLeast(0))
                write(visit, key, size, smaller = true)
            }
        } finally {
            visit.heldMs = before + (clock() - from)
        }
    }

    /** Never half done: an engine that is let go in this moment must not lose or repeat it. */
    private suspend fun write(visit: Visit, key: VideoContentKey, size: Pair<Int, Int>, smaller: Boolean) = withContext(NonCancellable) {
        if (store.recordPlayback(key, size.first, size.second, allowLower = smaller)) visit.done = true
    }

    private class Visit(val contentKey: String?) {
        val key = VideoContentKey.parse(contentKey)?.takeIf { it.contentType == VideoContentKey.LIVE }
        var size: Pair<Int, Int>? = null

        /** How long [size] has played, without the pauses. */
        var heldMs = 0L

        /** Written once: nothing more in this visit. */
        var done = false
    }

    private companion object {
        const val HOLD_MS = 10_000L
        const val HOLD_SMALLER_MS = 30_000L
    }
}
