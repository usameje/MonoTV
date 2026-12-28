package tv.own.owntv.ui.components.mono.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import kotlin.math.abs
import kotlinx.coroutines.flow.first

/** The time until the next episode starts, as the player reports it, and whether that time is running. */
internal class NextCountdown(val msLeft: () -> Long, val running: () -> Boolean, val speed: () -> Double)

/**
 * Turns the player's reports of the time left, which arrive up to a second apart, into one even movement.
 * Between two reports it runs on by itself; a small difference is made up by running faster or slower, a
 * large one (a seek) is taken over at once.
 */
internal class SmoothCountdown(first: Long) {
    private var reported = first
    private var sinceReport = 0.0
    private var left = first.toDouble()
    private var total = first.coerceAtLeast(1L).toDouble()

    /** How much of the wait is over, 0 to 1. */
    val fraction: Float get() = (1.0 - left / total).coerceIn(0.0, 1.0).toFloat()

    fun advance(elapsedMs: Long, report: Long, running: Boolean, speed: Double) {
        val step = if (running) elapsedMs * speed else 0.0
        val fresh = report != reported
        val moving = running && (fresh || sinceReport < LONGEST_GAP_MS)
        reported = report
        sinceReport = if (fresh) 0.0 else (sinceReport + step).coerceAtMost(LONGEST_GAP_MS)
        val target = reported - sinceReport
        val behind = left - target
        left = when {
            abs(behind) > SEEK_MS -> target
            behind > 0 -> left - minOf(behind, step * CATCH_UP)
            moving -> left - step * EASE_OFF
            else -> left
        }
        total = maxOf(total, left)
    }

    private companion object {
        /** A report is a whole second of video at most behind the last one; without one the video is stalled. */
        const val LONGEST_GAP_MS = 1_200.0
        const val SEEK_MS = 1_500.0
        const val CATCH_UP = 1.5
        const val EASE_OFF = 0.5
    }
}

/** The fill of the countdown button, new on every frame while [countdown] runs. Read it only where it is drawn. */
@Composable
internal fun rememberCountdownFill(countdown: NextCountdown): State<Float> {
    val latest by rememberUpdatedState(countdown)
    val fill = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(Unit) {
        val smooth = SmoothCountdown(latest.msLeft())
        var last = withFrameMillis { it }
        while (true) {
            if (!latest.running()) {
                // Paused: no frames are asked for until it runs again or the viewer seeks.
                val seen = latest.msLeft()
                snapshotFlow { latest.running() || latest.msLeft() != seen }.first { it }
                last = withFrameMillis { it }
            }
            val now = withFrameMillis { it }
            smooth.advance(now - last, latest.msLeft(), latest.running(), latest.speed())
            last = now
            fill.floatValue = smooth.fraction
        }
    }
    return fill
}
