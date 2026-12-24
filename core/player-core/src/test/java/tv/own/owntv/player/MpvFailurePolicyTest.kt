package tv.own.owntv.player

import dev.jdtech.mpv.MPVLib.MpvEndFileReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.MpvFailurePolicy.HttpRefusal
import tv.own.owntv.player.MpvFailurePolicy.LadderRung

class MpvFailurePolicyTest {

    @Test
    fun `reachedEnd handles unknown duration, short clips, and long films`() {
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 0L, positionMs = 0L))
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = -1_000L, positionMs = 500L))

        // Short clip (12 s): tolerance capped at duration / 4 = 3 s, not flat 8 s.
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 12_000L, positionMs = 0L))
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 12_000L, positionMs = 8_999L))
        assertTrue(MpvFailurePolicy.reachedEnd(durationMs = 12_000L, positionMs = 9_000L))

        // Very short clip (4 s): tolerance is 1 s.
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 4_000L, positionMs = 0L))
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 4_000L, positionMs = 2_999L))
        assertTrue(MpvFailurePolicy.reachedEnd(durationMs = 4_000L, positionMs = 3_000L))

        // 32 s boundary and long film (60 min): flat 8 s tolerance applies.
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 32_000L, positionMs = 23_999L))
        assertTrue(MpvFailurePolicy.reachedEnd(durationMs = 32_000L, positionMs = 24_000L))
        assertFalse(MpvFailurePolicy.reachedEnd(durationMs = 3_600_000L, positionMs = 3_591_999L))
        assertTrue(MpvFailurePolicy.reachedEnd(durationMs = 3_600_000L, positionMs = 3_592_000L))
    }

    @Test
    fun `shouldHardResetOnEarlyEndFile resets only VOD before FILE_LOADED while expecting playback`() {
        assertTrue(MpvFailurePolicy.shouldHardResetOnEarlyEndFile(fileLoaded = false, expectingPlayback = true, isLive = false))
        assertFalse(MpvFailurePolicy.shouldHardResetOnEarlyEndFile(fileLoaded = false, expectingPlayback = true, isLive = true))
        assertFalse(MpvFailurePolicy.shouldHardResetOnEarlyEndFile(fileLoaded = true, expectingPlayback = true, isLive = false))
        assertFalse(MpvFailurePolicy.shouldHardResetOnEarlyEndFile(fileLoaded = false, expectingPlayback = false, isLive = false))
    }

    @Test
    fun `streamLavfOptionsFor enables live TS reconnects only for live non-HLS ts paths`() {
        val tsUrl = "http://panel.example/live/u/p/42.ts?token=abc"
        val expectedLiveTs = "${MpvFailurePolicy.STREAM_RECONNECT_OPTIONS},${MpvFailurePolicy.LIVE_TS_RECONNECT_OPTIONS}"
        assertEquals(expectedLiveTs, MpvFailurePolicy.streamLavfOptionsFor(tsUrl, live = true, hls = false))
        // Panel redirecting .ts to an HLS manifest must not get reconnect_at_eof.
        assertEquals(MpvFailurePolicy.STREAM_RECONNECT_OPTIONS, MpvFailurePolicy.streamLavfOptionsFor(tsUrl, live = true, hls = true))
        // VOD / catch-up .ts must end normally at EOF.
        assertEquals(MpvFailurePolicy.STREAM_RECONNECT_OPTIONS, MpvFailurePolicy.streamLavfOptionsFor(tsUrl, live = false, hls = false))
        // Non-.ts live URLs and .ts in host/query only keep plain reconnects.
        assertEquals(
            MpvFailurePolicy.STREAM_RECONNECT_OPTIONS,
            MpvFailurePolicy.streamLavfOptionsFor("http://panel.example/live/u/p/42.m3u8", live = true, hls = false),
        )
        assertEquals(
            MpvFailurePolicy.STREAM_RECONNECT_OPTIONS,
            MpvFailurePolicy.streamLavfOptionsFor("http://line.ts/live/42?fmt=.ts", live = true, hls = false),
        )
    }

    @Test
    fun `hasTsPath inspects only the URL path`() {
        assertTrue(MpvFailurePolicy.hasTsPath("http://panel.example/live/1.ts"))
        assertTrue(MpvFailurePolicy.hasTsPath("http://panel.example/live/1.TS?token=1#frag"))
        assertFalse(MpvFailurePolicy.hasTsPath("http://line.ts/live/1"))
        assertFalse(MpvFailurePolicy.hasTsPath("http://panel.example/live/1?file=a.ts"))
        assertFalse(MpvFailurePolicy.hasTsPath("http://panel.example/live/1.m3u8"))
    }

    @Test
    fun `demuxerLavfOptionsFor covers all four combinations without duplicating genpts`() {
        assertEquals("", MpvFailurePolicy.demuxerLavfOptionsFor(trimmedRawTsProbe = false, tolerant = false))
        assertEquals("fflags=+nobuffer+genpts", MpvFailurePolicy.demuxerLavfOptionsFor(trimmedRawTsProbe = true, tolerant = false))
        assertEquals(
            "fflags=+discardcorrupt+genpts,err_detect=ignore_err",
            MpvFailurePolicy.demuxerLavfOptionsFor(trimmedRawTsProbe = false, tolerant = true),
        )
        val merged = MpvFailurePolicy.demuxerLavfOptionsFor(trimmedRawTsProbe = true, tolerant = true)
        assertEquals("fflags=+nobuffer+genpts+discardcorrupt,err_detect=ignore_err", merged)
        assertEquals(1, Regex("\\+genpts").findAll(merged).count())
    }

    @Test
    fun `httpStatusOf and httpRefusalKind separate busy, hard 4xx, and non-4xx errors`() {
        assertNull(MpvFailurePolicy.httpStatusOf(null))
        assertNull(MpvFailurePolicy.httpStatusOf("ffmpeg: http: HTTP error 503 Service Unavailable"))
        assertNull(MpvFailurePolicy.httpStatusOf("ffmpeg: http: HTTP error 509"))
        assertEquals(HttpRefusal.NONE, MpvFailurePolicy.httpRefusalKind(null))
        assertEquals(HttpRefusal.NONE, MpvFailurePolicy.httpRefusalKind("ffmpeg: http: HTTP error 503 Service Unavailable"))
        assertFalse(MpvFailurePolicy.isHardHttpRefusal("ffmpeg: http: HTTP error 503 Service Unavailable"))

        for (code in listOf(408, 429, 458, 460)) {
            val line = "ffmpeg: http: HTTP error $code"
            assertEquals(code, MpvFailurePolicy.httpStatusOf(line))
            assertEquals("code $code", HttpRefusal.BUSY, MpvFailurePolicy.httpRefusalKind(line))
            assertFalse("code $code", MpvFailurePolicy.isHardHttpRefusal(line))
        }
        assertTrue(MpvFailurePolicy.isSessionLimitRefusal("ffmpeg: http: HTTP error 458"))
        assertTrue(MpvFailurePolicy.isSessionLimitRefusal("ffmpeg: http: HTTP error 460"))
        assertFalse(MpvFailurePolicy.isSessionLimitRefusal("ffmpeg: http: HTTP error 429"))

        for (code in listOf(401, 403, 404, 410)) {
            val line = "ffmpeg: https: http error $code Refused"
            assertEquals(code, MpvFailurePolicy.httpStatusOf(line))
            assertEquals("code $code", HttpRefusal.HARD, MpvFailurePolicy.httpRefusalKind(line))
            assertTrue("code $code", MpvFailurePolicy.isHardHttpRefusal(line))
        }
    }

    @Test
    fun `ladderRungUseful rules out useless rungs on hard refusals and VOD session limits`() {
        val e401 = "ffmpeg: http: HTTP error 401 Unauthorized"
        val e403 = "ffmpeg: http: HTTP error 403 Forbidden"
        val e404 = "ffmpeg: http: HTTP error 404 Not Found"
        val e458 = "ffmpeg: http: HTTP error 458"
        val e503 = "ffmpeg: http: HTTP error 503 Service Unavailable"

        // Non-4xx keeps every rung.
        for (rung in LadderRung.entries) {
            assertTrue(MpvFailurePolicy.ladderRungUseful(rung, null, live = true))
            assertTrue(MpvFailurePolicy.ladderRungUseful(rung, e503, live = false))
        }

        // Session limit: live keeps the ladder, VOD stops every rung.
        for (rung in LadderRung.entries) {
            assertTrue("live $rung", MpvFailurePolicy.ladderRungUseful(rung, e458, live = true))
            assertFalse("vod $rung", MpvFailurePolicy.ladderRungUseful(rung, e458, live = false))
        }

        // 401/403 allow UA retry only; 404 rules out every rung.
        for (err in listOf(e401, e403)) {
            assertFalse(MpvFailurePolicy.ladderRungUseful(LadderRung.TOLERANT_DEMUX, err, live = true))
            assertFalse(MpvFailurePolicy.ladderRungUseful(LadderRung.DECODE_RESCUE, err, live = true))
            assertTrue(MpvFailurePolicy.ladderRungUseful(LadderRung.UA_RETRY, err, live = true))
        }
        for (rung in LadderRung.entries) {
            assertFalse("404 $rung", MpvFailurePolicy.ladderRungUseful(rung, e404, live = true))
        }
    }

    @Test
    fun `backoffMs doubles per attempt and caps at 32 seconds`() {
        assertEquals(1_000L, MpvFailurePolicy.backoffMs(0))
        assertEquals(1_000L, MpvFailurePolicy.backoffMs(1))
        assertEquals(2_000L, MpvFailurePolicy.backoffMs(2))
        assertEquals(4_000L, MpvFailurePolicy.backoffMs(3))
        assertEquals(32_000L, MpvFailurePolicy.backoffMs(6))
        assertEquals(32_000L, MpvFailurePolicy.backoffMs(7))
        assertEquals(32_000L, MpvFailurePolicy.backoffMs(50))
    }

    @Test
    fun `maxRetries, resumesOnNetworkBack, and endFileReasonName keep exact policy values`() {
        assertEquals(MpvFailurePolicy.MAX_AUTO_RETRIES, MpvFailurePolicy.maxRetries(isLive = true))
        assertEquals(2, MpvFailurePolicy.maxRetries(isLive = false))

        assertTrue(MpvFailurePolicy.resumesOnNetworkBack(isLive = true, hadPlayed = true, error = PlaybackFailure.NoInternet))
        assertTrue(MpvFailurePolicy.resumesOnNetworkBack(isLive = true, hadPlayed = true, error = PlaybackFailure.LostConnection))
        assertFalse(MpvFailurePolicy.resumesOnNetworkBack(isLive = true, hadPlayed = false, error = PlaybackFailure.NoInternet))
        assertFalse(MpvFailurePolicy.resumesOnNetworkBack(isLive = false, hadPlayed = true, error = PlaybackFailure.LostConnection))
        assertFalse(MpvFailurePolicy.resumesOnNetworkBack(isLive = true, hadPlayed = true, error = PlaybackFailure.Channel))
        assertFalse(MpvFailurePolicy.resumesOnNetworkBack(isLive = true, hadPlayed = true, error = null))

        assertEquals("eof", MpvFailurePolicy.endFileReasonName(MpvEndFileReason.EOF))
        assertEquals("stop", MpvFailurePolicy.endFileReasonName(MpvEndFileReason.STOP))
        assertEquals("quit", MpvFailurePolicy.endFileReasonName(MpvEndFileReason.QUIT))
        assertEquals("error", MpvFailurePolicy.endFileReasonName(MpvEndFileReason.ERROR))
        assertEquals("redirect", MpvFailurePolicy.endFileReasonName(MpvEndFileReason.REDIRECT))
        assertEquals("unknown(-1)", MpvFailurePolicy.endFileReasonName(-1))
    }
}
