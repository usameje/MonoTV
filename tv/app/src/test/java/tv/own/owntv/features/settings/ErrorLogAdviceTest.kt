package tv.own.owntv.features.settings

import org.junit.Assert.assertEquals
import org.junit.Test
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.PlayerFailureReason

class ErrorLogAdviceTest {
    @Test
    fun `advice for one reason of each group`() {
        assertEquals(R.string.settings_log_report, logAdvice(entry(PlayerFailureReason.STREAM_REPORT)))
        assertEquals(R.string.settings_log_report, logAdvice(entry(null, PlaybackErrorLog.Kind.REPORT)))
        assertEquals(R.string.settings_log_account, logAdvice(entry(PlayerFailureReason.HTTP_401)))
        assertEquals(R.string.settings_log_busy, logAdvice(entry(PlayerFailureReason.HTTP_509)))
        assertEquals(R.string.settings_log_provider, logAdvice(entry(PlayerFailureReason.SSL)))
        assertEquals(R.string.settings_log_network, logAdvice(entry(PlayerFailureReason.NETWORK)))
        assertEquals(R.string.settings_log_device, logAdvice(entry(PlayerFailureReason.UNSUPPORTED_VIDEO)))
        assertEquals(R.string.settings_log_retry, logAdvice(entry(PlayerFailureReason.DECODER_BUSY)))
        assertEquals(R.string.settings_log_solved, logAdvice(entry(PlayerFailureReason.SOFTWARE_FALLBACK)))
        assertEquals(R.string.settings_log_solved, logAdvice(entry(PlayerFailureReason.SOFTWARE_FALLBACK, PlaybackErrorLog.Kind.EVENT)))
        assertEquals(R.string.settings_log_unknown, logAdvice(entry(PlayerFailureReason.LIVE_NO_FALLBACK)))
    }

    @Test
    fun `an entry without a reason is unknown`() {
        assertEquals(R.string.settings_log_unknown, logAdvice(entry(null)))
    }

    private fun entry(reason: PlayerFailureReason?, kind: PlaybackErrorLog.Kind = PlaybackErrorLog.Kind.ERROR) =
        PlaybackErrorLog.Entry(
            atMs = 0L,
            engine = "exo",
            live = false,
            reason = reason,
            spec = null,
            raw = null,
            model = "TV",
            android = "Android 14",
            kind = kind,
        )
}
