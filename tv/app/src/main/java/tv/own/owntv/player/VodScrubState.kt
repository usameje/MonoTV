package tv.own.owntv.player

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

internal const val VOD_SCRUB_COMMIT_TIMEOUT_MS = 2_500L
internal const val VOD_SCRUB_REPEAT_INTERVAL_MS = 180L
private const val VOD_SCRUB_TAP_CHAIN_WINDOW_MS = 600L

/** Comfortable VOD scrub step ramp: 10s initially, ramping smoothly to 20s and 30s on sustained hold. */
internal fun vodScrubStepMs(consecutiveSteps: Int, baseStepMs: Long): Long {
    val base = baseStepMs.coerceAtLeast(1_000L)
    return when {
        consecutiveSteps < 5 -> base
        consecutiveSteps < 12 -> maxOf(base, 20_000L)
        else -> maxOf(base, 30_000L)
    }
}

/**
 * Coordinates live keyframe frame-preview scrubbing in [PlayerHud]:
 * tracks the live preview timestamp, drives [PlaybackEngine.beginSeekPreview] /
 * [PlaybackEngine.previewSeekTo] / [PlaybackEngine.endSeekPreview], and auto-commits after idle.
 */
@Stable
internal class VodScrubState(
    private val player: PlaybackEngine,
    private val onFinished: (startedWithHudVisible: Boolean) -> Unit = {},
    private val clock: () -> Long = { runCatching { SystemClock.elapsedRealtime() }.getOrDefault(0L) },
) {
    var active: Boolean by mutableStateOf(false)
        private set
    var previewPositionMs: Long by mutableLongStateOf(0L)
        private set
    var stepTick: Int by mutableIntStateOf(0)
        private set
    var startedWithHudVisible: Boolean by mutableStateOf(true)
        private set

    private var consecutiveSteps: Int = 0
    private var lastStepAtMs: Long = -1L
    private var lastForward: Boolean? = null

    fun stepFromKey(
        forward: Boolean,
        repeatCount: Int,
        baseStepMs: Long,
        currentPositionMs: Long,
        durationMs: Long,
        hudVisible: Boolean = true,
    ) {
        if (durationMs <= 0L || player.isLiveContent) return
        val now = clock()
        if (repeatCount > 0 && active && lastStepAtMs >= 0L && (now - lastStepAtMs) < VOD_SCRUB_REPEAT_INTERVAL_MS) {
            return
        }
        if (!active || lastForward != forward || (repeatCount == 0 && lastStepAtMs >= 0L && (now - lastStepAtMs) > VOD_SCRUB_TAP_CHAIN_WINDOW_MS)) {
            consecutiveSteps = 0
        }
        val stepSize = vodScrubStepMs(consecutiveSteps, baseStepMs)
        lastForward = forward
        lastStepAtMs = now
        consecutiveSteps++
        step(if (forward) stepSize else -stepSize, currentPositionMs, durationMs, hudVisible)
    }

    fun step(
        deltaMs: Long,
        currentPositionMs: Long,
        durationMs: Long,
        hudVisible: Boolean = true,
    ) {
        if (durationMs <= 0L || player.isLiveContent) return
        val base = if (active) {
            previewPositionMs
        } else {
            startedWithHudVisible = hudVisible
            player.beginSeekPreview()
            active = true
            currentPositionMs.coerceIn(0L, durationMs)
        }
        val next = (base + deltaMs).coerceIn(0L, durationMs)
        previewPositionMs = next
        stepTick++
        player.previewSeekTo(next)
    }

    fun commit(): Boolean {
        if (!active) return startedWithHudVisible
        val target = previewPositionMs
        val keepHud = startedWithHudVisible
        resetStepRamp()
        active = false
        player.endSeekPreview(target)
        onFinished(keepHud)
        return keepHud
    }

    fun cancel(notify: Boolean = true): Boolean {
        if (!active) return startedWithHudVisible
        val keepHud = startedWithHudVisible
        resetStepRamp()
        active = false
        player.endSeekPreview(null)
        if (notify) onFinished(keepHud)
        return keepHud
    }

    private fun resetStepRamp() {
        consecutiveSteps = 0
        lastStepAtMs = -1L
        lastForward = null
    }
}

@Composable
internal fun rememberVodScrubState(
    player: PlaybackEngine,
    cancelNow: Boolean,
    onFinished: (startedWithHudVisible: Boolean) -> Unit = {},
): VodScrubState {
    val currentOnFinished by rememberUpdatedState(onFinished)
    val state = remember(player) {
        VodScrubState(player = player, onFinished = { currentOnFinished(it) })
    }
    LaunchedEffect(cancelNow) {
        if (cancelNow && state.active) state.cancel()
    }
    LaunchedEffect(state.active, state.stepTick) {
        if (state.active) {
            delay(VOD_SCRUB_COMMIT_TIMEOUT_MS)
            state.commit()
        }
    }
    DisposableEffect(player) {
        onDispose { state.cancel(notify = false) }
    }
    return state
}
