package tv.own.owntv.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import okio.Buffer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.network.StreamingHttpClient
import java.io.IOException

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveHttpPoliciesTest {

    private fun stack(
        url: String? = "http://panel.example/live/1.ts",
        tune: TuneState = TuneState(),
        route: StreamRoute = StreamRoute.PROGRESSIVE,
        live: Boolean = true,
    ): LiveHttpStack {
        var currentRoute = route
        return LiveHttpStack(
            streamingHttp = StreamingHttpClient(OkHttpClient()),
            mainHandler = { Handler(Looper.getMainLooper()) },
            currentUrl = { url },
            currentTune = { tune },
            currentContentKey = { "live:1" },
            currentDrm = { null },
            currentManifestType = { null },
            effectiveLiveBufferSecs = { null },
            activeRoute = { currentRoute },
            setActiveRoute = { currentRoute = it },
            isLiveContent = { live },
            preferSdr = { false },
            connections = { LiveConnections(log = {}, nowMs = { 0L }) },
            connectionOwner = { LiveConnections.Owner() },
            load = { LiveConnections.Load() },
            throughputTracker = { ThroughputTracker() },
            onResponseDeadlineMissed = {},
            onFailTerminally = { _, _ -> },
        )
    }

    private fun httpException(code: Int): HttpDataSource.InvalidResponseCodeException =
        HttpDataSource.InvalidResponseCodeException(
            code,
            "HTTP $code",
            null,
            emptyMap(),
            DataSpec(Uri.parse("http://panel.example/live/seg1.ts")),
            ByteArray(0),
        )

    private fun loadError(
        dataType: Int,
        exception: IOException,
        errorCount: Int,
    ): LoadErrorHandlingPolicy.LoadErrorInfo =
        LoadErrorHandlingPolicy.LoadErrorInfo(
            LoadEventInfo(1L, DataSpec(Uri.parse("http://panel.example/live/seg1.ts")), 0L),
            MediaLoadData(dataType),
            exception,
            errorCount,
        )

    private fun okResponse(
        request: Request,
        code: Int = 200,
        contentLength: Long = 1024L,
    ): Response {
        val body = if (contentLength >= 0) {
            ByteArray(contentLength.toInt()).toResponseBody("video/mp2t".toMediaType())
        } else {
            object : okhttp3.ResponseBody() {
                override fun contentType() = "video/mp2t".toMediaType()
                override fun contentLength() = -1L
                override fun source() = Buffer()
            }
        }
        return Response.Builder()
            .request(request)
            .protocol(Protocol.HTTP_1_1)
            .code(code)
            .message("OK")
            .body(body)
            .build()
    }

    // --- edgeRefusalPolicy ---

    @Test
    fun `edgeRefusalPolicy gives one quick retry on 403, 404, 410 segments then TIME_UNSET`() {
        val s = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = true))
        for (status in listOf(403, 404, 410)) {
            assertEquals(
                "first $status segment refusal gets quick retry",
                LivePreviewPolicies.edgeRefusalRetryDelayMs(1),
                s.edgeRefusalPolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, httpException(status), 1)),
            )
            assertEquals(
                "second $status segment refusal fails fast",
                C.TIME_UNSET,
                s.edgeRefusalPolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, httpException(status), 2)),
            )
        }
    }

    @Test
    fun `edgeRefusalPolicy retries played live HLS outages forever at 1s cap`() {
        val s = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = true))
        assertEquals(Int.MAX_VALUE, s.edgeRefusalPolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
        assertEquals(Int.MAX_VALUE, s.edgeRefusalPolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MANIFEST))
        assertEquals(
            LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS,
            s.edgeRefusalPolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, IOException("reset"), 5)),
        )
    }

    @Test
    fun `edgeRefusalPolicy keeps stock retry cap for non-edge HTTP status on played HLS`() {
        val s = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = true))
        // HTTP 500 or 429 is an answer, not an outage: capped at DEFAULT_MIN_LOADABLE_RETRY_COUNT (3).
        val limit = DefaultLoadErrorHandlingPolicy.DEFAULT_MIN_LOADABLE_RETRY_COUNT
        assertEquals(
            C.TIME_UNSET,
            s.edgeRefusalPolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MANIFEST, httpException(500), limit + 1)),
        )
        assertEquals(
            C.TIME_UNSET,
            s.edgeRefusalPolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, httpException(429), limit + 1)),
        )
    }

    @Test
    fun `edgeRefusalPolicy falls back to stock retry count before play or after gaveUp`() {
        val stock = DefaultLoadErrorHandlingPolicy()
        val unplayed = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = false))
        assertEquals(
            stock.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA),
            unplayed.edgeRefusalPolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA),
        )
        val gaveUp = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = true, gaveUp = true))
        assertEquals(
            stock.getMinimumLoadableRetryCount(C.DATA_TYPE_MANIFEST),
            gaveUp.edgeRefusalPolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MANIFEST),
        )
    }

    // --- playedLivePolicy ---

    @Test
    fun `playedLivePolicy retries played PROGRESSIVE and DASH outages forever at 1s cap`() {
        val prog = stack(route = StreamRoute.PROGRESSIVE, tune = TuneState(hasPlayed = true))
        assertEquals(Int.MAX_VALUE, prog.playedLivePolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
        assertEquals(
            LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS,
            prog.playedLivePolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, IOException("eof"), 10)),
        )

        val dash = stack(route = StreamRoute.DASH, tune = TuneState(hasPlayed = true))
        assertEquals(Int.MAX_VALUE, dash.playedLivePolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA))
        assertEquals(Int.MAX_VALUE, dash.playedLivePolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MANIFEST))
        assertEquals(
            LivePreviewPolicies.PROGRESSIVE_LIVE_RETRY_MS,
            dash.playedLivePolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MANIFEST, IOException("eof"), 10)),
        )
    }

    @Test
    fun `playedLivePolicy does not override HLS route`() {
        val stock = DefaultLoadErrorHandlingPolicy()
        val hls = stack(route = StreamRoute.HLS, tune = TuneState(hasPlayed = true))
        assertEquals(
            stock.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA),
            hls.playedLivePolicy.getMinimumLoadableRetryCount(C.DATA_TYPE_MEDIA),
        )
    }

    @Test
    fun `playedLivePolicy respects stock HTTP status limits for DASH and PROGRESSIVE`() {
        val dash = stack(route = StreamRoute.DASH, tune = TuneState(hasPlayed = true))
        val dashLimit = DefaultLoadErrorHandlingPolicy.DEFAULT_MIN_LOADABLE_RETRY_COUNT
        assertEquals(
            C.TIME_UNSET,
            dash.playedLivePolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, httpException(503), dashLimit + 1)),
        )

        val prog = stack(route = StreamRoute.PROGRESSIVE, tune = TuneState(hasPlayed = true))
        val progLimit = DefaultLoadErrorHandlingPolicy.DEFAULT_MIN_LOADABLE_RETRY_COUNT_PROGRESSIVE_LIVE
        assertEquals(
            C.TIME_UNSET,
            prog.playedLivePolicy.getRetryDelayMsFor(loadError(C.DATA_TYPE_MEDIA, httpException(503), progLimit + 1)),
        )
    }

    // --- mayBeClip ---

    @Test
    fun `mayBeClip accepts 200 fixed-length channel response and rejects Range, local, HLS, DASH, non-200, chunked, stale`() {
        val url = "http://panel.example/live/1.ts"
        val tune = TuneState()
        val s = stack(url = url, tune = tune)
        val req = Request.Builder().url(url).build()

        assertTrue(s.mayBeClip(req, okResponse(req, code = 200, contentLength = 1024L), tune))

        // Range request
        val rangeReq = Request.Builder().url(url).header("Range", "bytes=0-100").build()
        assertFalse(s.mayBeClip(rangeReq, okResponse(rangeReq, code = 200, contentLength = 1024L), tune))

        // Local timeshift
        val localUrl = "http://127.0.0.1:12345/timeshift.ts"
        val localStack = stack(url = localUrl, tune = tune)
        val localReq = Request.Builder().url(localUrl).build()
        assertFalse(localStack.mayBeClip(localReq, okResponse(localReq, code = 200, contentLength = 1024L), tune))

        // Non-200
        assertFalse(s.mayBeClip(req, okResponse(req, code = 206, contentLength = 1024L), tune))
        assertFalse(s.mayBeClip(req, okResponse(req, code = 403, contentLength = 1024L), tune))

        // Unknown / chunked length
        assertFalse(s.mayBeClip(req, okResponse(req, code = 200, contentLength = -1L), tune))

        // Different URL (e.g. segment)
        val otherReq = Request.Builder().url("http://panel.example/live/seg1.ts").build()
        assertFalse(s.mayBeClip(otherReq, okResponse(otherReq, code = 200, contentLength = 1024L), tune))

        // Stale tune
        assertFalse(s.mayBeClip(req, okResponse(req, code = 200, contentLength = 1024L), TuneState()))

        // HLS / DASH responses
        val hlsTune = TuneState(responseWasHls = true)
        assertFalse(stack(url = url, tune = hlsTune).mayBeClip(req, okResponse(req, code = 200, contentLength = 1024L), hlsTune))
        val dashTune = TuneState(responseWasDash = true)
        assertFalse(stack(url = url, tune = dashTune).mayBeClip(req, okResponse(req, code = 200, contentLength = 1024L), dashTune))
    }
}
