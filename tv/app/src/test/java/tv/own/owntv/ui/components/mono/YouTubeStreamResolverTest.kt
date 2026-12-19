package tv.own.owntv.ui.components.mono

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamResolverTest {

    @Test
    fun prefers720pMuxedMp4Over1080pMuxedAndDualStreamDash() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
            VideoCandidate("https://v/720-avc", height = 720, codec = "avc1.4d401f", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("https://a/m4a-high", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128),
        )
        val muxed = listOf(
            VideoCandidate("https://m/360-avc", height = 360, codec = "avc1.42001E", formatSuffix = "mp4", bitrate = 700, fps = 30),
            VideoCandidate("https://m/720-av1", height = 720, codec = "av01.0.05M.08", formatSuffix = "mp4", bitrate = 2_000, fps = 30),
            VideoCandidate("https://m/720-avc", height = 720, codec = "avc1.64001F", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
            VideoCandidate("https://m/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 3_000, fps = 30),
        )
        val resolved = selectBestTrailerStreams("mux720", videoOnly, audio, muxed)
        assertEquals(ResolvedTrailer("mux720", "https://m/720-avc", audioUrl = null, isMuxed = true), resolved)
        assertTrue(resolved!!.isMuxed)
    }

    @Test
    fun prefers720pH264WithM4aOver1080pVp9Av1AndSub720Muxed() {
        val videoOnly = listOf(
            VideoCandidate("https://v/4k-avc", height = 2160, codec = "avc1.640033", formatSuffix = "mp4", bitrate = 9_000, fps = 30),
            VideoCandidate("https://v/1080-av1", height = 1080, codec = "av01.0.08M.08", formatSuffix = "mp4", bitrate = 4_000, fps = 60),
            VideoCandidate("https://v/1080-vp9", height = 1080, codec = "vp9", formatSuffix = "webm", bitrate = 3_500, fps = 30),
            VideoCandidate("https://v/720-avc", height = 720, codec = "avc1.4d401f", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("https://a/ec3-m4a", codec = "ec-3", formatSuffix = "m4a", averageBitrate = 384),
            AudioCandidate("https://a/opus", codec = "opus", formatSuffix = "webm", averageBitrate = 160),
            AudioCandidate("https://a/m4a-low", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 96),
            AudioCandidate("https://a/m4a-high", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128),
        )
        val lowMuxed = listOf(
            VideoCandidate("https://m/360-avc", height = 360, codec = "avc1.42001E", formatSuffix = "mp4", bitrate = 700, fps = 30),
        )
        val resolved = selectBestTrailerStreams("abc123", videoOnly, audio, muxed = lowMuxed)
        assertEquals(ResolvedTrailer("abc123", "https://v/720-avc", "https://a/m4a-high", isMuxed = false), resolved)
        assertFalse(resolved!!.isMuxed)
    }

    @Test
    fun fallsBackTo1080pH264WhenNo720pExists() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("https://a/m4a-high", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128),
        )
        val resolved = selectBestTrailerStreams("only1080", videoOnly, audio, muxed = emptyList())
        assertEquals(ResolvedTrailer("only1080", "https://v/1080-avc", "https://a/m4a-high", isMuxed = false), resolved)
    }

    @Test
    fun prefersWebmOpusAudioOverOtherFormatsWhenNoM4aExists() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("https://a/ec3", codec = "ec-3", formatSuffix = "mp4", averageBitrate = 384),
            AudioCandidate("https://a/opus-low", codec = "opus", formatSuffix = "webm", averageBitrate = 96),
            AudioCandidate("https://a/opus-high", codec = "opus", formatSuffix = "webm", averageBitrate = 160),
        )
        val resolved = selectBestTrailerStreams("opusid", videoOnly, audio, muxed = emptyList())
        assertEquals(ResolvedTrailer("opusid", "https://v/1080-avc", "https://a/opus-high", isMuxed = false), resolved)
    }

    @Test
    fun fallsBackToAnyPlayableAudioWhenNeitherM4aNorWebmOpusExists() {
        val videoOnly = listOf(
            VideoCandidate("https://v/720-avc", height = 720, codec = "avc1.4d401f", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("   ", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 256),
            AudioCandidate("https://a/vorbis", codec = "vorbis", formatSuffix = "ogg", averageBitrate = 128),
        )
        val resolved = selectBestTrailerStreams("anyAudio", videoOnly, audio, muxed = emptyList())
        assertEquals(ResolvedTrailer("anyAudio", "https://v/720-avc", "https://a/vorbis", isMuxed = false), resolved)
    }

    @Test
    fun fallsBackToVp9WhenNoH264VideoOnlyExists() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-av1", height = 1080, codec = "av01.0.08M.08", formatSuffix = "mp4", bitrate = 5_000, fps = 30),
            VideoCandidate("https://v/720-vp9", height = 720, codec = "vp09.00.31.08", formatSuffix = "webm", bitrate = 1_800, fps = 30),
        )
        val audio = listOf(
            AudioCandidate("https://a/opus", codec = "opus", formatSuffix = "webm", averageBitrate = 128),
        )
        val resolved = selectBestTrailerStreams("vp9id", videoOnly, audio, muxed = emptyList())
        assertEquals(ResolvedTrailer("vp9id", "https://v/720-vp9", "https://a/opus", isMuxed = false), resolved)
    }

    @Test
    fun neverReturnsVideoOnlyWithoutAudioWhenNoMuxedFallbackExists() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 3_000, fps = 30),
            VideoCandidate("https://v/720-vp9", height = 720, codec = "vp9", formatSuffix = "webm", bitrate = 1_800, fps = 30),
        )
        assertNull(selectBestTrailerStreams("noAudio", videoOnly, audio = emptyList(), muxed = emptyList()))
        val blankAudio = listOf(AudioCandidate("  ", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128))
        assertNull(selectBestTrailerStreams("blankAudio", videoOnly, audio = blankAudio, muxed = emptyList()))
    }

    @Test
    fun fallsBackToMuxedH264WhenAudioIsMissing() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 3_000, fps = 30),
        )
        val muxed = listOf(
            VideoCandidate("https://m/720-av1", height = 720, codec = "av01.0.05M.08", formatSuffix = "mp4", bitrate = 2_000, fps = 30),
            VideoCandidate("https://m/360-avc", height = 360, codec = "avc1.42001E", formatSuffix = "mp4", bitrate = 700, fps = 30),
            VideoCandidate("https://m/720-avc", height = 720, codec = "avc1.64001F", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        )
        val resolved = selectBestTrailerStreams("muxid", videoOnly, audio = emptyList(), muxed = muxed)
        assertEquals(ResolvedTrailer("muxid", "https://m/720-avc", audioUrl = null, isMuxed = true), resolved)
        assertTrue(resolved!!.isMuxed)
    }

    @Test
    fun returnsNullWhenOnlyAv1OrAbove1080pAvailable() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-av1", height = 1080, codec = "av01.0.08M.08", formatSuffix = "mp4", bitrate = 3_000, fps = 30),
            VideoCandidate("https://v/1440-avc", height = 1440, codec = "avc1.640032", formatSuffix = "mp4", bitrate = 6_000, fps = 30),
        )
        val audio = listOf(AudioCandidate("https://a/m4a", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128))
        assertNull(selectBestTrailerStreams("none", videoOnly, audio, muxed = emptyList()))
    }

    @Test
    fun cacheHonorsTtlLruAndExplicitEviction() {
        var now = 1_000L
        val cache = TrailerStreamCache(maxEntries = 2, ttlMs = 30_000L, clockMs = { now })
        val first = ResolvedTrailer("k1", "https://v/1", "https://a/1")
        val second = ResolvedTrailer("k2", "https://v/2", "https://a/2")
        val third = ResolvedTrailer("k3", "https://v/3", null)

        cache.put(first)
        cache.put(second)
        // Touch k1 so k2 becomes least-recently-used.
        assertEquals(first, cache.get("k1"))
        cache.put(third)
        assertNull(cache.get("k2"))
        assertEquals(first, cache.get("k1"))
        assertEquals(third, cache.get("k3"))

        // Explicit eviction (e.g., on HTTP 403) removes entry immediately.
        cache.evict("k1")
        assertNull(cache.get("k1"))

        // TTL expiry evicts stale URLs cleanly.
        now += 30_000L
        assertNull(cache.get("k3"))
    }
}
