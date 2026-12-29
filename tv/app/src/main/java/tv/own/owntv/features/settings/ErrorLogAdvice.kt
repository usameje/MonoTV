package tv.own.owntv.features.settings

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackErrorLog
import tv.own.owntv.player.PlayerFailureReason

/** The plain sentence under an error log entry: what it means or what to do. */
@StringRes
internal fun logAdvice(entry: PlaybackErrorLog.Entry): Int = when (entry.kind) {
    PlaybackErrorLog.Kind.REPORT -> R.string.settings_log_report
    PlaybackErrorLog.Kind.ERROR, PlaybackErrorLog.Kind.EVENT -> when (entry.reason) {
        null, PlayerFailureReason.LIVE_NO_FALLBACK -> R.string.settings_log_unknown
        PlayerFailureReason.STREAM_REPORT -> R.string.settings_log_report
        PlayerFailureReason.HTTP_401, PlayerFailureReason.HTTP_403 -> R.string.settings_log_account
        PlayerFailureReason.HTTP_509, PlayerFailureReason.ONE_SESSION_PROVIDER -> R.string.settings_log_busy
        PlayerFailureReason.HTTP_400, PlayerFailureReason.HTTP_404,
        PlayerFailureReason.SSL, PlayerFailureReason.FORMAT -> R.string.settings_log_provider
        PlayerFailureReason.NETWORK -> R.string.settings_log_network
        PlayerFailureReason.UNSUPPORTED_VIDEO, PlayerFailureReason.DRM, PlayerFailureReason.AUDIO -> R.string.settings_log_device
        PlayerFailureReason.DECODER_BUSY, PlayerFailureReason.DECODER_TRANSIENT,
        PlayerFailureReason.DECODER_MEMORY -> R.string.settings_log_retry
        PlayerFailureReason.SOFTWARE_FALLBACK, PlayerFailureReason.COPY_MODE_FALLBACK,
        PlayerFailureReason.ARCHIVE_SOFTWARE_FALLBACK, PlayerFailureReason.STEREO_FALLBACK,
        PlayerFailureReason.MPV_HANDOFF, PlayerFailureReason.LIVE_FALLBACK -> R.string.settings_log_solved
    }
}
