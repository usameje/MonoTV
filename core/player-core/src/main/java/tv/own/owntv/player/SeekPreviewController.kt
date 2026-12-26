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
    fun engineName(): String = "unknown"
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
 * - Never interrupts an in-flight keyframe decode prematurely: keeps `seekInFlight = true` until
 *   [onFrameRendered] fires, guarded only by a generous [IN_FLIGHT_DEADLOCK_MS] (4000 ms) deadlock
 *   timer so slow IPTV HTTP range seeks finish decoding and visibly update the screen.
 * - Once [onFrameRendered] fires, dispatches the latest coalesced target immediately while
 *   respecting [MIN_PREVIEW_INTERVAL_MS] (280 ms) for fast cached seeks.
 */
internal class SeekPreviewController(
    private val scope: CoroutineScope,
    private val backend: SeekPreviewBackend,
    private val log: (String) -> Unit = { msg -> runCatching { android.util.Log.d(LOG_TAG, msg) } },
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
        cancelTimer()
        log("begin(engine=${backend.engineName()}, originMs=$originPositionMs)")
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
        val elapsed = (clock() - lastDispatchAtMs).coerceAtLeast(0L)
        seekInFlight = false
        cancelTimer()
        log("frameReady(engine=${backend.engineName()}, elapsedMs=$elapsed)")
        if (pendingTargetMs != null) maybeDispatch()
    }

    fun end(commitPositionMs: Long?) {
        if (!active) return
        val restorePlaying = wasPlaying
        val restoreMuted = wasMuted
        val target = clampPosition(commitPositionMs ?: originPositionMs)
        val engine = backend.engineName()
        if (commitPositionMs != null) {
            log("commit(engine=$engine, targetMs=$target)")
        } else {
            log("cancel(engine=$engine, originMs=$target)")
        }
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
        log("cancel(engine=${backend.engineName()}, abort=true)")
        clearState()
        backend.setFastSeekMode(false)
        backend.setPreviewMuted(restoreMuted)
    }

    private fun maybeDispatch() {
        if (!active || pendingTargetMs == null) return
        val now = clock()
        val elapsed = if (lastDispatchAtMs >= 0L) (now - lastDispatchAtMs).coerceAtLeast(0L) else Long.MAX_VALUE
        if (seekInFlight) {
            if (elapsed < IN_FLIGHT_DEADLOCK_MS) {
                scheduleWake(IN_FLIGHT_DEADLOCK_MS - elapsed)
                return
            }
            seekInFlight = false
            log("deadlockTimeout(engine=${backend.engineName()}, elapsedMs=$elapsed)")
        }
        if (lastDispatchAtMs >= 0L && elapsed < MIN_PREVIEW_INTERVAL_MS) {
            scheduleWake(MIN_PREVIEW_INTERVAL_MS - elapsed)
            return
        }
        val target = pendingTargetMs ?: return
        pendingTargetMs = null
        cancelTimer()
        if (target == lastDispatchedMs) return
        lastDispatchedMs = target
        lastDispatchAtMs = now
        seekInFlight = true
        log("dispatch(engine=${backend.engineName()}, targetMs=$target)")
        backend.seekKeyframePreview(target)
        scheduleWake(IN_FLIGHT_DEADLOCK_MS)
    }

    private fun scheduleWake(delayMs: Long) {
        if (dispatchJob?.isActive == true) return
        dispatchJob = scope.launch {
            delay(delayMs.coerceAtLeast(1L))
            dispatchJob = null
            if (!active) return@launch
            if (seekInFlight) {
                val elapsed = (clock() - lastDispatchAtMs).coerceAtLeast(0L)
                if (elapsed >= IN_FLIGHT_DEADLOCK_MS) {
                    seekInFlight = false
                    log("deadlockTimeout(engine=${backend.engineName()}, elapsedMs=$elapsed)")
                }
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
        cancelTimer()
    }

    private fun cancelTimer() {
        dispatchJob?.cancel()
        dispatchJob = null
    }

    companion object {
        const val LOG_TAG = "SeekPreview"
        const val MIN_PREVIEW_INTERVAL_MS = 280L
        const val IN_FLIGHT_DEADLOCK_MS = 4_000L
    }
}
