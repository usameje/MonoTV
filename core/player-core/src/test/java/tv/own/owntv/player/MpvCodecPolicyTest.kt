package tv.own.owntv.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MpvCodecPolicyTest {

    @Test
    fun `ffmpegCodecName reads short names, FFmpeg long descriptions, and returns null when unknown`() {
        assertEquals("h264", MpvCodecPolicy.ffmpegCodecName("h264"))
        assertEquals("mpeg4", MpvCodecPolicy.ffmpegCodecName("mpeg4 (MPEG-4 part 2)"))
        assertEquals("msmpeg4v3", MpvCodecPolicy.ffmpegCodecName("msmpeg4v3"))

        mapOf(
            "H.264 / AVC / MPEG-4 AVC / MPEG-4 part 10" to "h264",
            "H.265 / HEVC (High Efficiency Video Coding)" to "hevc",
            "HEVC (High Efficiency Video Coding)" to "hevc",
            "MPEG-2 video" to "mpeg2video",
            "MPEG-4 part 2" to "mpeg4",
            "SMPTE VC-1" to "vc1",
            "Google VP9" to "vp9",
            "On2 VP8" to "vp8",
            "Alliance for Open Media AV1" to "av1",
        ).forEach { (desc, expected) ->
            assertEquals(desc, expected, MpvCodecPolicy.ffmpegCodecName(desc))
        }

        assertNull(MpvCodecPolicy.ffmpegCodecName(null))
        assertNull(MpvCodecPolicy.ffmpegCodecName(""))
        assertNull(MpvCodecPolicy.ffmpegCodecName("   "))
        assertNull(MpvCodecPolicy.ffmpegCodecName("Motion JPEG"))
        assertNull(MpvCodecPolicy.ffmpegCodecName("MPEG-4 part 2 Microsoft variant version 3"))
    }

    @Test
    fun `hwdecCovers distinguishes covered, uncovered, and unknown codecs`() {
        for (codec in listOf("h264", "hevc", "vp9", "av1", "mpeg2video", "mpeg4 (MPEG-4 part 2)", "H.264 / AVC")) {
            assertEquals(codec, true, MpvCodecPolicy.hwdecCovers(codec))
        }
        assertEquals(false, MpvCodecPolicy.hwdecCovers("mjpeg"))
        assertEquals(false, MpvCodecPolicy.hwdecCovers("msmpeg4v3"))
        assertNull(MpvCodecPolicy.hwdecCovers(null))
        assertNull(MpvCodecPolicy.hwdecCovers("Motion JPEG"))
    }

    @Test
    fun `aspectLabel matches standard aspect boundaries and formats arbitrary ratios`() {
        assertNull(MpvCodecPolicy.aspectLabel(0, 1080))
        assertNull(MpvCodecPolicy.aspectLabel(1920, 0))
        assertNull(MpvCodecPolicy.aspectLabel(-1920, 1080))

        // 16:9 (1.72..1.82)
        assertEquals("16:9", MpvCodecPolicy.aspectLabel(1920, 1080))
        assertEquals("16:9", MpvCodecPolicy.aspectLabel(1720, 1000))
        assertEquals("16:9", MpvCodecPolicy.aspectLabel(1820, 1000))
        assertEquals("1.71:1", MpvCodecPolicy.aspectLabel(1710, 1000))
        assertEquals("1.83:1", MpvCodecPolicy.aspectLabel(1830, 1000))

        // 4:3 (1.28..1.40)
        assertEquals("4:3", MpvCodecPolicy.aspectLabel(1440, 1080))
        assertEquals("4:3", MpvCodecPolicy.aspectLabel(1280, 1000))
        assertEquals("4:3", MpvCodecPolicy.aspectLabel(1400, 1000))
        assertEquals("1.27:1", MpvCodecPolicy.aspectLabel(1270, 1000))

        // 21:9 (>= 2.15)
        assertEquals("21:9", MpvCodecPolicy.aspectLabel(2560, 1080))
        assertEquals("21:9", MpvCodecPolicy.aspectLabel(2150, 1000))
        assertEquals("2.14:1", MpvCodecPolicy.aspectLabel(2140, 1000))

        // 16:10 (1.55..1.66)
        assertEquals("16:10", MpvCodecPolicy.aspectLabel(1920, 1200))
        assertEquals("16:10", MpvCodecPolicy.aspectLabel(1550, 1000))
        assertEquals("16:10", MpvCodecPolicy.aspectLabel(1660, 1000))
        assertEquals("1.54:1", MpvCodecPolicy.aspectLabel(1540, 1000))

        // Arbitrary ratios
        assertEquals("1.00:1", MpvCodecPolicy.aspectLabel(1000, 1000))
        assertEquals("2.00:1", MpvCodecPolicy.aspectLabel(2000, 1000))
    }

    @Test
    fun `targetHwdec and targetVo cover the hardware, copy, and software matrix`() {
        assertEquals("mediacodec", MpvCodecPolicy.targetHwdec(hwDecodingActive = true, forceCopy = false))
        assertEquals("mediacodec_embed", MpvCodecPolicy.targetVo(hwDecodingActive = true, forceCopy = false))

        assertEquals("mediacodec-copy", MpvCodecPolicy.targetHwdec(hwDecodingActive = true, forceCopy = true))
        assertEquals("gpu", MpvCodecPolicy.targetVo(hwDecodingActive = true, forceCopy = true))

        assertEquals("no", MpvCodecPolicy.targetHwdec(hwDecodingActive = false, forceCopy = false))
        assertEquals("gpu", MpvCodecPolicy.targetVo(hwDecodingActive = false, forceCopy = false))

        assertEquals("no", MpvCodecPolicy.targetHwdec(hwDecodingActive = false, forceCopy = true))
        assertEquals("gpu", MpvCodecPolicy.targetVo(hwDecodingActive = false, forceCopy = true))
    }

    @Test
    fun `videoMimeFor maps known FFmpeg video codecs and returns null for unknown`() {
        assertEquals("video/avc", MpvCodecPolicy.videoMimeFor("h264"))
        assertEquals("video/avc", MpvCodecPolicy.videoMimeFor("AVC1"))
        assertEquals("video/hevc", MpvCodecPolicy.videoMimeFor("hevc"))
        assertEquals("video/hevc", MpvCodecPolicy.videoMimeFor("h265"))
        assertEquals("video/av01", MpvCodecPolicy.videoMimeFor("av1"))
        assertEquals("video/x-vnd.on2.vp9", MpvCodecPolicy.videoMimeFor("vp9"))
        assertEquals("video/x-vnd.on2.vp8", MpvCodecPolicy.videoMimeFor("vp8"))
        assertEquals("video/mpeg2", MpvCodecPolicy.videoMimeFor("mpeg2video"))
        assertEquals("video/mp4v-es", MpvCodecPolicy.videoMimeFor("mpeg4"))
        assertEquals("video/wvc1", MpvCodecPolicy.videoMimeFor("vc1"))
        assertEquals("video/wvc1", MpvCodecPolicy.videoMimeFor("vc-1"))
        assertNull(MpvCodecPolicy.videoMimeFor("mjpeg"))
    }

    @Test
    fun `mediaSpec builds semantic specs and returns null when empty`() {
        assertNull(MpvCodecPolicy.mediaSpec(null, 0, 0, null, directRender = true))

        val hwDirect = MpvCodecPolicy.mediaSpec("hevc", 3840, 2160, "mediacodec", directRender = true)
        assertEquals("HEVC", hwDirect?.codec)
        assertEquals("3840x2160", hwDirect?.resolution)
        assertEquals(DecoderSpec.Hardware(direct = true), hwDirect?.decoder)

        val hwCopy = MpvCodecPolicy.mediaSpec("h264", 1920, 1080, "mediacodec-copy", directRender = false)
        assertEquals(DecoderSpec.Hardware(direct = false), hwCopy?.decoder)

        val sw = MpvCodecPolicy.mediaSpec(null, 0, 0, "no", directRender = false)
        assertEquals(DecoderSpec.Software(gpu = true), sw?.decoder)

        val named = MpvCodecPolicy.mediaSpec(null, 0, 0, "vaapi", directRender = true)
        assertTrue(named?.decoder is DecoderSpec.Named)
        assertEquals(DecoderSpec.Named("vaapi", hardware = true, direct = true), named?.decoder)
    }
}
