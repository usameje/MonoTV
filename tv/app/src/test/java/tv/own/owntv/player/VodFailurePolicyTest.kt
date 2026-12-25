package tv.own.owntv.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R

/** What a film or an episode that does not play says, and that nothing technical gets on screen. */
class VodFailurePolicyTest {
    private val secret = "http://user:pass@host.invalid/movie/1.mkv HEVC 3840x2160"
    private val failures = listOf(
        PlaybackFailure.Raw(secret), PlaybackFailure.HardwareFormat("3840x2160", "HEVC"), PlaybackFailure.HardwareFallback("3840x2160"),
        PlaybackFailure.HardwareDisabled("3840x2160"), PlaybackFailure.ExoDecode(secret), PlaybackFailure.ExoPlay(secret),
        PlaybackFailure.BothEnginesMpvFirst(PlaybackFailure.Raw(secret)), PlaybackFailure.StreamUnavailable(true),
        PlaybackFailure.LostConnection, PlaybackFailure.NoInternet, PlaybackFailure.FileCorrupt, PlaybackFailure.NotStreaming,
        PlaybackFailure.DecoderBusy, PlaybackFailure.AccountInUse, PlaybackFailure.FairPlay, PlaybackFailure.MpvOpenDecode,
    )
    private val headlines = setOf(R.string.vod_failure_title, R.string.vod_failure_title_tv, R.string.live_preview_offline)

    private fun texts(failure: PlaybackFailure, reason: PlayerFailureReason? = null) = VodFailurePolicy.texts(failure, reason, false)

    @Test
    fun `every failure has one of the fixed headlines and a line without engine text`() {
        for (failure in failures) for (reason in PlayerFailureReason.entries + null) {
            val texts = texts(failure, reason)
            assertTrue("$failure $reason", texts.headline in headlines)
            val setting = R.string.settings_hardware_decoding.takeIf { failure is PlaybackFailure.HardwareDisabled }
            assertEquals("only the setting's name is ever filled in: $failure", setting, texts.setting)
        }
    }

    @Test
    fun `the reasons a film has of its own`() {
        assertEquals(R.string.vod_failure_damaged, texts(PlaybackFailure.FileCorrupt).line)
        assertEquals(R.string.vod_failure_not_streaming, texts(PlaybackFailure.NotStreaming).line)
        assertEquals(R.string.vod_failure_not_found, texts(PlaybackFailure.Raw(secret), PlayerFailureReason.HTTP_404).line)
        assertEquals(R.string.vod_failure_format, texts(PlaybackFailure.HardwareFormat("4K", "HEVC")).line)
        assertEquals(R.string.vod_failure_title_tv, texts(PlaybackFailure.HardwareFormat("4K", "HEVC")).headline)
        assertEquals(R.string.vod_failure_failed, texts(PlaybackFailure.Raw(secret)).line)
    }

    @Test
    fun `a recording that uses the only stream is named before any other reason`() {
        for (failure in failures) {
            assertEquals(R.string.player_recording_conflict, VodFailurePolicy.texts(failure, null, recordingConflict = true).line)
        }
    }

    @Test
    fun `the screen reads no codec, resolution or engine text`() {
        val message = File("src/main/java/tv/own/owntv/player/VodFailureMessage.kt").readText()
        val hud = File("src/main/java/tv/own/owntv/player/PlayerHud.kt").readText() +
            File("src/main/java/tv/own/owntv/player/PlayerHudOverlays.kt").readText()
        assertTrue("VodFailureMessage(" in hud)
        for (technical in listOf("player_raw_error", ".raw", ".spec", "displayText", "describe")) assertFalse(technical, technical in message)
        for (technical in listOf("player_raw_error", "info.raw", "info.spec", "displayText()")) assertFalse(technical, technical in hud)
    }

    @Test
    fun `every language has the texts`() {
        val files = File("src/main/res").listFiles().orEmpty().map { File(it, "strings_live.xml") }.filter { it.exists() }
        assertEquals("English and 27 translations", 28, files.size)
        files.forEach { file ->
            val lines = file.readLines().filter { "name=\"vod_failure_" in it }
            assertEquals(file.path, 10, lines.size)
            assertEquals("only the line about a setting has a gap: ${file.path}", 1, lines.count { "%1\$s" in it })
        }
    }
}
