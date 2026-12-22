package tv.own.owntv.player

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.LoadControl
import androidx.media3.exoplayer.analytics.PlayerId
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.SinglePeriodTimeline
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.settings.LiveBuffer

/** When a live channel shows its first picture: sooner on the television, and never sooner after a stall. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveStartBufferTest {
    private val builtMs = LiveBuffer.DEFAULT_START_MS
    private val stream = SinglePeriodTimeline(C.TIME_UNSET, false, true, false, null, MediaItem.fromUri("http://localhost/a.ts"))

    @Before @After
    fun forget() = LiveStreamQuirks.clearForTest()

    private fun control(start: LiveStartBuffer, preBufferSecs: Int = 0) =
        start.loadControl(LiveBuffer.loadControlFor(null, preBufferSecs), 24 * 1024 * 1024).also { it.onPrepared(PLAYER) }

    private fun LoadControl.starts(bufferedMs: Long, rebuffering: Boolean = false) = shouldStartPlayback(parameters(bufferedMs, rebuffering))

    private fun LoadControl.loads(bufferedMs: Long) = shouldContinueLoading(parameters(bufferedMs, false))

    private fun parameters(bufferedMs: Long, rebuffering: Boolean) = LoadControl.Parameters(
        PLAYER, stream, MediaSource.MediaPeriodId(stream.getUidOfPeriod(0)), 0L, bufferedMs * 1000, 1f, true, rebuffering, C.TIME_UNSET, C.TIME_UNSET,
    )

    @Test
    fun `the first start needs half a second, resuming after a stall still needs two`() {
        val start = LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = false) }
        val control = control(start)
        assertFalse(control.starts(499))
        assertTrue(control.starts(500))
        assertFalse(control.starts(1_999, rebuffering = true))
        assertTrue(control.starts(2_000, rebuffering = true))
        assertEquals(500, start.thresholdMs(builtMs))
    }

    @Test
    fun `the total buffer stays the same`() {
        val fast = control(LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = false) })
        val plain = control(LiveStartBuffer(enabled = false).apply { begin("a", preBuffer = false) })
        for (control in listOf(fast, plain)) {
            assertTrue(control.loads(7_900))
            assertTrue("reads on up to the maximum", control.loads(9_900))
            assertFalse(control.loads(10_000))
            assertFalse("and waits until the minimum", control.loads(9_900))
        }
    }

    @Test
    fun `where the app does not ask for it nothing changes`() {
        val start = LiveStartBuffer(enabled = false).apply { begin("a", preBuffer = false) }
        val control = control(start)
        assertFalse(control.starts(999))
        assertTrue(control.starts(1_000))
        start.onReady(0)
        assertFalse(start.onStall(1_000))
        assertFalse(LiveStreamQuirks.stallsEarly("a"))
    }

    @Test
    fun `a chosen pre-buffer wins`() {
        val start = LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = true) }
        val control = control(start, preBufferSecs = 2)
        assertFalse(control.starts(1_999))
        assertTrue(control.starts(2_000))
        assertEquals(2_000, start.thresholdMs(2_000))
    }

    @Test
    fun `a stall in the first ten seconds gives this channel a second from then on`() {
        val start = LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = false) }
        val control = control(start)
        start.onReady(5_000)
        assertTrue(start.onStall(15_000))
        assertFalse("said once", start.onStall(15_100))

        start.begin("a", preBuffer = false)
        assertFalse(control.starts(999))
        assertTrue(control.starts(1_000))
        start.begin("b", preBuffer = false)
        assertTrue("another channel, same player", control.starts(500))
    }

    @Test
    fun `a later stall, a stall before the picture and our own changes are not remembered`() {
        val start = LiveStartBuffer(enabled = true)
        start.begin("a", preBuffer = false)
        assertFalse(start.onStall(1_000))
        start.onReady(5_000)
        start.onOwnChange(6_000) // OK: the sound comes on for full screen
        assertFalse(start.onStall(6_150))
        start.onReady(6_300)
        assertFalse("ten seconds from the first picture, not the last", start.onStall(15_001))
        assertFalse(LiveStreamQuirks.stallsEarly("a"))
    }

    @Test
    fun `a stall soon after the start counts although the tracks were set for it`() {
        val start = LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = false) }
        start.onOwnChange(4_900)
        start.onReady(5_000)
        assertTrue(start.onStall(5_500))
    }

    @Test
    fun `only the first start is fast, a reconnect is not`() {
        val start = LiveStartBuffer(enabled = true).apply { begin("a", preBuffer = false) }
        val control = control(start)
        start.onReady(5_000)
        assertFalse(control.starts(999))
        assertTrue(control.starts(1_000))
    }

    private companion object { val PLAYER = PlayerId("test") }
}
