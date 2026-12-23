package tv.own.owntv.player

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.features.live.mono.LivePreviewPolicy
import tv.own.owntv.features.live.mono.PreviewNote

/** What a film or an episode that does not play says: fixed texts, so never an engine's, a codec's or an address. */
internal data class VodFailureTexts(
    @param:StringRes val headline: Int,
    @param:StringRes val line: Int,
    /** The name of the setting [line] speaks of. */
    @param:StringRes val setting: Int? = null,
)

/** The rules of the message a film, an episode or a recorded programme shows when it does not play. */
internal object VodFailurePolicy {
    /** What happened and what to do; the recording's own line while one holds the only stream. */
    fun texts(failure: PlaybackFailure, reason: PlayerFailureReason?, recordingConflict: Boolean): VodFailureTexts = when {
        recordingConflict -> VodFailureTexts(R.string.vod_failure_title, R.string.player_recording_conflict)
        failure == PlaybackFailure.FileCorrupt -> VodFailureTexts(R.string.vod_failure_title, R.string.vod_failure_damaged)
        failure == PlaybackFailure.NotStreaming -> VodFailureTexts(R.string.vod_failure_title, R.string.vod_failure_not_streaming)
        failure is PlaybackFailure.HardwareDisabled ->
            VodFailureTexts(R.string.vod_failure_title_tv, R.string.vod_failure_hardware, R.string.settings_hardware_decoding)
        else -> LivePreviewPolicy.failed(failure, reason).let { VodFailureTexts(headline(it), line(it)) }
    }

    @StringRes
    private fun headline(note: PreviewNote): Int = when (note) {
        PreviewNote.OFFLINE -> R.string.live_preview_offline
        PreviewNote.FORMAT, PreviewNote.PROTECTED -> R.string.vod_failure_title_tv
        else -> R.string.vod_failure_title
    }

    @StringRes
    private fun line(note: PreviewNote): Int = when (note) {
        PreviewNote.NOT_SENT, PreviewNote.NOT_FOUND -> R.string.vod_failure_not_found
        PreviewNote.NO_ANSWER -> R.string.live_failure_no_answer
        PreviewNote.REFUSED -> R.string.vod_failure_refused
        PreviewNote.OFFLINE -> R.string.live_failure_connection
        PreviewNote.ACCOUNT_BUSY, PreviewNote.ONE_STREAM -> R.string.live_failure_account
        PreviewNote.FORMAT -> R.string.vod_failure_format
        PreviewNote.PROTECTED -> R.string.vod_failure_protected
        PreviewNote.DECODER_BUSY -> R.string.live_failure_decoder
        PreviewNote.FAILED, PreviewNote.OFF -> R.string.vod_failure_failed
    }
}
