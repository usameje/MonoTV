package tv.own.owntv.features.live.mono

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.player.PlaybackFailure
import tv.own.owntv.player.PlayerFailureReason

/** Why the preview shows no picture, in one short line: fixed texts only, so never an address or a playlist's name. */
internal enum class PreviewNote(@StringRes val text: Int) {
    OFF(R.string.live_preview_off),
    OFFLINE(R.string.live_preview_offline),
    ONE_STREAM(R.string.content_preview_single_stream),
    ACCOUNT_BUSY(R.string.live_preview_account_busy),
    REFUSED(R.string.live_preview_refused),
    NOT_FOUND(R.string.live_preview_not_found),
    NO_ANSWER(R.string.live_preview_no_answer),
    FORMAT(R.string.live_preview_format),
    PROTECTED(R.string.live_preview_protected),
    DECODER_BUSY(R.string.live_preview_decoder_busy),
    NOT_SENT(R.string.player_error_not_sent),
    FAILED(R.string.live_preview_failed),
}

/** What the page knows about its preview. */
internal data class PreviewFacts(
    val enabled: Boolean,
    val offline: Boolean = false,
    val playing: Boolean = false,
    /** The playlist's only connection is in use: the player, a download or a recording. */
    val blocked: Boolean = false,
    /** The portal gave no stream link. */
    val noLink: Boolean = false,
    /** The engine gave up. */
    val failed: Boolean = false,
    val failure: PlaybackFailure? = null,
    val reason: PlayerFailureReason? = null,
)

internal object LivePreviewPolicy {
    /** How long focus rests on a channel before it plays. */
    const val REST_MS = 300L

    /** The line for [facts]; null while it plays or is still starting. */
    fun note(facts: PreviewFacts): PreviewNote? = when {
        !facts.enabled -> PreviewNote.OFF
        facts.playing -> null
        facts.offline -> PreviewNote.OFFLINE
        facts.blocked -> PreviewNote.ONE_STREAM
        facts.noLink -> PreviewNote.NO_ANSWER
        facts.failed -> failed(facts.failure, facts.reason)
        else -> null
    }

    /** The line for a channel that failed, in the preview and in full screen alike. */
    fun failed(failure: PlaybackFailure?, reason: PlayerFailureReason?): PreviewNote = when (failure) {
        PlaybackFailure.NotSent -> PreviewNote.NOT_SENT
        PlaybackFailure.AccountInUse -> PreviewNote.ACCOUNT_BUSY
        PlaybackFailure.NoInternet -> PreviewNote.OFFLINE
        PlaybackFailure.FairPlay -> PreviewNote.PROTECTED
        PlaybackFailure.DecoderBusy, PlaybackFailure.DecoderExhausted -> PreviewNote.DECODER_BUSY
        PlaybackFailure.StreamLink -> PreviewNote.NO_ANSWER
        else -> because(reason) ?: when (failure) {
            PlaybackFailure.LostConnection, PlaybackFailure.MpvStreamNeverStarted -> PreviewNote.NO_ANSWER
            PlaybackFailure.AudioNoVideo, PlaybackFailure.MpvOpenDecode, PlaybackFailure.BothEnginesExoFirst,
            is PlaybackFailure.BothEnginesMpvFirst, is PlaybackFailure.ExoDecode, is PlaybackFailure.HardwareFallback,
            is PlaybackFailure.HardwareDisabled, is PlaybackFailure.HardwareFormat,
            -> PreviewNote.FORMAT
            else -> PreviewNote.FAILED
        }
    }

    private fun because(reason: PlayerFailureReason?): PreviewNote? = when (reason) {
        PlayerFailureReason.ONE_SESSION_PROVIDER, PlayerFailureReason.HTTP_509 -> PreviewNote.ACCOUNT_BUSY
        PlayerFailureReason.HTTP_401, PlayerFailureReason.HTTP_403 -> PreviewNote.REFUSED
        PlayerFailureReason.HTTP_404, PlayerFailureReason.HTTP_400 -> PreviewNote.NOT_FOUND
        PlayerFailureReason.NETWORK, PlayerFailureReason.SSL -> PreviewNote.NO_ANSWER
        PlayerFailureReason.UNSUPPORTED_VIDEO, PlayerFailureReason.FORMAT -> PreviewNote.FORMAT
        PlayerFailureReason.DRM -> PreviewNote.PROTECTED
        PlayerFailureReason.DECODER_BUSY, PlayerFailureReason.DECODER_TRANSIENT, PlayerFailureReason.DECODER_MEMORY -> PreviewNote.DECODER_BUSY
        else -> null
    }
}
