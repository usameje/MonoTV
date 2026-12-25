package tv.own.owntv.player

import android.graphics.SurfaceTexture
import android.os.Handler
import android.os.Looper
import android.view.Surface
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveExoLifecycleTest {

    private class FakePlayer {
        val calls = mutableListOf<String>()
        var frameRateStrategy: Int? = null
        var lastSurface: Surface? = null
        var playbackStateValue: Int = Player.STATE_READY

        val proxy: ExoPlayer = Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { self, method, args ->
            when (method.name) {
                "equals" -> args?.get(0) === self
                "hashCode" -> System.identityHashCode(this)
                "toString" -> "FakePlayer@${System.identityHashCode(this)}"
                "getPlaybackState" -> playbackStateValue
                "setVideoSurface" -> {
                    calls += "setVideoSurface"
                    lastSurface = args?.get(0) as? Surface
                    null
                }
                "clearVideoSurface" -> {
                    calls += "clearVideoSurface"
                    lastSurface = null
                    null
                }
                "removeListener" -> {
                    calls += "removeListener"
                    null
                }
                "release" -> {
                    calls += "release"
                    null
                }
                "stop" -> {
                    calls += "stop"
                    null
                }
                "setVideoChangeFrameRateStrategy" -> {
                    calls += "setVideoChangeFrameRateStrategy"
                    frameRateStrategy = args?.get(0) as? Int
                    null
                }
                else -> when (method.returnType) {
                    Boolean::class.javaPrimitiveType -> false
                    Int::class.javaPrimitiveType -> 0
                    Long::class.javaPrimitiveType -> 0L
                    Float::class.javaPrimitiveType -> 0f
                    else -> null
                }
            }
        } as ExoPlayer
    }

    private fun newSurface() = Surface(SurfaceTexture(0))

    private class Harness(
        val tune: TuneState = TuneState(),
        var url: String? = "http://panel.example/live/1.ts",
    ) {
        val handler = Handler(Looper.getMainLooper())
        val state = MutableStateFlow(LivePreviewEngine.State.PLAYING)
        val buffering = MutableStateFlow(false)
        val audioOnly = MutableStateFlow(false)
        val pictureAt = MutableStateFlow<Long?>(1_000L)
        val surfaceGeneration = MutableStateFlow(0)

        var fpsMeasurementCalls = 0
        var cancelOpenProgressStallCalls = 0
        val terminalFailures = mutableListOf<Pair<String, PlaybackFailure>>()
        var rebuildDecoderAndSurfaceCalls = 0
        val surfaceAttachEvents = mutableListOf<String>()

        val dummyListener = object : Player.Listener {}
        val dummyAnalytics = object : AnalyticsListener {}

        val lifecycle = LiveExoLifecycle(
            context = RuntimeEnvironment.getApplication(),
            mainHandler = handler,
            fastStart = false,
            currentUrl = { url },
            currentTune = { tune },
            state = { state },
            buffering = { buffering },
            audioOnly = { audioOnly },
            pictureAt = { pictureAt },
            surfaceGeneration = { surfaceGeneration },
            httpStack = { error("httpStack unused in unit test") },
            settingsAndAudio = { error("settingsAndAudio unused in unit test") },
            healthWatchdogs = { error("healthWatchdogs unused in unit test") },
            listener = { dummyListener },
            analytics = { dummyAnalytics },
            onEnsureFpsMeasurement = { fpsMeasurementCalls++ },
            onCancelOpenProgressStall = { cancelOpenProgressStallCalls++ },
            onFailTerminally = { reason, failure -> terminalFailures += reason to failure },
            onRebuildDecoderAndSurface = { rebuildDecoderAndSurfaceCalls++ },
            onSurfaceAttached = { surfaceAttachEvents += "onSurfaceAttached" },
        )
    }

    @Test
    fun `detachSurface ignores a stale surface and detaches the active surface`() {
        val h = Harness()
        val fake = FakePlayer()
        h.lifecycle.player = fake.proxy

        val first = newSurface()
        val second = newSurface()
        try {
            h.lifecycle.setSurface(first)
            h.lifecycle.setSurface(second)
            fake.calls.clear()

            h.lifecycle.detachSurface(first)
            assertSame("stale detach must leave incoming surface attached", second, h.lifecycle.surface)
            assertFalse("stale detach must not clear player surface", "clearVideoSurface" in fake.calls)

            h.lifecycle.detachSurface(second)
            assertNull("active detach must clear surface", h.lifecycle.surface)
            assertTrue("active detach must clear player surface", "clearVideoSurface" in fake.calls)
        } finally {
            first.release()
            second.release()
        }
    }

    @Test
    fun `releaseDecoderForUhd is a no-op when sawUhd is false`() {
        val h = Harness()
        val fake = FakePlayer()
        val surface = newSurface()
        try {
            h.lifecycle.player = fake.proxy
            h.lifecycle.surface = surface
            h.lifecycle.sawUhd = false

            h.lifecycle.releaseDecoderForUhd()

            assertSame("player must stay alive for non-UHD", fake.proxy, h.lifecycle.player)
            assertSame("surface must stay attached for non-UHD", surface, h.lifecycle.surface)
            assertEquals(0, h.surfaceGeneration.value)
            assertFalse(h.lifecycle.awaitingFreshSurface)
            assertFalse("release" in fake.calls)
        } finally {
            surface.release()
        }
    }

    @Test
    fun `releaseDecoderForUhd releases player, clears surface, awaits fresh surface and bumps generation when sawUhd`() {
        val h = Harness()
        val fake = FakePlayer()
        val surface = newSurface()
        try {
            h.lifecycle.player = fake.proxy
            h.lifecycle.surface = surface
            h.lifecycle.sawUhd = true

            h.lifecycle.releaseDecoderForUhd()

            assertFalse(h.lifecycle.sawUhd)
            assertNull(h.lifecycle.player)
            assertNull(h.lifecycle.surface)
            assertTrue(h.lifecycle.awaitingFreshSurface)
            assertEquals(1, h.surfaceGeneration.value)
            assertEquals(listOf("removeListener", "release"), fake.calls)
        } finally {
            surface.release()
        }
    }

    @Test
    fun `releaseDecoderForUhd with sawUhd true and null player clears flag without bumping surface generation`() {
        val h = Harness()
        h.lifecycle.player = null
        h.lifecycle.sawUhd = true

        h.lifecycle.releaseDecoderForUhd()

        assertFalse(h.lifecycle.sawUhd)
        assertEquals(0, h.surfaceGeneration.value)
        assertFalse(h.lifecycle.awaitingFreshSurface)
    }

    @Test
    fun `onPlayerHangs ignores stale player and recovers once before failing terminally with DecoderBusy`() {
        val h = Harness()
        val first = FakePlayer()
        val unrelated = FakePlayer()
        h.lifecycle.player = first.proxy

        // Stale player reference: no-op.
        h.lifecycle.onPlayerHangs(unrelated.proxy)
        assertSame(first.proxy, h.lifecycle.player)
        assertEquals(0, h.lifecycle.retired.size)
        assertEquals(0, h.rebuildDecoderAndSurfaceCalls)
        assertTrue(h.terminalFailures.isEmpty())

        // First hang on active player: retires it and triggers one rebuild.
        h.lifecycle.onPlayerHangs(first.proxy)
        assertNull(h.lifecycle.player)
        assertEquals(listOf(first.proxy), h.lifecycle.retired)
        assertTrue(h.lifecycle.awaitingFreshSurface)
        assertEquals(1, h.surfaceGeneration.value)
        assertTrue(h.tune.hangRecovered)
        assertEquals(1, h.rebuildDecoderAndSurfaceCalls)
        assertTrue(h.terminalFailures.isEmpty())

        // Second hang on the replacement player: fails terminally with DecoderBusy.
        val second = FakePlayer()
        h.lifecycle.player = second.proxy
        h.lifecycle.onPlayerHangs(second.proxy)
        assertNull(h.lifecycle.player)
        assertEquals(2, h.lifecycle.retired.size)
        assertEquals(2, h.surfaceGeneration.value)
        assertEquals(1, h.rebuildDecoderAndSurfaceCalls)
        assertEquals(listOf("the player hung again" to PlaybackFailure.DecoderBusy), h.terminalFailures)
    }

    @Test
    fun `onPlayerHangs fails terminally with DecoderBusy when retired reaches MAX_RETIRED`() {
        val h = Harness()
        repeat(LivePreviewPolicies.MAX_RETIRED - 1) {
            h.lifecycle.retired += FakePlayer().proxy
        }
        val active = FakePlayer()
        h.lifecycle.player = active.proxy
        h.tune.hangRecovered = false

        h.lifecycle.onPlayerHangs(active.proxy)

        assertNull(h.lifecycle.player)
        assertEquals(LivePreviewPolicies.MAX_RETIRED, h.lifecycle.retired.size)
        assertEquals(0, h.rebuildDecoderAndSurfaceCalls)
        assertEquals(listOf("the player hung again" to PlaybackFailure.DecoderBusy), h.terminalFailures)
    }

    @Test
    fun `setAutoFrameRateEnabled updates player strategy and triggers fps measurement only on off-to-on`() {
        val h = Harness()
        val fake = FakePlayer()
        h.lifecycle.player = fake.proxy

        h.lifecycle.setAutoFrameRateEnabled(true)
        assertEquals(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_ONLY_IF_SEAMLESS, fake.frameRateStrategy)
        assertEquals(1, h.fpsMeasurementCalls)

        h.lifecycle.setAutoFrameRateEnabled(true)
        assertEquals("repeated true must not re-trigger measurement", 1, h.fpsMeasurementCalls)

        h.lifecycle.setAutoFrameRateEnabled(false)
        assertEquals(C.VIDEO_CHANGE_FRAME_RATE_STRATEGY_OFF, fake.frameRateStrategy)
        assertEquals(1, h.fpsMeasurementCalls)
    }

    @Test
    fun `setSurface binds player surface before notifying onSurfaceAttached`() {
        val h = Harness()
        val fake = FakePlayer()
        var surfaceWhenNotified: Surface? = null
        val lifecycle = LiveExoLifecycle(
            context = RuntimeEnvironment.getApplication(),
            mainHandler = h.handler,
            fastStart = false,
            currentUrl = { h.url },
            currentTune = { h.tune },
            state = { h.state },
            buffering = { h.buffering },
            audioOnly = { h.audioOnly },
            pictureAt = { h.pictureAt },
            surfaceGeneration = { h.surfaceGeneration },
            httpStack = { error("httpStack unused in unit test") },
            settingsAndAudio = { error("settingsAndAudio unused in unit test") },
            healthWatchdogs = { error("healthWatchdogs unused in unit test") },
            listener = { h.dummyListener },
            analytics = { h.dummyAnalytics },
            onEnsureFpsMeasurement = {},
            onCancelOpenProgressStall = {},
            onFailTerminally = { _, _ -> },
            onRebuildDecoderAndSurface = {},
            onSurfaceAttached = {
                surfaceWhenNotified = fake.lastSurface
                fake.calls += "onSurfaceAttached"
            },
        )
        lifecycle.player = fake.proxy

        val surface = newSurface()
        try {
            lifecycle.setSurface(surface)
            assertSame(surface, surfaceWhenNotified)
            assertEquals(listOf("setVideoSurface", "onSurfaceAttached"), fake.calls)
        } finally {
            surface.release()
        }
    }
}
