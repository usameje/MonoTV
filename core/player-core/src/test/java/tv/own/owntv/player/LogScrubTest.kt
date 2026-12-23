package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** No address and no host in the playback log. */
class LogScrubTest {
    @Test
    fun `an address becomes a mark that is the same each time`() {
        val a = LogScrub.clean("play() url=http://north.invalid:8080/live/u/p/1.ts muted=true")
        assertFalse(a, "north" in a || "8080" in a || "live/" in a)
        assertTrue("its ending still helps", ".ts>" in a && a.endsWith("muted=true"))
        assertEquals(a, LogScrub.clean("play() url=http://north.invalid:8080/live/u/p/1.ts muted=true"))
        assertTrue(a != LogScrub.clean("play() url=http://north.invalid:8080/live/u/p/2.ts muted=true"))
    }

    @Test
    fun `the system's own words name no host`() {
        for (line in listOf(
            "Unable to resolve host \"north.invalid\": No address",
            "Failed to connect to north.invalid/10.1.2.3:80",
            "failed to connect to /10.1.2.3 (port 80)",
        )) {
            val clean = LogScrub.clean(line)
            assertFalse(clean, "north" in clean || "10.1.2.3" in clean)
        }
    }

    @Test
    fun `everything else stays readable`() {
        for (line in listOf("video decoder: OMX.MS.AVC.Decoder (hardware, init 78ms)", "ua=VLC/3.0.20 LibVLC/3.0.20", "knownHlsHost=false bufferMs=9590"))
            assertEquals(line, LogScrub.clean(line))
    }
}
