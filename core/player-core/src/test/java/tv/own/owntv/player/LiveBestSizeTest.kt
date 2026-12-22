package tv.own.owntv.player

import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackGroup
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Which picture size of a live stream counts for its quality badge. */
@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class LiveBestSizeTest {
    private val ok = C.FORMAT_HANDLED
    private val beyond = C.FORMAT_EXCEEDS_CAPABILITIES
    private val no = C.FORMAT_UNSUPPORTED_SUBTYPE

    /** One adaptive group, the smallest entry selected, as a preview with a limit does. */
    private fun offers(vararg entries: Pair<Pair<Int, Int>, Int>): Tracks {
        val formats = entries.mapIndexed { i, (size, _) ->
            Format.Builder().setId("$i").setSampleMimeType(MimeTypes.VIDEO_H264).setWidth(size.first).setHeight(size.second).build()
        }
        val smallest = entries.indices.minBy { entries[it].first.second }
        return Tracks(
            listOf(
                Tracks.Group(
                    TrackGroup(*formats.toTypedArray()), true,
                    entries.map { it.second }.toIntArray(), BooleanArray(entries.size) { it == smallest },
                ),
            ),
        )
    }

    @Test
    fun `the offered 1080p counts while the preview shows 360p`() {
        val tracks = offers((640 to 360) to ok, (1920 to 1080) to ok, (1280 to 720) to ok)
        assertEquals(1920 to 1080, VideoQuality.bestSize(tracks, decoded = 640 to 360))
        assertEquals("known before the first picture", 1920 to 1080, VideoQuality.bestSize(tracks, decoded = null))
    }

    @Test
    fun `4K this TV cannot play does not count`() {
        assertEquals(1920 to 1080, VideoQuality.bestSize(offers((3840 to 2160) to no, (1920 to 1080) to ok), 1920 to 1080))
        assertEquals("the only playable one", 1920 to 1080, VideoQuality.bestSize(offers((3840 to 2160) to no, (0 to 0) to ok), 1920 to 1080))
    }

    @Test
    fun `badge and Quality menu agree on what is playable`() {
        val tracks = offers((3840 to 2160) to beyond, (1920 to 1080) to ok)
        assertEquals(VideoQuality.heightsOf(tracks).first(), VideoQuality.bestSize(tracks, null)?.second)
    }

    @Test
    fun `a single quality is the decoded picture`() {
        assertEquals(720 to 576, VideoQuality.bestSize(offers((1920 to 1080) to ok), 720 to 576))
        assertNull(VideoQuality.bestSize(offers((1920 to 1080) to ok), null))
        assertNull(VideoQuality.bestSize(offers((1920 to 1080) to ok), 0 to 0))
    }

    @Test
    fun `several qualities without a size are not known`() =
        assertNull(VideoQuality.bestSize(offers((0 to 0) to ok, (0 to 0) to ok), 640 to 360))

    @Test
    fun `mpv's list works the same`() {
        val list = listOf(640 to 360, 1920 to 1080, 0 to 0)
        assertEquals(1920 to 1080, VideoQuality.bestSize(list.size, list, 640 to 360))
        assertEquals(1280 to 720, VideoQuality.bestSize(1, listOf(0 to 0), 1280 to 720))
    }

    @Test
    fun `mpv - a file has a fixed length, a stream and a live playlist have not`() {
        assertTrue(VideoQuality.mpvFixedLength("mpegts", 4_000_000, true, false))
        assertFalse(VideoQuality.mpvFixedLength("mpegts", null, true, true))
        assertFalse("the length is the playlist's own", VideoQuality.mpvFixedLength("hls", 900, true, true))
        assertFalse(VideoQuality.mpvFixedLength("hls", null, false, false))
        assertTrue("a finished playlist", VideoQuality.mpvFixedLength("hls", 900, true, false))
        assertFalse(VideoQuality.mpvFixedLength(null, null, null, null))
    }
}
