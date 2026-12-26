package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay

internal const val VOD_SCRUB_COMMIT_TIMEOUT_MS = 2_500L

/**
 * Coordinates live keyframe frame-preview scrubbing in [PlayerHud]:
 * tracks the live preview timestamp, drives [PlaybackEngine.beginSeekPreview] /
 * [PlaybackEngine.previewSeekTo] / [PlaybackEngine.endSeekPreview], and auto-commits after idle.
 */
@Stable
internal class VodScrubState(
    private val player: PlaybackEngine,
) {
    var active: Boolean by mutableStateOf(false)
        private set
    var previewPositionMs: Long by mutableLongStateOf(0L)
        private set
    var stepTick: Int by mutableIntStateOf(0)
        private set

    fun step(deltaMs: Long, currentPositionMs: Long, durationMs: Long) {
        if (durationMs <= 0L || player.isLiveContent) return
        val base = if (active) {
            previewPositionMs
        } else {
            player.beginSeekPreview()
            active = true
            currentPositionMs.coerceIn(0L, durationMs)
        }
        val next = (base + deltaMs).coerceIn(0L, durationMs)
        previewPositionMs = next
        stepTick++
        player.previewSeekTo(next)
    }

    fun commit() {
        if (!active) return
        val target = previewPositionMs
        active = false
        player.endSeekPreview(target)
    }

    fun cancel() {
        if (!active) return
        active = false
        player.endSeekPreview(null)
    }
}

@Composable
internal fun rememberVodScrubState(
    player: PlaybackEngine,
    cancelNow: Boolean,
): VodScrubState {
    val state = remember(player) { VodScrubState(player) }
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
        onDispose { state.cancel() }
    }
    return state
}
