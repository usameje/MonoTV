package tv.own.owntv.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.lang.reflect.Proxy
import java.time.Duration

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveProviderBackOffTest {

    private fun fakePlayer(): ExoPlayer =
        Proxy.newProxyInstance(
            ExoPlayer::class.java.classLoader,
            arrayOf(ExoPlayer::class.java),
        ) { _, method, _ ->
            when (method.returnType) {
                Boolean::class.javaPrimitiveType -> false
                Int::class.javaPrimitiveType -> 0
                Long::class.javaPrimitiveType -> 0L
                Float::class.javaPrimitiveType -> 0f
                else -> null
            }
        } as ExoPlayer

    private fun httpError(statusCode: Int): PlaybackException {
        val cause = HttpDataSource.InvalidResponseCodeException(
            statusCode,
            null,
            null,
            emptyMap(),
            DataSpec(Uri.parse("http://panel.example/live/1.ts")),
            ByteArray(0),
        )
        return PlaybackException(
            "HTTP $statusCode",
            cause,
            PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS,
        )
    }

    private class Harness(
        val tune: TuneState = TuneState(),
        var url: String? = "http://panel.example/live/1.ts",
        var player: ExoPlayer? = null,
    ) {
        val handler = Handler(Looper.getMainLooper())
        val state = MutableStateFlow(LivePreviewEngine.State.PLAYING)
        val isPlaying = MutableStateFlow(true)
        val buffering = MutableStateFlow(false)
        val error = MutableStateFlow<PlaybackFailure?>(PlaybackFailure.Channel)
        val errorInfo = MutableStateFlow<ErrorInfo?>(ErrorInfo(PlayerFailureReason.DECODER_BUSY, null, "err"))
        val providerBackOff = MutableStateFlow<ProviderBackOff?>(null)

        var openWatchdogCancelled = 0
        var showReopeningCalls = 0
        val reopenCalls = mutableListOf<Pair<String, String?>>()
        val reopenLaterCalls = mutableListOf<Triple<String, String?, Long>>()

        val backOff = LiveProviderBackOff(
            context = RuntimeEnvironment.getApplication(),
            player = { player },
            mainHandler = { handler },
            currentUrl = { url },
            currentTune = { tune },
            state = { state },
            isPlaying = { isPlaying },
            buffering = { buffering },
            error = { error },
            errorInfo = { errorInfo },
            providerBackOff = { providerBackOff },
            onCancelOpenWatchdog = { openWatchdogCancelled++ },
            onShowReopening = { showReopeningCalls++ },
            onReopenLater = { _, u, msgUrl, delay -> reopenLaterCalls += Triple(u, msgUrl, delay) },
            onReopen = { _, u, msgUrl -> reopenCalls += u to msgUrl },
        )
    }

    @Test
    fun `429 Retry-After counts down tick by tick and reopens on zero`() {
        val h = Harness(player = fakePlayer())
        h.tune.providerRetryAfterSecs = 3

        assertTrue(h.backOff.maybeBackOffForProvider(httpError(429)))
        assertEquals(1, h.tune.providerBackOffs)
        assertNull(h.tune.providerRetryAfterSecs)
        assertEquals(1, h.openWatchdogCancelled)
        assertEquals(LivePreviewEngine.State.LOADING, h.state.value)
        assertFalse(h.isPlaying.value)
        assertTrue(h.buffering.value)
        assertNull(h.error.value)
        assertNull(h.errorInfo.value)
        assertEquals(3, h.providerBackOff.value?.secondsLeft)
        assertEquals(429, h.providerBackOff.value?.httpCode)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(2, h.providerBackOff.value?.secondsLeft)
        assertTrue(h.reopenCalls.isEmpty())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(1, h.providerBackOff.value?.secondsLeft)
        assertTrue(h.reopenCalls.isEmpty())

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertNull(h.providerBackOff.value)
        assertEquals(listOf("http://panel.example/live/1.ts" to null), h.reopenCalls)
    }

    @Test
    fun `non-429 or missing Retry-After does not start back-off`() {
        val h = Harness(player = fakePlayer())
        h.tune.providerRetryAfterSecs = 5
        assertFalse(h.backOff.maybeBackOffForProvider(httpError(403)))
        assertNull(h.providerBackOff.value)

        h.tune.providerRetryAfterSecs = null
        assertFalse(h.backOff.maybeBackOffForProvider(httpError(429)))
        assertNull(h.providerBackOff.value)
    }

    @Test
    fun `back-off stops accepting waits once MAX_PROVIDER_BACKOFFS is reached`() {
        val h = Harness(player = fakePlayer())
        repeat(LivePreviewPolicies.MAX_PROVIDER_BACKOFFS) { attempt ->
            h.tune.providerRetryAfterSecs = 2
            assertTrue("attempt ${attempt + 1}", h.backOff.maybeBackOffForProvider(httpError(429)))
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        }
        assertEquals(LivePreviewPolicies.MAX_PROVIDER_BACKOFFS, h.tune.providerBackOffs)
        assertEquals(LivePreviewPolicies.MAX_PROVIDER_BACKOFFS, h.reopenCalls.size)

        h.tune.providerRetryAfterSecs = 2
        assertFalse("must let failure through after cap", h.backOff.maybeBackOffForProvider(httpError(429)))
        assertNull(h.providerBackOff.value)
    }

    @Test
    fun `cancelProviderBackOff stops countdown and prevents reopen on zap or stop`() {
        val h = Harness(player = fakePlayer())
        h.tune.providerRetryAfterSecs = 3

        assertTrue(h.backOff.maybeBackOffForProvider(httpError(429)))
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(2, h.providerBackOff.value?.secondsLeft)

        h.backOff.cancelProviderBackOff()
        assertNull(h.providerBackOff.value)
        assertNull(h.tune.providerRetryAfterSecs)

        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(5))
        assertTrue("reopen must not fire after cancel", h.reopenCalls.isEmpty())
    }

    @Test
    fun `session limit notes once and retries after SESSION_RELEASE_MS`() {
        val h = Harness(player = fakePlayer())

        h.backOff.noteSessionLimit("http://panel.example/live/1.ts")
        assertTrue(h.tune.sessionLimitSeen)
        h.backOff.noteSessionLimit("http://panel.example/live/1.ts")

        h.backOff.retryAfterSessionRelease()
        assertTrue(h.tune.sessionLimitRetryDone)
        assertEquals(1, h.showReopeningCalls)
        assertEquals(
            listOf(Triple("http://panel.example/live/1.ts", null, LivePreviewPolicies.SESSION_RELEASE_MS)),
            h.reopenLaterCalls,
        )
    }
}
