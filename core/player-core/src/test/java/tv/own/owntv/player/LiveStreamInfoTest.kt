package tv.own.owntv.player

import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.media3.common.Format
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.hls.HlsManifest
import androidx.media3.exoplayer.hls.playlist.DefaultHlsPlaylistParserFactory
import androidx.media3.exoplayer.hls.playlist.HlsMediaPlaylist
import androidx.media3.exoplayer.hls.playlist.HlsMultivariantPlaylist
import java.io.ByteArrayInputStream
import java.time.Duration
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import tv.own.owntv.core.player.SurroundMode

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveStreamInfoTest {

    private fun newInfo(): LiveStreamInfo = LiveStreamInfo(
        player = { null },
        mainHandler = { Handler(Looper.getMainLooper()) },
        streamChips = { MutableStateFlow(emptyList()) },
        videoFps = { MutableStateFlow(null) },
        activeRoute = { StreamRoute.PROGRESSIVE },
        tune = { TuneState() },
        hwDecodingEnabled = { true },
        audioWatchdog = { AudioWatchdog() },
        surroundMode = { SurroundMode.AUTO },
        builtLoadControl = { null },
        effectivePrerollSecs = { 0 },
        prerollOverrideSecs = { null },
        currentUrl = { null },
    )

    @Test
    fun `mimeName maps known video subtypes and uppercases unknown ones`() {
        assertEquals("HEVC", LiveStreamInfo.mimeName("hevc"))
        assertEquals("HEVC", LiveStreamInfo.mimeName("HEVC"))
        assertEquals("H.264", LiveStreamInfo.mimeName("avc"))
        assertEquals("AV1", LiveStreamInfo.mimeName("av01"))
        assertEquals("VP9", LiveStreamInfo.mimeName("x-vnd.on2.vp9"))
        assertEquals("VP9", LiveStreamInfo.mimeName("vp9"))
        assertEquals("MPEG-4", LiveStreamInfo.mimeName("mp4v-es"))
        assertEquals("MPEG-2", LiveStreamInfo.mimeName("mpeg2"))
        assertEquals("VP8", LiveStreamInfo.mimeName("vp8"))
    }

    @Test
    fun `codecDetail formats exception message or simple class name`() {
        assertEquals("video codec: boom", LiveStreamInfo.codecDetail("video", IllegalStateException("boom")))
        assertEquals("audio codec: IllegalStateException", LiveStreamInfo.codecDetail("audio", IllegalStateException()))
    }

    @Test
    fun `aspectLabel classifies standard ratios and formats non-standard ones`() {
        assertNull(LiveStreamInfo.aspectLabel(0, 1080))
        assertNull(LiveStreamInfo.aspectLabel(1920, 0))
        assertNull(LiveStreamInfo.aspectLabel(-1920, 1080))

        assertEquals("16:9", LiveStreamInfo.aspectLabel(1920, 1080))
        assertEquals("16:9", LiveStreamInfo.aspectLabel(1720, 1000))
        assertEquals("16:9", LiveStreamInfo.aspectLabel(1820, 1000))
        assertEquals("1.71:1", LiveStreamInfo.aspectLabel(1710, 1000))

        assertEquals("4:3", LiveStreamInfo.aspectLabel(1440, 1080))
        assertEquals("4:3", LiveStreamInfo.aspectLabel(1280, 1000))
        assertEquals("4:3", LiveStreamInfo.aspectLabel(1400, 1000))

        assertEquals("21:9", LiveStreamInfo.aspectLabel(2560, 1080))
        assertEquals("21:9", LiveStreamInfo.aspectLabel(2150, 1000))

        assertEquals("16:10", LiveStreamInfo.aspectLabel(1920, 1200))
        assertEquals("16:10", LiveStreamInfo.aspectLabel(1550, 1000))
        assertEquals("16:10", LiveStreamInfo.aspectLabel(1660, 1000))

        assertEquals("2.00:1", LiveStreamInfo.aspectLabel(2000, 1000))
    }

    @Test
    fun `hlsShape returns null for non-HLS manifests and summarizes HLS playlists`() {
        assertNull(LiveStreamInfo.hlsShape(null))
        assertNull(LiveStreamInfo.hlsShape("not-a-manifest"))

        val masterText = """
            #EXTM3U
            #EXT-X-MEDIA:TYPE=AUDIO,GROUP-ID="aud",NAME="English",URI="audio_en.m3u8"
            #EXT-X-MEDIA:TYPE=SUBTITLES,GROUP-ID="subs",NAME="English",URI="subs_en.m3u8"
            #EXT-X-STREAM-INF:BANDWIDTH=6000000,RESOLUTION=1920x1080,AUDIO="aud",SUBTITLES="subs"
            v1080.m3u8
            #EXT-X-STREAM-INF:BANDWIDTH=3000000,RESOLUTION=1280x720,AUDIO="aud",SUBTITLES="subs"
            v720.m3u8
        """.trimIndent()
        val mediaText = """
            #EXTM3U
            #EXT-X-VERSION:3
            #EXT-X-TARGETDURATION:4
            #EXT-X-MEDIA-SEQUENCE:10
            #EXT-X-DISCONTINUITY-SEQUENCE:3
            #EXTINF:4.0,
            seg10.ts
        """.trimIndent()

        val factory = DefaultHlsPlaylistParserFactory()
        val master = factory.createPlaylistParser().parse(
            Uri.parse("https://cdn.example/master.m3u8"),
            ByteArrayInputStream(masterText.toByteArray()),
        ) as HlsMultivariantPlaylist
        val media = factory.createPlaylistParser(master, null).parse(
            Uri.parse("https://cdn.example/v1080.m3u8"),
            ByteArrayInputStream(mediaText.toByteArray()),
        ) as HlsMediaPlaylist
        val manifest = HlsManifest::class.java
            .getDeclaredConstructor(HlsMultivariantPlaylist::class.java, HlsMediaPlaylist::class.java)
            .apply { isAccessible = true }
            .newInstance(master, media)

        assertEquals(
            "variants=2 audios=1 subs=1 videos=0 muxedAudio=false muxedCaptions=0 discontinuitySeq=3",
            LiveStreamInfo.hlsShape(manifest),
        )
    }

    @Test
    fun `displayFps prefers declared frame rate and falls back to measured fpsSample`() {
        val info = newInfo()
        val undeclared = Format.Builder().setWidth(1920).setHeight(1080).build()
        val declared = Format.Builder().setWidth(1920).setHeight(1080).setFrameRate(50f).build()

        assertNull(info.displayFps(undeclared))
        assertEquals(50f, info.displayFps(declared)!!, 0.001f)

        info.fpsSample.publish(59.94f)
        assertEquals(59.94f, info.displayFps(undeclared)!!, 0.001f)
        // Declared still wins once present.
        assertEquals(50f, info.displayFps(declared)!!, 0.001f)
    }

    @Test
    fun `settledFps waits for a rate that can be trusted`() {
        // Timestamps at once, exact.
        assertEquals(59.94f, LiveStreamInfo.settledFps(59.94f, null, confident = false, attempts = 1)!!, 0f)
        // The counter only as a late fallback, and never a window that agreed with nothing.
        assertNull(LiveStreamInfo.settledFps(null, 25f, confident = true, attempts = 2))
        assertNull(LiveStreamInfo.settledFps(null, 28f, confident = false, attempts = LivePreviewPolicies.FPS_MAX_ATTEMPTS))
        assertEquals(25f, LiveStreamInfo.settledFps(null, 25f, confident = true, attempts = LivePreviewPolicies.FPS_MAX_ATTEMPTS)!!, 0f)
    }

    @Test
    fun `a channel that declares no rate is measured whatever the settings say`() {
        val info = newInfo()
        repeat(200) { info.ptsRate.add(it * 40_000L) }
        info.ensureFpsMeasurement()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(25f, info.fpsSample.lastFps!!, 0f)
    }

    @Test
    fun `the badge is there before the exact rate, which alone drives the display`() {
        val info = newInfo()
        repeat(20) { info.ptsRate.add(it * 40_000L) }
        val undeclared = Format.Builder().setWidth(1280).setHeight(720).build()
        assertEquals(listOf("16:9", "720p", "25 FPS"), info.buildStreamChips(undeclared, null))
        assertNull(info.displayFps(undeclared))
    }

    @Test
    fun `a stalling channel shows no rate instead of a wrong one`() {
        val info = newInfo()
        repeat(200) { info.ptsRate.add(it * 35_714L) }
        info.ensureFpsMeasurement()
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(2))
        assertNull(info.fpsSample.lastFps)
    }

    @Test
    fun `buildStreamChips orders aspect, resolution, fps, bitrate, and audio channels`() {
        val info = newInfo()
        val video = Format.Builder()
            .setWidth(3840)
            .setHeight(2160)
            .setFrameRate(59.94f)
            .setAverageBitrate(15_400_000)
            .build()
        val audio = Format.Builder().setChannelCount(6).build()

        assertEquals(
            listOf("16:9", "4K", "60 FPS", "15.4 Mbps", "5.1"),
            info.buildStreamChips(video, audio),
        )
    }

    @Test
    fun `buildStreamChips omits missing fields and maps all known channel layouts`() {
        val info = newInfo()
        info.fpsSample.publish(25f)
        val rawTsVideo = Format.Builder().setWidth(1280).setHeight(720).build()

        assertEquals(listOf("16:9", "720p", "25 FPS", "MONO"), info.buildStreamChips(rawTsVideo, Format.Builder().setChannelCount(1).build()))
        assertEquals(listOf("16:9", "720p", "25 FPS", "STEREO"), info.buildStreamChips(rawTsVideo, Format.Builder().setChannelCount(2).build()))
        assertEquals(listOf("16:9", "720p", "25 FPS", "7.1"), info.buildStreamChips(rawTsVideo, Format.Builder().setChannelCount(8).build()))
        assertEquals(listOf("16:9", "720p", "25 FPS"), info.buildStreamChips(rawTsVideo, Format.Builder().setChannelCount(4).build()))
        assertEquals(emptyList<String>(), info.buildStreamChips(null, null))
    }
}
