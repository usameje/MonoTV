package tv.own.owntv.player

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SeekPreviewControllerTest {

    private class FakeBackend(
        var seekable: Boolean = true,
        var duration: Long = 3_600_000L,
        var position: Long = 600_000L,
        var playing: Boolean = true,
        var muted: Boolean = false,
    ) : SeekPreviewBackend {
        val fastSeekHistory = mutableListOf<Boolean>()
        val pauseHistory = mutableListOf<Boolean>()
        val muteHistory = mutableListOf<Boolean>()
        val previewSeeks = mutableListOf<Long>()
        val exactSeeks = mutableListOf<Long>()

        override fun isSeekable(): Boolean = seekable
        override fun durationMs(): Long = duration
        override fun currentPositionMs(): Long = position
        override fun isPlaying(): Boolean = playing
        override fun isMuted(): Boolean = muted
        override fun setPaused(paused: Boolean) {
            playing = !paused
            pauseHistory += paused
        }
        override fun setPreviewMuted(muted: Boolean) {
            this.muted = muted
            muteHistory += muted
        }
        override fun setFastSeekMode(enabled: Boolean) {
            fastSeekHistory += enabled
        }
        override fun seekKeyframePreview(positionMs: Long) {
            previewSeeks += positionMs
        }
        override fun seekExact(positionMs: Long) {
            exactSeeks += positionMs
        }
    }

    @Test
    fun noOpOnLiveStreams() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(seekable = false)
        val controller = SeekPreviewController(scope, backend) { scope.testScheduler.currentTime }

        controller.begin()
        controller.previewTo(10_000L)
        controller.end(10_000L)

        assertFalse(controller.active)
        assertTrue(backend.fastSeekHistory.isEmpty())
        assertTrue(backend.muteHistory.isEmpty())
        assertTrue(backend.pauseHistory.isEmpty())
        assertTrue(backend.previewSeeks.isEmpty())
        assertTrue(backend.exactSeeks.isEmpty())
    }

    @Test
    fun beginCoalescedPreviewAndCommit_restoresExactModeMuteAndPlayState() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(position = 600_000L, playing = true, muted = false)
        val controller = SeekPreviewController(scope, backend) { scope.testScheduler.currentTime }

        controller.begin()
        assertTrue(controller.active)
        assertEquals(listOf(true), backend.fastSeekHistory)
        assertEquals(listOf(true), backend.muteHistory)
        assertEquals(listOf(true), backend.pauseHistory)

        // First preview dispatches immediately; rapid subsequent steps coalesce to the latest target.
        controller.previewTo(610_000L)
        controller.previewTo(620_000L)
        controller.previewTo(630_000L)
        controller.previewTo(640_000L)
        assertEquals(listOf(610_000L), backend.previewSeeks)

        // Frame renders quickly (100ms), then throttle completes at 280ms and dispatches only 640_000L.
        scope.advanceTimeBy(100L)
        scope.runCurrent()
        controller.onFrameRendered()
        assertEquals(listOf(610_000L), backend.previewSeeks)

        scope.advanceTimeBy(SeekPreviewController.MIN_PREVIEW_INTERVAL_MS - 100L)
        scope.runCurrent()
        assertEquals(listOf(610_000L, 640_000L), backend.previewSeeks)

        // Commit restores CLOSEST_SYNC -> EXACT, seeks exact, unmutes, and resumes playback.
        controller.end(640_000L)
        assertFalse(controller.active)
        assertEquals(listOf(true, false), backend.fastSeekHistory)
        assertEquals(listOf(640_000L), backend.exactSeeks)
        assertEquals(listOf(true, false), backend.muteHistory)
        assertEquals(listOf(true, false), backend.pauseHistory)
    }

    @Test
    fun cancelSnapsBackToOriginAndPreservesPriorPausedAndMutedState() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(position = 120_000L, playing = false, muted = true)
        val controller = SeekPreviewController(scope, backend) { scope.testScheduler.currentTime }

        controller.begin()
        assertTrue(backend.pauseHistory.isEmpty()) // already paused
        controller.previewTo(900_000L)
        assertEquals(listOf(900_000L), backend.previewSeeks)

        // Cancel (commitPositionMs == null) snaps back to pre-scrub origin (120_000L) and keeps paused + muted.
        controller.end(null)
        assertFalse(controller.active)
        assertEquals(listOf(true, false), backend.fastSeekHistory)
        assertEquals(listOf(120_000L), backend.exactSeeks)
        assertEquals(listOf(true, true), backend.muteHistory)
        assertEquals(listOf(true), backend.pauseHistory)
    }

    @Test
    fun inFlightIptvSeekNotCancelledAt1200ms_dispatchesCoalescedTargetImmediatelyOnFrameReady() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(position = 100_000L)
        val logs = mutableListOf<String>()
        val controller = SeekPreviewController(scope, backend, log = { logs += it }) { scope.testScheduler.currentTime }

        controller.begin()
        controller.previewTo(200_000L)
        controller.previewTo(300_000L)
        controller.previewTo(350_000L)
        assertEquals(listOf(200_000L), backend.previewSeeks)

        // Must NOT cancel/replace in-flight seek at 1200ms or 2500ms while IPTV keyframe is decoding.
        scope.advanceTimeBy(1_200L)
        scope.runCurrent()
        assertEquals(listOf(200_000L), backend.previewSeeks)

        scope.advanceTimeBy(1_300L) // t = 2500ms
        scope.runCurrent()
        assertEquals(listOf(200_000L), backend.previewSeeks)

        // The instant onFrameRendered() fires at 2500ms, the coalesced target (350_000L) dispatches immediately.
        controller.onFrameRendered()
        assertEquals(listOf(200_000L, 350_000L), backend.previewSeeks)
        assertTrue(logs.any { it.startsWith("begin(") })
        assertTrue(logs.any { it.startsWith("dispatch(") })
        assertTrue(logs.any { it.startsWith("frameReady(") && it.contains("elapsedMs=2500") })

        // Deadlock guard still releases at IN_FLIGHT_DEADLOCK_MS (4000ms) if a frame never arrives.
        controller.previewTo(450_000L)
        scope.advanceTimeBy(SeekPreviewController.IN_FLIGHT_DEADLOCK_MS - 1L)
        scope.runCurrent()
        assertEquals(listOf(200_000L, 350_000L), backend.previewSeeks)

        scope.advanceTimeBy(1L)
        scope.runCurrent()
        assertEquals(listOf(200_000L, 350_000L, 450_000L), backend.previewSeeks)
    }

    @Test
    fun cachedFastSeekFrameReadyRespectsMinPreviewInterval() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(position = 100_000L)
        val controller = SeekPreviewController(scope, backend) { scope.testScheduler.currentTime }

        controller.begin()
        controller.previewTo(110_000L)
        controller.previewTo(120_000L)
        assertEquals(listOf(110_000L), backend.previewSeeks)

        // Cached in-buffer seek renders in 35ms -> waits until MIN_PREVIEW_INTERVAL_MS (280ms).
        scope.advanceTimeBy(35L)
        scope.runCurrent()
        controller.onFrameRendered()
        assertEquals(listOf(110_000L), backend.previewSeeks)

        scope.advanceTimeBy(SeekPreviewController.MIN_PREVIEW_INTERVAL_MS - 36L)
        scope.runCurrent()
        assertEquals(listOf(110_000L), backend.previewSeeks)

        scope.advanceTimeBy(1L)
        scope.runCurrent()
        assertEquals(listOf(110_000L, 120_000L), backend.previewSeeks)
    }

    @Test
    fun abortRestoresExactSeekModeAndMuteWithoutSeekingOrResuming() {
        val dispatcher = StandardTestDispatcher()
        val scope = TestScope(dispatcher)
        val backend = FakeBackend(position = 300_000L, playing = true, muted = false)
        val controller = SeekPreviewController(scope, backend) { scope.testScheduler.currentTime }

        controller.begin()
        controller.previewTo(500_000L)
        controller.abort()

        assertFalse(controller.active)
        assertEquals(listOf(true, false), backend.fastSeekHistory)
        assertEquals(listOf(true, false), backend.muteHistory)
        assertTrue(backend.exactSeeks.isEmpty())
        assertEquals(listOf(true), backend.pauseHistory)
    }

    @Test
    fun mpvLoadCommand_seekKeyframePreviewUsesAbsoluteKeyframes() {
        assertEquals(
            listOf("seek", "123.450", "absolute+keyframes"),
            MpvLoadCommand.seekKeyframePreview(123_450L).toList(),
        )
    }
}
