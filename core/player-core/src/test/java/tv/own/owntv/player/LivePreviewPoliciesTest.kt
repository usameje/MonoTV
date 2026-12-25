package tv.own.owntv.player

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.upstream.Loader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.player.ManifestType

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LivePreviewPoliciesTest {

    private fun httpException(code: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            code,
            "HTTP $code",
            null,
            emptyMap(),
            DataSpec(Uri.parse("http://panel.example/live/1.ts")),
            ByteArray(0),
        )

    private fun playbackError(errorCode: Int, cause: Throwable? = null): PlaybackException =
        PlaybackException("test", cause, errorCode)

    @Test
    fun `routeFor follows full precedence matrix`() {
        fun route(
            declared: ManifestType? = null,
            forceHls: Boolean = false,
            forceDash: Boolean = false,
            knownHlsHost: Boolean = false,
            knownDashHost: Boolean = false,
            inferredHls: Boolean = false,
        ) = LivePreviewPolicies.routeFor(declared, forceHls, forceDash, knownHlsHost, knownDashHost, inferredHls)

        assertEquals(StreamRoute.HLS, route(declared = ManifestType.MPD, forceHls = true, forceDash = true, knownDashHost = true))
        assertEquals(StreamRoute.DASH, route(declared = ManifestType.HLS, forceDash = true, knownHlsHost = true, inferredHls = true))
        assertEquals(StreamRoute.DASH, route(declared = ManifestType.MPD, knownHlsHost = true, inferredHls = true))
        assertEquals(StreamRoute.HLS, route(declared = ManifestType.HLS, knownDashHost = true))
        assertEquals(StreamRoute.DASH, route(declared = ManifestType.ISM, knownHlsHost = true, knownDashHost = true))
        assertEquals(StreamRoute.HLS, route(declared = ManifestType.ISM, knownHlsHost = true))
        assertEquals(StreamRoute.HLS, route(declared = ManifestType.ISM, inferredHls = true))
        assertEquals(StreamRoute.PROGRESSIVE, route(declared = ManifestType.ISM))
        assertEquals(StreamRoute.PROGRESSIVE, route())
    }

    @Test
    fun `isHlsResponse and isDashResponse handle query tokens and charset MIME types`() {
        assertTrue(LivePreviewPolicies.isHlsResponse("https://cdn.example/live/1.M3U8?token=abc", null))
        assertTrue(LivePreviewPolicies.isHlsResponse("https://cdn.example/live/1", "APPLICATION/X-MPEGURL; charset=utf-8"))
        assertTrue(LivePreviewPolicies.isHlsResponse("https://cdn.example/live/1", "application/vnd.apple.mpegurl; charset=UTF-8"))
        assertFalse(LivePreviewPolicies.isHlsResponse("https://cdn.example/live/1.ts?ext=.m3u8", "video/mp2t"))

        assertTrue(LivePreviewPolicies.isDashResponse("https://cdn.example/live/1.MPD?token=abc", null))
        assertTrue(LivePreviewPolicies.isDashResponse("https://cdn.example/live/1", "application/dash+xml; charset=utf-8"))
        assertTrue(LivePreviewPolicies.isDashResponse("https://cdn.example/live/1", "video/vnd.mpeg.dash.mpd; version=1"))
        assertFalse(LivePreviewPolicies.isDashResponse("https://cdn.example/live/1.ts?ext=.mpd", "video/mp2t"))
    }

    @Test
    fun `shouldTryDirectSource enforces one-shot, distinct http URL, and request-refusal guard`() {
        val current = "http://panel.example/live/1.ts"
        val direct = "http://origin.example/live/1.ts"
        assertTrue(LivePreviewPolicies.shouldTryDirectSource(direct, current, alreadyTried = false, httpStatus = null))
        assertTrue(LivePreviewPolicies.shouldTryDirectSource("https://origin.example/live/1.ts", current, alreadyTried = false, httpStatus = 404))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource(direct, current, alreadyTried = true, httpStatus = null))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource(current, current, alreadyTried = false, httpStatus = null))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource("  ", current, alreadyTried = false, httpStatus = null))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource("rtsp://origin.example/1", current, alreadyTried = false, httpStatus = null))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource(direct, current, alreadyTried = false, httpStatus = 429))
        assertFalse(LivePreviewPolicies.shouldTryDirectSource(direct, current, alreadyTried = false, httpStatus = 458))
    }

    @Test
    fun `retryAfterSecs clamps zero to one and rejects out-of-range or non-numeric headers`() {
        assertEquals(1, LivePreviewPolicies.retryAfterSecs("0"))
        assertEquals(15, LivePreviewPolicies.retryAfterSecs(" 15 "))
        assertEquals(60, LivePreviewPolicies.retryAfterSecs("60"))
        assertNull(LivePreviewPolicies.retryAfterSecs("61"))
        assertNull(LivePreviewPolicies.retryAfterSecs("-1"))
        assertNull(LivePreviewPolicies.retryAfterSecs("Wed, 21 Oct 2015 07:28:00 GMT"))
        assertNull(LivePreviewPolicies.retryAfterSecs(""))
        assertNull(LivePreviewPolicies.retryAfterSecs(null))
    }

    @Test
    fun `reconnectDelayMs, hlsHttpReconnectDelayMs, edgeRefusalRetryDelayMs, and retriesOutageForever`() {
        assertEquals(listOf(1_500L, 3_000L, 6_000L, 10_000L, 15_000L, 15_000L), (1..6).map(LivePreviewPolicies::reconnectDelayMs))
        assertEquals(1_500L, LivePreviewPolicies.reconnectDelayMs(0))
        assertEquals(1_500L, LivePreviewPolicies.hlsHttpReconnectDelayMs(1))
        assertEquals(1_500L, LivePreviewPolicies.hlsHttpReconnectDelayMs(5))

        assertEquals(LivePreviewPolicies.EDGE_REFUSAL_RETRY_MS, LivePreviewPolicies.edgeRefusalRetryDelayMs(1))
        assertEquals(C.TIME_UNSET, LivePreviewPolicies.edgeRefusalRetryDelayMs(2))

        assertTrue(LivePreviewPolicies.retriesOutageForever(StreamRoute.PROGRESSIVE, C.DATA_TYPE_MEDIA))
        assertTrue(LivePreviewPolicies.retriesOutageForever(StreamRoute.PROGRESSIVE, C.DATA_TYPE_MEDIA_PROGRESSIVE_LIVE))
        assertFalse(LivePreviewPolicies.retriesOutageForever(StreamRoute.PROGRESSIVE, C.DATA_TYPE_MANIFEST))
        assertTrue(LivePreviewPolicies.retriesOutageForever(StreamRoute.DASH, C.DATA_TYPE_MEDIA))
        assertTrue(LivePreviewPolicies.retriesOutageForever(StreamRoute.DASH, C.DATA_TYPE_MANIFEST))
        assertFalse(LivePreviewPolicies.retriesOutageForever(StreamRoute.DASH, C.DATA_TYPE_DRM))
        assertFalse(LivePreviewPolicies.retriesOutageForever(StreamRoute.HLS, C.DATA_TYPE_MEDIA))
    }

    @Test
    fun `isDecoderExhausted matches vendor phrases within cause-chain depth cap only`() {
        val phrases = listOf(
            "No more instances available",
            "OMX_ErrorInsufficientResources",
            "Codec error: insufficient resource",
            "MediaCodec error 0xfffffff4",
            "failed to reclaim codec",
        )
        for (phrase in phrases) {
            val initErr = playbackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, RuntimeException(phrase))
            val queryErr = playbackError(PlaybackException.ERROR_CODE_DECODER_QUERY_FAILED, RuntimeException(phrase))
            assertTrue(phrase, LivePreviewPolicies.isDecoderExhausted(initErr))
            assertTrue(phrase, LivePreviewPolicies.isDecoderExhausted(queryErr))
        }

        // Wrong error code does not match even with a matching cause.
        assertFalse(
            LivePreviewPolicies.isDecoderExhausted(
                playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED, RuntimeException("no more instances")),
            ),
        )

        // Exactly at MAX_CAUSE_DEPTH (6 causes deep): matches.
        var atCap: Throwable = RuntimeException("no more instances")
        repeat(5) { atCap = RuntimeException("wrap $it", atCap) }
        assertTrue(LivePreviewPolicies.isDecoderExhausted(playbackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, atCap)))

        // Past MAX_CAUSE_DEPTH (7 causes deep): ignored.
        val pastCap = RuntimeException("outer", atCap)
        assertFalse(LivePreviewPolicies.isDecoderExhausted(playbackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED, pastCap)))
    }

    @Test
    fun `isDecoderFailure separates transient decode failures from capability mismatches`() {
        assertTrue(LivePreviewPolicies.isDecoderFailure(playbackError(PlaybackException.ERROR_CODE_DECODING_FAILED)))
        assertTrue(LivePreviewPolicies.isDecoderFailure(playbackError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED)))
        assertFalse(LivePreviewPolicies.isDecoderFailure(playbackError(PlaybackException.ERROR_CODE_DECODING_FORMAT_EXCEEDS_CAPABILITIES)))
        assertFalse(LivePreviewPolicies.isDecoderFailure(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
    }

    @Test
    fun `isFormatFailure accepts format and 404 or 415 errors and rejects request refusals`() {
        assertTrue(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED)))
        assertTrue(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED)))
        assertTrue(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND)))
        assertTrue(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(404))))
        assertTrue(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(415))))

        // Request refusals (429 / 458) are never format failures, even if wrapped in a parsing error.
        assertFalse(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(429))))
        assertFalse(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(458))))
        assertFalse(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_PARSING_MANIFEST_MALFORMED, httpException(429))))
        assertFalse(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(403))))
        assertFalse(LivePreviewPolicies.isFormatFailure(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(500))))
    }

    @Test
    fun `isContentFailure detects malformed streams, unsupported decode formats, and loader crashes`() {
        assertTrue(LivePreviewPolicies.isContentFailure(playbackError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED)))
        assertTrue(LivePreviewPolicies.isContentFailure(playbackError(PlaybackException.ERROR_CODE_PARSING_MANIFEST_UNSUPPORTED)))
        assertTrue(LivePreviewPolicies.isContentFailure(playbackError(PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED)))
        assertTrue(
            LivePreviewPolicies.isContentFailure(
                playbackError(
                    PlaybackException.ERROR_CODE_IO_UNSPECIFIED,
                    Loader.UnexpectedLoaderException(ArrayIndexOutOfBoundsException("corrupt frame")),
                ),
            ),
        )
        assertFalse(LivePreviewPolicies.isContentFailure(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED)))
    }

    @Test
    fun `isAnswerAfterOutage treats non-session-limit HTTP status and behind-live-window as server answers`() {
        assertTrue(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_BEHIND_LIVE_WINDOW)))
        assertTrue(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(403))))
        assertTrue(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(503))))
        assertFalse(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(458))))
        assertFalse(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpException(460))))
        assertFalse(LivePreviewPolicies.isAnswerAfterOutage(playbackError(PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT)))
    }
}
