package tv.own.owntv.player

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection.END
import tv.own.owntv.core.i18n.HorizontalDirection.START
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.features.live.mono.LivePreviewPolicy
import tv.own.owntv.features.live.mono.PreviewNote

/** The keys, the button and the texts of a live channel that does not play. */
class LiveFailurePolicyTest {
    private val zapping = PlayerRemoteOptions()
    private fun upDown(up: Boolean, options: PlayerRemoteOptions = zapping, canZap: Boolean = true, history: Boolean = true) =
        LiveFailurePolicy.upDown(up, options, canZap, history)

    @Test
    fun `only a reason another try can change has Retry`() {
        val retry = PreviewNote.entries.filter { LiveFailurePolicy.button(it, recordingConflict = false) == FailureButton.RETRY }
        assertEquals(
            setOf(PreviewNote.OFFLINE, PreviewNote.NO_ANSWER, PreviewNote.ACCOUNT_BUSY, PreviewNote.DECODER_BUSY, PreviewNote.FAILED),
            retry.toSet(),
        )
    }

    @Test
    fun `a channel the provider is not sending has no button and says to come back`() {
        val note = LivePreviewPolicy.failed(PlaybackFailure.NotSent, null)
        assertEquals(FailureButton.NONE, LiveFailurePolicy.button(note, recordingConflict = false))
        assertEquals(R.string.live_failure_later, LiveFailurePolicy.advice(note))
    }

    @Test
    fun `a timeout, a lost connection, a busy decoder and too many connections have Retry`() {
        val failures = listOf(
            PlaybackFailure.Channel to null, // no picture in time
            PlaybackFailure.LostConnection to null,
            PlaybackFailure.NoInternet to null,
            PlaybackFailure.DecoderBusy to null,
            PlaybackFailure.AccountInUse to null,
            PlaybackFailure.Channel to PlayerFailureReason.NETWORK,
        )
        failures.forEach { (failure, reason) ->
            val note = LivePreviewPolicy.failed(failure, reason)
            assertEquals("$failure $reason", FailureButton.RETRY, LiveFailurePolicy.button(note, recordingConflict = false))
        }
    }

    @Test
    fun `up and down change channel and follow the swap`() {
        assertEquals(UpDownAction.NEXT, upDown(up = true))
        assertEquals(UpDownAction.PREVIOUS, upDown(up = false))
        val swapped = PlayerRemoteOptions(swapChannelKeys = true)
        assertEquals(UpDownAction.PREVIOUS, upDown(up = true, options = swapped))
        assertEquals(UpDownAction.NEXT, upDown(up = false, options = swapped))
    }

    @Test
    fun `up and down keep the job the setting gives them`() {
        val history = PlayerRemoteOptions(dpadUpDown = PlayerDpadUpDownAction.CONTROLS_AND_HISTORY)
        assertEquals(UpDownAction.HISTORY, upDown(up = true, options = history))
        assertEquals(UpDownAction.CONTROLS, upDown(up = false, options = history))
        assertEquals(UpDownAction.CONTROLS, upDown(up = true, options = history, history = false))
        val off = PlayerRemoteOptions(dpadUpDown = PlayerDpadUpDownAction.DISABLED)
        assertEquals(UpDownAction.NOTHING, upDown(up = true, options = off))
        assertEquals(UpDownAction.PASS, upDown(up = true, canZap = false))
    }

    @Test
    fun `left and right open the lists with and without Retry`() {
        for (button in listOf(FailureButton.NONE, FailureButton.RETRY)) {
            assertEquals(SideAction.CHANNEL_LIST, LiveFailurePolicy.side(START, button, hasChannelList = true, hasHistory = true))
            assertEquals(SideAction.HISTORY, LiveFailurePolicy.side(END, button, hasChannelList = true, hasHistory = true))
            assertEquals(SideAction.NOTHING, LiveFailurePolicy.side(START, button, hasChannelList = false, hasHistory = true))
        }
    }

    @Test
    fun `a recording conflict keeps left and right for its two buttons, whatever the reason`() {
        PreviewNote.entries.forEach { assertEquals(FailureButton.RECORDING, LiveFailurePolicy.button(it, recordingConflict = true)) }
        assertEquals(SideAction.BUTTONS, LiveFailurePolicy.side(START, FailureButton.RECORDING, hasChannelList = true, hasHistory = true))
        assertEquals(SideAction.BUTTONS, LiveFailurePolicy.side(END, FailureButton.RECORDING, hasChannelList = true, hasHistory = true))
    }

    @Test
    fun `the hint names only keys that change channel`() {
        assertEquals(R.string.live_failure_keys, LiveFailurePolicy.keysHint(zapping, canZap = true))
        for (job in listOf(PlayerDpadUpDownAction.CONTROLS_AND_HISTORY, PlayerDpadUpDownAction.DISABLED)) {
            assertEquals(R.string.live_failure_keys_ch, LiveFailurePolicy.keysHint(PlayerRemoteOptions(dpadUpDown = job), canZap = true))
        }
        assertNull(LiveFailurePolicy.keysHint(zapping, canZap = false))
    }

    @Test
    fun `every language has the texts, with the key names left to right`() {
        val files = File("src/main/res").listFiles().orEmpty().map { File(it, "strings_live.xml") }.filter { it.exists() }
        assertEquals("English and 27 translations", 28, files.size)
        files.forEach { file ->
            val lines = file.readLines().filter { "name=\"live_failure_" in it }
            assertEquals(file.path, 8, lines.size)
            val keys = lines.filter { "live_failure_keys" in it }
            assertTrue(file.path, keys.all { "CH+ / CH−" in it })
            if ("values-ar" in file.path || "values-ckb" in file.path) {
                assertTrue(file.path, keys.all { "\\u2066CH+ / CH−\\u2069" in it })
            }
        }
    }
}
