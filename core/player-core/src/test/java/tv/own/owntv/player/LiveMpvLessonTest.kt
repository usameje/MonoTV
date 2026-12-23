package tv.own.owntv.player

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.player.LiveTuneControllerTest.FakeEngines
import tv.own.owntv.player.LiveTuneControllerTest.FakeHost

/** When a channel goes to mpv by itself, what is remembered of it, and the way back to ExoPlayer. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveMpvLessonTest {
    private val engines = FakeEngines()

    @Before fun clean() = LiveStreamQuirks.clearForTest()
    @After fun tidy() = LiveStreamQuirks.clearForTest()

    private fun channel(id: Long, host: String = "panel.invalid") =
        ChannelEntity(id = id, sourceId = 1, name = "ch$id", streamUrl = "http://$host/live/$id.ts")

    private fun TestScope.controller(host: FakeHost = FakeHost(this)) = LiveTuneController(backgroundScope, engines, host)

    private fun TestScope.settle() = advanceTimeBy(OwnTVPlayer.SURFACE_HANDOFF_MS + 1)

    /** Which engine was asked last, and for what. */
    private fun last() = engines.log.last { it.startsWith("exo:") || it.startsWith("mpv:") }
    private fun onExo(ch: ChannelEntity) = "exo:${ch.streamUrl}"
    private fun onMpv(ch: ChannelEntity) = "mpv:${ch.streamUrl}"

    /** ExoPlayer is refused every segment of [ch]; mpv opens it, with a picture or not. */
    private fun TestScope.refused(c: LiveTuneController, ch: ChannelEntity, picture: Boolean = true) {
        engines.segmentsRefused = true
        engines.mpvPicture = CompletableDeferred()
        c.tune(ch)
        runCurrent()
        engines.exoWatch!!.complete("every segment refused")
        settle()
        assertEquals(onMpv(ch), last())
        engines.mpvWatch!!.complete(MpvOutcome(opened = true, error = null))
        if (picture) engines.mpvPicture.complete(Unit)
        runCurrent()
        engines.segmentsRefused = false
    }

    private fun TestScope.tuned(c: LiveTuneController, ch: ChannelEntity): String {
        c.tune(ch)
        settle()
        return last()
    }

    @Test
    fun `one refused channel is about that channel only`() = runTest {
        val c = controller()
        refused(c, channel(1))
        assertEquals(onExo(channel(2)), tuned(c, channel(2)))
        assertEquals(onMpv(channel(1)), tuned(c, channel(1)))
    }

    @Test
    fun `two refused channels mpv really showed are about their provider, and only that one`() = runTest {
        val c = controller()
        refused(c, channel(1))
        refused(c, channel(2))
        assertEquals(onMpv(channel(3)), tuned(c, channel(3)))
        assertEquals(onExo(channel(4, "other.invalid")), tuned(c, channel(4, "other.invalid")))
    }

    @Test
    fun `two refused channels mpv showed no picture of prove nothing about the provider`() = runTest {
        val c = controller()
        refused(c, channel(1), picture = false)
        refused(c, channel(2), picture = false)
        assertEquals(onExo(channel(3)), tuned(c, channel(3)))
    }

    @Test
    fun `the same channel twice does not prove the provider`() = runTest {
        val c = controller()
        refused(c, channel(1))
        tuned(c, channel(1))
        engines.mpvWatch!!.complete(MpvOutcome(opened = true, error = null))
        runCurrent()
        assertEquals(onExo(channel(2)), tuned(c, channel(2)))
    }

    @Test
    fun `mpv failing on a channel the lesson sent there forgets it and tries ExoPlayer in the same tune`() = runTest {
        val c = controller()
        refused(c, channel(1))
        refused(c, channel(2))
        assertEquals(onMpv(channel(3)), tuned(c, channel(3)))
        engines.mpvWatch!!.complete(MpvOutcome(opened = false, error = "nope"))
        settle()
        assertEquals(onExo(channel(3)), last())
        assertTrue(c.liveOnExo.value)
        assertEquals("the provider's lesson is gone", onExo(channel(4)), tuned(c, channel(4)))
    }

    @Test
    fun `a silent mpv the lesson chose leaves ExoPlayer its turn within the give-up time`() = runTest {
        val c = controller(FakeHost(this).apply { budgetSecs = 30 })
        refused(c, channel(1))
        assertEquals(onMpv(channel(1)), tuned(c, channel(1)))
        advanceTimeBy(15_000)
        assertEquals(onExo(channel(1)), last())
        assertFalse(engines.log.any { it.endsWith("abandon") })
        advanceTimeBy(15_000)
        assertEquals("the give-up time itself is unchanged", "exo-abandon", engines.log.last())
    }

    @Test
    fun `mpv losing a channel after playing forgets its lesson`() = runTest {
        val c = controller()
        refused(c, channel(1))
        engines.mpvLaterFailure!!.complete("lost")
        settle()
        assertFalse(SegmentLessons.refuses(channel(1).streamUrl))
    }

    @Test
    fun `a refused channel mpv cannot play either starts on ExoPlayer next time`() = runTest {
        val c = controller()
        engines.segmentsRefused = true
        c.tune(channel(1))
        runCurrent()
        engines.exoWatch!!.complete("every segment refused")
        settle()
        engines.mpvWatch!!.complete(MpvOutcome(opened = false, error = "nope"))
        runCurrent()
        assertEquals("mpv-abandon", engines.log.last())
        assertEquals(onExo(channel(1)), tuned(c, channel(1)))
    }

    private fun TestScope.failOnBoth() {
        engines.exoWatch!!.complete("boom")
        settle()
        engines.mpvWatch!!.complete(MpvOutcome(opened = false, error = "nope"))
        runCurrent()
        assertEquals("mpv-abandon", engines.log.last())
    }

    @Test
    fun `after a failure on mpv, Retry and the next channel start on ExoPlayer, and nothing is pinned`() = runTest {
        val host = FakeHost(this)
        val c = controller(host)
        c.tune(channel(1))
        runCurrent()
        failOnBoth()
        engines.log.clear()
        assertTrue(c.retryAfterMpv())
        runCurrent()
        assertEquals(onExo(channel(1)), last())
        assertTrue(c.liveOnExo.value)
        failOnBoth()
        assertEquals(onExo(channel(2)), tuned(c, channel(2)))
        assertTrue("no pin written: ${host.pins}", host.pins.isEmpty())
    }

    @Test
    fun `Retry keeps a channel the user pinned to mpv on mpv`() = runTest {
        val c = controller(FakeHost(this).apply { savedPin = true })
        assertEquals(onMpv(channel(1)), tuned(c, channel(1)))
        engines.log.clear()
        assertTrue(c.retryAfterMpv())
        settle()
        assertEquals(onMpv(channel(1)), last())
    }

    @Test
    fun `Retry on ExoPlayer, or with no channel, is left to the engine`() = runTest {
        val c = controller()
        assertFalse(c.retryAfterMpv())
        c.tune(channel(1))
        runCurrent()
        assertFalse(c.retryAfterMpv())
    }

    @Test
    fun `on a one-session panel ExoPlayer waits for an mpv that is still stopping`() = runTest {
        LiveStreamQuirks.rememberSessionLimit(channel(1).streamUrl)
        engines.mpvReleasing = true
        controller().tune(channel(1))
        runCurrent()
        assertEquals(listOf("mpv-released", "exo-open"), engines.order)
    }

    @Test
    fun `on a one-session panel the preview waits for an mpv that is still stopping`() = runTest {
        LiveStreamQuirks.rememberSessionLimit(channel(1).streamUrl)
        engines.mpvReleasing = true
        controller().preview(channel(1), muted = true)
        runCurrent()
        assertEquals(listOf("mpv-released", "exo-open"), engines.order)
    }

    @Test
    fun `other panels never wait for mpv`() = runTest {
        engines.mpvReleasing = true
        controller().preview(channel(1), muted = true)
        runCurrent()
        assertEquals(listOf("exo-open"), engines.order)
    }

    // --- sound ExoPlayer is said not to decode -----------------------------------------------------

    @Test
    fun `sound that runs beyond the decoder's advertised limits is playable`() = runTest {
        val runs = MutableStateFlow(false)
        backgroundScope.launch { delay(240); runs.value = true }
        assertFalse(ExoAudioGate.noPlayableAudio(unsupported = true, beyondLimitsOnly = true, soundRuns = runs, waitMs = 1_500))
        assertEquals(240L, testScheduler.currentTime)
    }

    @Test
    fun `sound that never runs, or has no decoder at all, still goes to mpv`() = runTest {
        val never = MutableStateFlow(false)
        assertTrue(ExoAudioGate.noPlayableAudio(unsupported = true, beyondLimitsOnly = false, soundRuns = never, waitMs = 1_500))
        assertEquals("no decoder: at once", 0L, testScheduler.currentTime)
        assertTrue(ExoAudioGate.noPlayableAudio(unsupported = true, beyondLimitsOnly = true, soundRuns = never, waitMs = 1_500))
        assertFalse(ExoAudioGate.noPlayableAudio(unsupported = false, beyondLimitsOnly = false, soundRuns = never, waitMs = 1_500))
    }
}
