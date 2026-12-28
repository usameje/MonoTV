package tv.own.owntv.ui.components.mono.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The fill of the next-episode button, from reports that come a whole second apart. */
class SmoothCountdownTest {
    private val frame = 20L

    /** Runs [ms] of video from [from] milliseconds left, reported once a second, and returns the fill of each frame. */
    private fun SmoothCountdown.play(from: Long, ms: Long): List<Float> = (frame..ms step frame).map { t ->
        advance(frame, from - t / 1_000 * 1_000, running = true, speed = 1.0)
        fraction
    }

    @Test
    fun theFillMovesEvenlyFromStartToEnd() {
        val fills = SmoothCountdown(10_000).play(from = 10_000, ms = 10_000)
        val steps = (listOf(0f) + fills).zipWithNext { a, b -> b - a }
        // One frame is a five-hundredth of ten seconds; nowhere a jump, nowhere a stop.
        assertTrue(steps.all { it in 0.0009f..0.0031f })
        assertEquals(0.5f, fills[fills.size / 2], 0.01f)
        assertEquals(1f, fills.last(), 0.01f)
    }

    @Test
    fun aLateReportIsMadeUpWithoutAJump() {
        val countdown = SmoothCountdown(10_000)
        countdown.play(from = 10_000, ms = 980)
        val before = countdown.fraction
        countdown.advance(frame, 8_800, running = true, speed = 1.0)
        assertTrue(countdown.fraction - before < 0.004f)
    }

    @Test
    fun pauseHoldsTheFill() {
        val countdown = SmoothCountdown(10_000)
        countdown.play(from = 10_000, ms = 3_500)
        val before = countdown.fraction
        repeat(100) { countdown.advance(frame, 7_000, running = false, speed = 1.0) }
        assertEquals(before, countdown.fraction, 0f)
    }

    @Test
    fun aStalledVideoStopsTheFill() {
        val countdown = SmoothCountdown(10_000)
        repeat(500) { countdown.advance(frame, 10_000, running = true, speed = 1.0) }
        assertEquals(0.12f, countdown.fraction, 0.01f)
    }

    @Test
    fun aSeekIsTakenOverAtOnceEvenWhilePaused() {
        val countdown = SmoothCountdown(10_000)
        countdown.play(from = 10_000, ms = 2_000)
        countdown.advance(frame, 4_000, running = false, speed = 1.0)
        assertEquals(0.6f, countdown.fraction, 0.01f)
        countdown.advance(frame, 9_000, running = false, speed = 1.0)
        assertEquals(0.1f, countdown.fraction, 0.01f)
    }
}
