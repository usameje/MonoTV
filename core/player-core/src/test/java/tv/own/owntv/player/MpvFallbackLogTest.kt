package tv.own.owntv.player

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import tv.own.owntv.player.MpvFallbackLog.ExoFailureContext
import tv.own.owntv.player.MpvFallbackLog.Reason
import tv.own.owntv.player.MpvFallbackLog.Scope
import tv.own.owntv.player.MpvFallbackLog.Trigger

@UnstableApi
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class MpvFallbackLogTest {

    @Test
    fun `classifyVodExoFailure maps every Exo failure category accurately`() {
        assertEquals(
            Reason.CONTAINER_DEMUX,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoPlay("ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED"),
                ExoFailureContext(errorCode = PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED),
            ),
        )
        assertEquals(
            Reason.VIDEO_CODEC_UNSUPPORTED,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoDecode("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"),
                ExoFailureContext(
                    errorCode = PlaybackException.ERROR_CODE_DECODING_FORMAT_UNSUPPORTED,
                    videoMime = MimeTypes.VIDEO_H265,
                ),
            ),
        )
        assertEquals(
            Reason.NO_VIDEO_FRAME,
            MpvFallbackLog.classifyVodExoFailure(PlaybackFailure.AudioNoVideo, ExoFailureContext(noVideoFrame = true)),
        )
        assertEquals(
            Reason.AUDIO_UNSUPPORTED_AFTER_FFMPEG,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoDecode("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"),
                ExoFailureContext(audioUnsupported = true, ffmpegAvailable = true),
            ),
        )
        assertEquals(
            Reason.AUDIO_UNSUPPORTED_NO_FFMPEG,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoDecode("ERROR_CODE_DECODING_FORMAT_UNSUPPORTED"),
                ExoFailureContext(audioUnsupported = true, ffmpegAvailable = false),
            ),
        )
        assertEquals(
            Reason.AUDIO_DECODE_OR_SINK_FAILED,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoDecode("ERROR_CODE_AUDIO_TRACK_INIT_FAILED"),
                ExoFailureContext(errorCode = PlaybackException.ERROR_CODE_AUDIO_TRACK_INIT_FAILED),
            ),
        )
        assertEquals(
            Reason.HTTP_OR_NETWORK,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoPlay("ERROR_CODE_IO_BAD_HTTP_STATUS"),
                ExoFailureContext(errorCode = PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS, httpStatus = 403),
            ),
        )
        assertEquals(
            Reason.SUBTITLE_REQUIREMENT,
            MpvFallbackLog.classifyVodExoFailure(PlaybackFailure.ImageFormat, null),
        )
        assertEquals(
            Reason.STALL_OR_TIMEOUT,
            MpvFallbackLog.classifyVodExoFailure(
                PlaybackFailure.ExoPlay("ERROR_CODE_TIMEOUT"),
                ExoFailureContext(errorCode = PlaybackException.ERROR_CODE_TIMEOUT),
            ),
        )
        assertEquals(
            Reason.OTHER,
            MpvFallbackLog.classifyVodExoFailure(PlaybackFailure.ExoPlay("ERROR_CODE_UNSPECIFIED"), null),
        )
    }

    @Test
    fun `classifyLiveReason distinguishes pins, settings, lessons, manual toggle, and automatic fallbacks`() {
        assertEquals(Trigger.MANUAL_TOGGLE to Reason.USER_MANUAL_TOGGLE, MpvFallbackLog.classifyLiveReason("user chose compatibility mode", true))
        assertEquals(Trigger.ROUTE_PIN to Reason.USER_PIN_OR_OVERRIDE, MpvFallbackLog.classifyLiveReason("mpv (pinned)", true))
        assertEquals(Trigger.ROUTE_SETTING to Reason.USER_PIN_OR_OVERRIDE, MpvFallbackLog.classifyLiveReason("mpv (setting)", true))
        assertEquals(Trigger.ROUTE_LESSON to Reason.LEARNED_PANEL_QUIRK, MpvFallbackLog.classifyLiveReason("mpv (panel refuses segments)", true))
        assertEquals(Trigger.ROUTE_LESSON to Reason.LEARNED_PANEL_QUIRK, MpvFallbackLog.classifyLiveReason("mpv (untrusted certificate)", true))
        assertEquals(Trigger.AUTO_FALLBACK to Reason.AUDIO_UNSUPPORTED_AFTER_FFMPEG, MpvFallbackLog.classifyLiveReason("no decodable audio track", true))
        assertEquals(Trigger.AUTO_FALLBACK to Reason.AUDIO_UNSUPPORTED_NO_FFMPEG, MpvFallbackLog.classifyLiveReason("no decodable audio track", false))
        assertEquals(Trigger.AUTO_FALLBACK to Reason.NO_VIDEO_FRAME, MpvFallbackLog.classifyLiveReason("no video frame rendered (audio plays, no picture)", true))
        assertEquals(Trigger.AUTO_FALLBACK to Reason.HTTP_OR_NETWORK, MpvFallbackLog.classifyLiveReason("provider refuses ExoPlayer every segment (403)", true))
        assertEquals(Trigger.AUTO_FALLBACK to Reason.STALL_OR_TIMEOUT, MpvFallbackLog.classifyLiveReason("ExoPlayer never opened it (12s, no frame and no error)", true))
    }

    @Test
    fun `formatLine redacts stream URLs and credentials`() {
        val line = MpvFallbackLog.formatLine(
            scope = Scope.VOD,
            trigger = Trigger.AUTO_FALLBACK,
            reason = Reason.HTTP_OR_NETWORK,
            code = "HTTP_403",
            ffmpegAvailable = true,
            video = "video/hevc/3840x2160",
            audio = "audio/vnd.dts/6ch",
            detail = "Failed to open http://alice:supersecret@panel.example.com:8080/movie/alice/supersecret/999.mkv?token=xyz",
        )
        assertTrue(line.contains("scope=vod trigger=auto_fallback reason=http_or_network"))
        assertTrue(line.contains("code=HTTP_403 ffmpeg=on video=video/hevc/3840x2160 audio=audio/vnd.dts/6ch"))
        assertFalse("URL host must be redacted", line.contains("panel.example.com"))
        assertFalse("credentials must be redacted", line.contains("supersecret"))
        assertFalse("username must be redacted", line.contains("alice"))
        assertFalse("token must be redacted", line.contains("token=xyz"))
    }

    @Test
    fun `PlaybackErrorLog records MPV_HANDOFF only on automatic fallbacks, never on user override or toggle`() {
        val context = RuntimeEnvironment.getApplication()
        PlaybackErrorLog.clear(context)

        // Manual toggle and user pin/override must NOT pollute PlaybackErrorLog.
        MpvFallbackLog.record(
            context = context,
            scope = Scope.VOD,
            trigger = Trigger.MANUAL_TOGGLE,
            reason = Reason.USER_MANUAL_TOGGLE,
            ffmpegAvailable = true,
            detail = "hud_toggle",
        )
        MpvFallbackLog.record(
            context = context,
            scope = Scope.VOD,
            trigger = Trigger.ROUTE_SETTING,
            reason = Reason.USER_PIN_OR_OVERRIDE,
            ffmpegAvailable = true,
            detail = "MPV_FIRST",
        )
        // Flush async single-thread writer by reading after a brief clear/append barrier.
        Thread.sleep(100)
        assertTrue("non-automatic triggers must not write PlaybackErrorLog", PlaybackErrorLog.read(context).isEmpty())

        // Automatic fallback writes one MPV_HANDOFF EVENT.
        MpvFallbackLog.recordVodAutoFallback(
            context = context,
            isArchive = false,
            failure = PlaybackFailure.AudioNoVideo,
            exoContext = ExoFailureContext(
                noVideoFrame = true,
                videoMime = MimeTypes.VIDEO_H265,
                videoWidth = 3840,
                videoHeight = 2160,
                audioMime = MimeTypes.AUDIO_DTS,
                audioChannels = 6,
                ffmpegAvailable = true,
                detail = "no_video_frame",
            ),
        )
        // Wait briefly for PlaybackErrorLog's single-thread writer to flush to disk.
        var entries = PlaybackErrorLog.read(context)
        repeat(20) {
            if (entries.isNotEmpty()) return@repeat
            Thread.sleep(25)
            entries = PlaybackErrorLog.read(context)
        }
        assertEquals(1, entries.size)
        assertEquals(PlaybackErrorLog.Kind.EVENT, entries[0].kind)
        assertEquals(PlayerFailureReason.MPV_HANDOFF, entries[0].reason)
        assertEquals("ExoPlayer", entries[0].engine)
        assertFalse(entries[0].live)
        assertTrue(entries[0].raw.orEmpty().contains("reason=no_video_frame"))

        PlaybackErrorLog.clear(context)
    }
}
