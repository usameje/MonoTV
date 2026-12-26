package tv.own.owntv.player

import android.os.SystemClock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Engine-agnostic backend hooks for [SeekPreviewController], keeping coalescing, throttling,
 * slow-server adaptive backoff, and state restoration cleanly unit-testable.
 */
internal interface SeekPreviewBackend {
    fun isSeekable(): Boolean
    fun durationMs(): Long
    fun currentPositionMs(): Long
    fun isPlaying(): Boolean
    fun isMuted(): Boolean
    fun setPaused(paused: Boolean)
    fun setPreviewMuted(muted: Boolean)
    fun setFastSeekMode(enabled: Boolean)
    fun seekKeyframePreview(positionMs: Long)
    fun seekExact(positionMs: Long)
}

/**
 * Coordinates live keyframe frame-preview scrubbing directly on the active video surface
 * (single HTTP connection, zero secondary decoders).
 *
 * - Coalesces rapid D-pad steps by keeping only the latest target position.
 * - Throttles dispatches to [MIN_PREVIEW_INTERVAL_MS] (280 ms) and waits for the previous
 *   preview frame to render before dispatching the next, bounded by [IN_FLIGHT_TIMEOUT_MS]
 *   (1200 ms) so slow servers never stall D-pad responsiveness.
 * - Adaptively backs off to [SLOW_BACKOFF_INTERVAL_MS] (1200 ms) when seeks take >=
 *   [SLOW_SEEK_THRESHOLD_MS] (600 ms) or time out, and recovers once seeks return fast.
 */
internal class SeekPreviewController(
    private val scope: CoroutineScope,
    private val backend: SeekPreviewBackend,
    private val clock: () -> Long = SystemClock::elapsedRealtime,
) {
    var active: Boolean = false
        private set

    private var wasPlaying = false
    private var wasMuted = false
    private var originPositionMs = 0L
    private var pendingTargetMs: Long? = null
    private var lastDispatchedMs: Long? = null
    private var lastDispatchAtMs = -1L
    private var seekInFlight = false
    private var currentIntervalMs = MIN_PREVIEW_INTERVAL_MS
    private var dispatchJob: Job? = null

    fun begin() {
        if (active || !backend.isSeekable()) return
        active = true
        wasPlaying = backend.isPlaying()
        wasMuted = backend.isMuted()
        originPositionMs = clampPosition(backend.currentPositionMs())
        pendingTargetMs = null
        lastDispatchedMs = null
        lastDispatchAtMs = -1L
        seekInFlight = false
        currentIntervalMs = MIN_PREVIEW_INTERVAL_MS
        cancelTimer()
        backend.setFastSeekMode(true)
        backend.setPreviewMuted(true)
        if (wasPlaying) backend.setPaused(true)
    }

    fun previewTo(positionMs: Long) {
        if (!active) return
        pendingTargetMs = clampPosition(positionMs)
        maybeDispatch()
    }

    fun onFrameRendered() {
        if (!active || !seekInFlight) return
        val rtt = (clock() - lastDispatchAtMs).coerceAtLeast(0L)
        seekInFlight = false
        currentIntervalMs = if (rtt >= SLOW_SEEK_THRESHOLD_MS) {
            SLOW_BACKOFF_INTERVAL_MS
        } else {
            MIN_PREVIEW_INTERVAL_MS
        }
        cancelTimer()
        if (pendingTargetMs != null) maybeDispatch()
    }

    fun end(commitPositionMs: Long?) {
        if (!active) return
        val restorePlaying = wasPlaying
        val restoreMuted = wasMuted
        val target = clampPosition(commitPositionMs ?: originPositionMs)
        clearState()
        backend.setFastSeekMode(false)
        backend.seekExact(target)
        backend.setPreviewMuted(restoreMuted)
        backend.setPaused(!restorePlaying)
    }

    /** Safe teardown on stop(), release(), or item change so player never stays muted or in CLOSEST_SYNC. */
    fun abort() {
        if (!active) return
        val restoreMuted = wasMuted
        clearState()
        backend.setFastSeekMode(false)
        backend.setPreviewMuted(restoreMuted)
    }

    private fun maybeDispatch() {
        if (!active || pendingTargetMs == null) return
        val now = clock()
        val elapsed = if (lastDispatchAtMs >= 0L) (now - lastDispatchAtMs).coerceAtLeast(0L) else Long.MAX_VALUE
        if (seekInFlight) {
            if (elapsed < IN_FLIGHT_TIMEOUT_MS) {
                scheduleWake(IN_FLIGHT_TIMEOUT_MS - elapsed)
                return
            }
            seekInFlight = false
            currentIntervalMs = SLOW_BACKOFF_INTERVAL_MS
        }
        if (lastDispatchAtMs >= 0L && elapsed < currentIntervalMs) {
            scheduleWake(currentIntervalMs - elapsed)
            return
        }
        val target = pendingTargetMs ?: return
        pendingTargetMs = null
        cancelTimer()
        if (target == lastDispatchedMs) return
        lastDispatchedMs = target
        lastDispatchAtMs = now
        seekInFlight = true
        backend.seekKeyframePreview(target)
        scheduleWake(IN_FLIGHT_TIMEOUT_MS)
    }

    private fun scheduleWake(delayMs: Long) {
        if (dispatchJob?.isActive == true) return
        dispatchJob = scope.launch {
            delay(delayMs.coerceAtLeast(1L))
            dispatchJob = null
            if (!active) return@launch
            if (seekInFlight && (clock() - lastDispatchAtMs) >= IN_FLIGHT_TIMEOUT_MS) {
                seekInFlight = false
                currentIntervalMs = SLOW_BACKOFF_INTERVAL_MS
            }
            if (pendingTargetMs != null) maybeDispatch()
        }
    }

    private fun clampPosition(ms: Long): Long {
        val dur = backend.durationMs()
        return if (dur > 0L) ms.coerceIn(0L, dur) else ms.coerceAtLeast(0L)
    }

    private fun clearState() {
        active = false
        pendingTargetMs = null
        lastDispatchedMs = null
        lastDispatchAtMs = -1L
        seekInFlight = false
        currentIntervalMs = MIN_PREVIEW_INTERVAL_MS
        cancelTimer()
    }

    private fun cancelTimer() {
        dispatchJob?.cancel()
        dispatchJob = null
    }

    companion object {
        const val MIN_PREVIEW_INTERVAL_MS = 280L
        const val SLOW_SEEK_THRESHOLD_MS = 600L
        const val SLOW_BACKOFF_INTERVAL_MS = 1_200L
        const val IN_FLIGHT_TIMEOUT_MS = 1_200L
    }
}
