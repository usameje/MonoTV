package tv.own.owntv.player

import android.graphics.SurfaceTexture
import android.os.Looper
import android.view.Surface
import androidx.media3.common.util.UnstableApi
import androidx.media3.test.utils.robolectric.ShadowMediaCodecConfig
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import okhttp3.OkHttpClient
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.i18n.LocaleStore
import tv.own.owntv.core.network.ConnectivityObserver
import tv.own.owntv.core.network.StreamingHttpClient
import tv.own.owntv.core.player.PlaybackPrefsStore
import tv.own.owntv.core.settings.SettingsRepository
import java.net.InetSocketAddress
import java.time.Duration
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** Which refused HLS segments make the live engine say "this provider refuses them all", on a real ExoPlayer. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveSegmentRefusalTest {
    @get:Rule val codecs: ShadowMediaCodecConfig = ShadowMediaCodecConfig.withAllDefaultSupportedCodecs()

    private val media = requireNotNull(javaClass.getResourceAsStream("/media/sample_h264.ts")).readBytes()
    private lateinit var server: HttpServer
    private lateinit var url: String
    private lateinit var engine: LivePreviewEngine

    /** The playlist's newest segment: one more with every request, like a live window. */
    private val newest = AtomicInteger(6)

    /** The next [badLeft] new segments are answered with [badStatus], for good. */
    @Volatile private var badStatus = 0
    @Volatile private var badLeft = 0
    private val bad = ConcurrentHashMap.newKeySet<String>()

    @Before
    fun setUp() {
        LiveStreamQuirks.clearForTest()
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/live/", ::playlist)
            createContext("/seg/", ::segment)
            start()
        }
        url = "http://127.0.0.1:${server.address.port}/live/u/p/1.m3u8"
        val app = RuntimeEnvironment.getApplication()
        val settings = SettingsRepository(app, LocaleStore.from(app))
        engine = LivePreviewEngine(
            app, StreamingHttpClient(OkHttpClient()), PlayerDiagnostics(), settings,
            ConnectivityObserver(app), PlaybackPrefsStore(inert(), settings, inert()),
        )
        engine.stuckAfterMs = 60 * 60_000L // the test clock runs far ahead of the player's thread
        engine.setSurface(Surface(SurfaceTexture(0)))
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        engine.release()
        server.stop(0)
        LiveStreamQuirks.clearForTest()
    }

    private fun playlist(ex: HttpExchange) {
        val last = newest.incrementAndGet()
        val text = buildString {
            append("#EXTM3U\n#EXT-X-VERSION:3\n#EXT-X-TARGETDURATION:1\n")
            append("#EXT-X-MEDIA-SEQUENCE:${last - 5}\n#EXT-X-DISCONTINUITY-SEQUENCE:${last - 5}\n")
            for (n in last - 5..last) append("#EXT-X-DISCONTINUITY\n#EXTINF:1.0,\n/seg/$n.ts\n")
        }.toByteArray()
        ex.responseHeaders.add("Content-Type", "application/vnd.apple.mpegurl")
        ex.sendResponseHeaders(200, text.size.toLong())
        ex.responseBody.use { it.write(text) }
    }

    /** The server answers one request at a time, so the counting needs no lock. */
    private fun segment(ex: HttpExchange) {
        val name = ex.requestURI.path
        if (name !in bad && badLeft > 0) { badLeft--; bad += name }
        if (name in bad) {
            ex.sendResponseHeaders(badStatus, -1)
            ex.close()
            return
        }
        ex.responseHeaders.add("Content-Type", "video/mp2t")
        ex.sendResponseHeaders(200, media.size.toLong())
        runCatching { ex.responseBody.use { it.write(media) } }
    }

    private fun refuse(status: Int, segments: Int) { badStatus = status; badLeft = segments }

    @Test
    fun everySegmentForbiddenFromTheStartIsFlaggedButTeachesNothingByItself() {
        refuse(403, Int.MAX_VALUE)
        engine.play(url, muted = true)
        runUntil { engine.segmentsRefused.value }
        // The engine alone is the preview, or a Multiview tile: only the tune controller teaches.
        assertFalse(SegmentLessons.refuses(url))
    }

    @Test
    fun everySegmentMissingFromTheStartIsNotARefusal() {
        refuse(404, Int.MAX_VALUE)
        engine.play(url, muted = true)
        runUntil { bad.size >= 2 }
        runFor(2_000)
        assertFalse(engine.segmentsRefused.value)
    }

    @Test
    fun oneMissingSegmentInHealthyPlaybackIsNothing() = badWhilePlaying(404, 1)

    @Test
    fun twoMissingSegmentsInHealthyPlaybackAreNothing() = badWhilePlaying(404, 2)

    @Test
    fun twoForbiddenSegmentsAfterThePictureAreNothing() = badWhilePlaying(403, 2)

    private fun badWhilePlaying(status: Int, segments: Int) {
        engine.play(url, muted = true)
        runUntil { engine.state.value == LivePreviewEngine.State.PLAYING && engine.hasPicture }
        refuse(status, segments)
        runUntil { bad.size >= segments }
        runFor(3_000)
        assertEquals(segments, bad.size)
        assertFalse(engine.segmentsRefused.value)
        assertFalse(SegmentLessons.refuses(url))
        runUntil { engine.state.value == LivePreviewEngine.State.PLAYING }
    }

    /** Moves the clock in small steps until [done], failing after two minutes of player time. */
    private fun runUntil(done: () -> Boolean) {
        var spent = 0L
        while (!done()) {
            check(spent < 120_000) { "not reached: state=${engine.state.value} error=${engine.error.value} bad=${bad.size}" }
            step()
            spent += STEP_MS
        }
    }

    private fun runFor(ms: Long) = repeat((ms / STEP_MS).toInt()) { step() }

    private fun step() {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(STEP_MS))
        Thread.sleep(1)
    }

    private companion object {
        const val STEP_MS = 20L
    }
}
