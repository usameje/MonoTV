package tv.own.owntv.features.live.mono

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.PlayerFailureReason

/** Why a preview shows no picture. */
class LivePreviewPolicyTest {
    private val on = PreviewFacts(enabled = true)
    private fun note(facts: PreviewFacts) = LivePreviewPolicy.note(facts)
    private fun failed(failure: PlaybackFailure?, reason: PlayerFailureReason? = null) = note(on.copy(failed = true, failure = failure, reason = reason))

    @Test
    fun `nothing is said while it plays or starts`() {
        assertNull(note(on))
        assertNull(note(on.copy(playing = true, offline = true)))
    }

    @Test
    fun `what the user can change comes before what went wrong`() {
        assertEquals(PreviewNote.OFF, note(PreviewFacts(enabled = false, offline = true, failed = true)))
        assertEquals(PreviewNote.OFFLINE, note(on.copy(offline = true, failed = true)))
        assertEquals(PreviewNote.ONE_STREAM, note(on.copy(blocked = true)))
        assertEquals(PreviewNote.NO_ANSWER, note(on.copy(noLink = true)))
    }

    @Test
    fun `each failure has its line and an unknown one a general line`() {
        assertEquals(PreviewNote.ACCOUNT_BUSY, failed(PlaybackFailure.AccountInUse))
        assertEquals(PreviewNote.REFUSED, failed(PlaybackFailure.Channel, PlayerFailureReason.HTTP_403))
        assertEquals(PreviewNote.NOT_FOUND, failed(PlaybackFailure.Channel, PlayerFailureReason.HTTP_404))
        assertEquals(PreviewNote.FORMAT, failed(PlaybackFailure.Channel, PlayerFailureReason.UNSUPPORTED_VIDEO))
        assertEquals(PreviewNote.PROTECTED, failed(PlaybackFailure.FairPlay))
        assertEquals(PreviewNote.NO_ANSWER, failed(PlaybackFailure.LostConnection))
        assertEquals(PreviewNote.FAILED, failed(PlaybackFailure.Channel))
        assertEquals(PreviewNote.FAILED, failed(null))
    }

    @Test
    fun `what the provider wrote is never shown`() {
        assertEquals(PreviewNote.FAILED, failed(PlaybackFailure.Raw("blocked, see http://north.invalid/list")))
        val texts = File("src/main/res").listFiles().orEmpty().map { File(it, "strings_live.xml") }.filter { it.exists() }
        assertEquals("English and 27 translations", 28, texts.size)
        texts.forEach { file ->
            val lines = file.readLines().filter { "live_preview_" in it }
            assertEquals(file.path, 10, lines.size)
            // No room for an address or a name: the lines take nothing from outside.
            lines.forEach { assertFalse(file.path, "%" in it || "http" in it) }
        }
    }

    @Test
    fun `a visit of the same channel is a new request`() {
        val channel = tv.own.owntv.core.database.entity.ChannelEntity(id = 1, sourceId = 1, name = "North", streamUrl = "")
        assertTrue(CardFocus(channel, 1) != CardFocus(channel, 2))
    }
}
