package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import tv.own.owntv.core.home.mono.LivePicture

/** The picture of a live channel on mpv that counts for its quality badge. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvLiveQualityTest {
    private val h = MpvHarness()
    private val picture get() = h.player.livePicture.value

    private fun play(key: String, live: Boolean = true) {
        h.player.play("http://localhost/live/a", contentKey = key, isLive = live)
        h.settle()
    }

    @Test
    fun `one quality is the decoded picture, known only once the file is open`() {
        play("1:LIVE:a")
        assertEquals(LivePicture("1:LIVE:a", null), picture)
        h.core.property("width", 720); h.core.property("height", 576); h.settle()
        assertNull("still the last file's", picture?.size)
        h.opened()
        assertEquals(1920 to 1080, picture?.size)
        play("1:LIVE:b")
        assertEquals(LivePicture("1:LIVE:b", null), picture)
        h.player.stop()
        assertNull(picture)
    }

    @Test
    fun `several qualities - the largest on offer, not the one shown`() {
        play("1:LIVE:a")
        h.core.props["file-format"] = "hls"
        h.core.props["track-list/0/demux-w"] = 3840; h.core.props["track-list/0/demux-h"] = 2160
        h.core.props["track-list/2/type"] = "video"; h.core.props["track-list/2/id"] = 2
        h.core.props["track-list/2/demux-w"] = 1920; h.core.props["track-list/2/demux-h"] = 1080
        h.opened()
        // [MpvHarness.opened] lists two tracks; this stream has a third.
        h.core.props["track-list/count"] = 3
        h.core.fileLoaded(); h.settle()
        assertEquals(3840 to 2160, picture?.size)
    }

    @Test
    fun `a file of a fixed length and a catch-up programme do not count`() {
        play("1:LIVE:a")
        h.core.props["file-size"] = 4_000_000L
        h.opened()
        assertNull(picture?.size)
        play("1:CATCHUP:a", live = false)
        assertNull(picture)
    }
}
