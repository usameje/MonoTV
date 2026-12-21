package tv.own.owntv.ui.components.mono

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class YouTubeStreamResolverTest {

    private val tieredH264Videos = listOf(
        VideoCandidate("https://v/4k-avc", height = 2160, codec = "avc1.640033", formatSuffix = "mp4", bitrate = 9_000, fps = 30),
        VideoCandidate("https://v/1080-av1", height = 1080, codec = "av01.0.08M.08", formatSuffix = "mp4", bitrate = 4_000, fps = 60),
        VideoCandidate("https://v/1080-vp9", height = 1080, codec = "vp9", formatSuffix = "webm", bitrate = 3_500, fps = 30),
        VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
        VideoCandidate("https://v/720-avc", height = 720, codec = "avc1.4d401f", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        VideoCandidate("https://v/480-avc", height = 480, codec = "avc1.4d401e", formatSuffix = "mp4", bitrate = 850, fps = 30),
    )

    private val standardAudio = listOf(
        AudioCandidate("https://a/ec3-m4a", codec = "ec-3", formatSuffix = "m4a", averageBitrate = 384),
        AudioCandidate("https://a/opus", codec = "opus", formatSuffix = "webm", averageBitrate = 160),
        AudioCandidate("https://a/m4a-low", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 96),
        AudioCandidate("https://a/m4a-high", codec = "mp4a.40.2", formatSuffix = "m4a", averageBitrate = 128),
    )

    @Test
    fun mapsBitrateEstimatesToTargetMaxHeightTiers() {
        assertEquals(1080, targetMaxHeightForBitrate(0L))
        assertEquals(1080, targetMaxHeightForBitrate(-1L))
        assertEquals(1080, targetMaxHeightForBitrate(5_000_000L))
        assertEquals(1080, targetMaxHeightForBitrate(100_000_000L))
        assertEquals(720, targetMaxHeightForBitrate(4_999_999L))
        assertEquals(720, targetMaxHeightForBitrate(2_000_000L))
        assertEquals(480, targetMaxHeightForBitrate(1_999_999L))
        assertEquals(480, targetMaxHeightForBitrate(500_000L))
    }

    @Test
    fun selects1080pH264WithM4aOnFastOrUnknownBandwidthEvenWhen720pMuxedExists() {
        val muxed = listOf(
            VideoCandidate("https://m/720-avc", height = 720, codec = "avc1.64001F", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        )
        val fast = selectBestTrailerStreams("fast", tieredH264Videos, standardAudio, muxed, estimatedBitrateBps = 20_000_000L)
        assertEquals(ResolvedTrailer("fast", "https://v/1080-avc", "https://a/m4a-high", isMuxed = false), fast)
        assertFalse(fast!!.isMuxed)

        val unknown = selectBestTrailerStreams("unk", tieredH264Videos, standardAudio, muxed, estimatedBitrateBps = 0L)
        assertEquals(ResolvedTrailer("unk", "https://v/1080-avc", "https://a/m4a-high", isMuxed = false), unknown)
    }

    @Test
    fun selects720pH264OnMediumBandwidthAnd480pOnSlowBandwidth() {
        val medium = selectBestTrailerStreams(
            "med",
            tieredH264Videos,
            standardAudio,
            muxed = emptyList(),
            estimatedBitrateBps = 3_500_000L,
        )
        assertEquals(ResolvedTrailer("med", "https://v/720-avc", "https://a/m4a-high", isMuxed = false), medium)

        val slow = selectBestTrailerStreams(
            "slow",
            tieredH264Videos,
            standardAudio,
            muxed = emptyList(),
            estimatedBitrateBps = 1_200_000L,
        )
        assertEquals(ResolvedTrailer("slow", "https://v/480-avc", "https://a/m4a-high", isMuxed = false), slow)
    }

    @Test
    fun fallsBackToSmallestAvailableHeightWhenNoStreamFitsSlowTarget() {
        val videoOnly = listOf(
            VideoCandidate("https://v/1080-avc", height = 1080, codec = "avc1.640028", formatSuffix = "mp4", bitrate = 2_800, fps = 30),
            VideoCandidate("https://v/720-avc", height = 720, codec = "avc1.4d401f", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
        )
        val resolved = selectBestTrailerStreams(
            "no480",
            videoOnly,
            standardAudio,
            muxed = emptyList(),
            estimatedBitrateBps = 1_000_000L,
        )
        assertEquals(ResolvedTrailer("no480", "https://v/720-avc", "https://a/m4a-high", isMuxed = false), resolved)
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
    fun computesBoundedByteRangeChunksAndParsesContentRange() {
        val unset = C.LENGTH_UNSET.toLong()
        assertTrue(isGoogleVideoHost("rr3---sn-4g5e6nsz.googlevideo.com"))
        assertTrue(isGoogleVideoHost("GOOGLEVIDEO.COM"))
        assertFalse(isGoogleVideoHost("example.com"))
        assertFalse(isGoogleVideoHost("evilgooglevideo.com"))

        // Unbounded request with unknown total length caps at chunk size.
        assertEquals(YOUTUBE_CHUNK_SIZE_BYTES, computeNextChunkLength(0L, unset, unset))
        // Bounded small probe (e.g. MP4 moov header) keeps its small length.
        assertEquals(65_536L, computeNextChunkLength(0L, 65_536L, unset))
        // Final chunk clamps to remaining bytes in total resource length.
        val total = 5_000_000L
        assertEquals(YOUTUBE_CHUNK_SIZE_BYTES, computeNextChunkLength(0L, unset, total))
        assertEquals(YOUTUBE_CHUNK_SIZE_BYTES, computeNextChunkLength(YOUTUBE_CHUNK_SIZE_BYTES, unset, total))
        assertEquals(total - 2 * YOUTUBE_CHUNK_SIZE_BYTES, computeNextChunkLength(2 * YOUTUBE_CHUNK_SIZE_BYTES, unset, total))
        assertEquals(0L, computeNextChunkLength(total, unset, total))

        assertEquals(15_432_100L, parseContentRangeTotalLength("bytes 0-2097151/15432100"))
        assertEquals(unset, parseContentRangeTotalLength("bytes 0-2097151/*"))
        assertEquals(unset, parseContentRangeTotalLength(null))
    }

    @Test
    fun cacheHonorsTtlLruAndVideoIdEvictionAcrossTiers() {
        var now = 1_000L
        val cache = TrailerStreamCache(maxEntries = 2, ttlMs = 30_000L, clockMs = { now })
        val first = ResolvedTrailer("k1", "https://v/1", "https://a/1")
        val second = ResolvedTrailer("k2", "https://v/2", "https://a/2")
        val third = ResolvedTrailer("k3", "https://v/3", null)

        cache.put(first, "k1@1080")
        cache.put(second, "k2@720")
        assertEquals(first, cache.get("k1@1080"))
        cache.put(third, "k3@480")
        assertNull(cache.get("k2@720"))
        assertEquals(first, cache.get("k1@1080"))
        assertEquals(third, cache.get("k3@480"))

        // Explicit eviction by videoId clears tiered cache entries immediately.
        cache.evict("k1")
        assertNull(cache.get("k1@1080"))

        // TTL expiry evicts stale URLs cleanly.
        now += 30_000L
        assertNull(cache.get("k3@480"))
    }

    @Test
    fun trailerQualitiesListPlayableHeightsBestFirstWithoutAv1OrAbove1080() {
        val muxed = listOf(VideoCandidate("https://m/360", height = 360, codec = "avc1.42001E", formatSuffix = "mp4", bitrate = 500, fps = 30))
        val streams = TrailerStreams("q", tieredH264Videos, standardAudio, muxed)
        assertEquals(listOf(1080, 720, 480, 360), trailerQualities(streams))
    }

    @Test
    fun trailerQualitiesDropVideoOnlyStreamsWhenThereIsNoAudio() {
        val muxed = listOf(VideoCandidate("https://m/720", height = 720, codec = "avc1.64001F", formatSuffix = "mp4", bitrate = 1_500, fps = 30))
        assertEquals(listOf(720), trailerQualities(TrailerStreams("noaudio", tieredH264Videos, emptyList(), muxed)))
    }

    @Test
    fun selectTrailerForHeightTakesTheBest1080pWithAudioByDefaultWhateverTheBandwidth() {
        val streams = TrailerStreams("def", tieredH264Videos, standardAudio, emptyList())
        assertEquals(
            ResolvedTrailer("def", "https://v/1080-avc", "https://a/m4a-high", isMuxed = false),
            selectTrailerForHeight(streams, TRAILER_DEFAULT_MAX_HEIGHT),
        )
    }

    @Test
    fun selectTrailerForHeightHonoursALowerCapAndPrefersH264AtTheSameHeight() {
        val streams = TrailerStreams("cap", tieredH264Videos, standardAudio, emptyList())
        assertEquals("https://v/720-avc", selectTrailerForHeight(streams, 720)?.videoUrl)
        val vp9Only = TrailerStreams(
            "vp9",
            listOf(VideoCandidate("https://v/1080-vp9", height = 1080, codec = "vp9", formatSuffix = "webm", bitrate = 3_500, fps = 30)),
            standardAudio,
            emptyList(),
        )
        assertEquals("https://v/1080-vp9", selectTrailerForHeight(vp9Only, 1080)?.videoUrl)
    }

    @Test
    fun selectTrailerForHeightFallsBackToMuxedAndToTheLowestWhenNothingFitsTheCap() {
        val muxed = listOf(
            VideoCandidate("https://m/720", height = 720, codec = "avc1.64001F", formatSuffix = "mp4", bitrate = 1_500, fps = 30),
            VideoCandidate("https://m/480", height = 480, codec = "avc1.4d401e", formatSuffix = "mp4", bitrate = 800, fps = 30),
        )
        val noAudio = TrailerStreams("mux", tieredH264Videos, emptyList(), muxed)
        assertEquals(ResolvedTrailer("mux", "https://m/720", audioUrl = null, isMuxed = true), selectTrailerForHeight(noAudio, 1080))
        assertEquals("https://m/480", selectTrailerForHeight(noAudio, 240)?.videoUrl)
        assertNull(selectTrailerForHeight(TrailerStreams("none", emptyList(), standardAudio, emptyList()), 1080))
    }
}
