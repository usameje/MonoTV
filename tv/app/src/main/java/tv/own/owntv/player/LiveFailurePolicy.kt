package tv.own.owntv.player

import androidx.annotation.StringRes
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.settings.PlayerDpadUpDownAction
import tv.own.owntv.core.settings.PlayerRemoteOptions
import tv.own.owntv.features.live.mono.PreviewNote

/** What a live channel's failure message can be pressed for. */
internal enum class FailureButton { NONE, RETRY, RECORDING }

/** What D-pad Up/Down does in the live player while its controls are hidden, a failure message up or not. */
internal enum class UpDownAction { NEXT, PREVIOUS, HISTORY, CONTROLS, NOTHING, PASS }

/** What Left/Right does while a failure message is up. */
internal enum class SideAction { CHANNEL_LIST, HISTORY, BUTTONS, NOTHING }

/** The rules of the message a live channel that does not play shows in full screen. */
internal object LiveFailurePolicy {
    /** What is wrong, as one short headline. */
    @StringRes
    fun headline(note: PreviewNote): Int = when (note) {
        PreviewNote.OFFLINE -> R.string.live_preview_offline
        PreviewNote.FORMAT, PreviewNote.PROTECTED -> R.string.live_failure_title_tv
        else -> R.string.live_failure_title
    }

    /** The line under it: the reason and what to do; the recording's own while one holds the only stream. */
    @StringRes
    fun line(note: PreviewNote, recordingConflict: Boolean): Int = if (recordingConflict) R.string.player_recording_conflict else when (note) {
        PreviewNote.NOT_SENT -> R.string.live_failure_not_sent
        PreviewNote.NOT_FOUND -> R.string.live_failure_not_found
        PreviewNote.NO_ANSWER -> R.string.live_failure_no_answer
        PreviewNote.REFUSED -> R.string.live_failure_refused
        PreviewNote.OFFLINE -> R.string.live_failure_connection
        PreviewNote.ACCOUNT_BUSY, PreviewNote.ONE_STREAM -> R.string.live_failure_account
        PreviewNote.FORMAT -> R.string.live_failure_format
        PreviewNote.PROTECTED -> R.string.live_failure_protected
        PreviewNote.DECODER_BUSY -> R.string.live_failure_decoder
        // OFF is about the preview only and never gets here.
        PreviewNote.FAILED, PreviewNote.OFF -> R.string.live_failure_failed
    }

    /** Retry only where another try can end differently. FAILED is one: a channel that ran out of time ends there. */
    fun button(note: PreviewNote, recordingConflict: Boolean): FailureButton = when {
        recordingConflict -> FailureButton.RECORDING
        note == PreviewNote.OFFLINE || note == PreviewNote.NO_ANSWER || note == PreviewNote.ACCOUNT_BUSY ||
            note == PreviewNote.DECODER_BUSY || note == PreviewNote.FAILED -> FailureButton.RETRY
        else -> FailureButton.NONE
    }

    fun upDown(up: Boolean, options: PlayerRemoteOptions, canZap: Boolean, hasHistory: Boolean): UpDownAction =
        when (options.dpadUpDown) {
            PlayerDpadUpDownAction.ZAP -> when {
                !canZap -> UpDownAction.PASS
                zapDirection(up, options) > 0 -> UpDownAction.NEXT
                else -> UpDownAction.PREVIOUS
            }
            PlayerDpadUpDownAction.CONTROLS_AND_HISTORY -> if (up && hasHistory) UpDownAction.HISTORY else UpDownAction.CONTROLS
            PlayerDpadUpDownAction.DISABLED -> UpDownAction.NOTHING
        }

    /** The lists, as with the controls hidden; between the two buttons of a recording conflict instead. */
    fun side(direction: HorizontalDirection, button: FailureButton, hasChannelList: Boolean, hasHistory: Boolean): SideAction = when {
        button == FailureButton.RECORDING -> SideAction.BUTTONS
        direction == HorizontalDirection.START && hasChannelList -> SideAction.CHANNEL_LIST
        direction == HorizontalDirection.END && hasHistory -> SideAction.HISTORY
        else -> SideAction.NOTHING
    }

    /** The keys that change channel, for the hint; empty when none does. */
    fun zapKeys(options: PlayerRemoteOptions, canZap: Boolean): List<String> = when {
        !canZap -> emptyList()
        options.dpadUpDown == PlayerDpadUpDownAction.ZAP -> ARROW_KEYS + CHANNEL_KEYS
        else -> CHANNEL_KEYS
    }

    private val ARROW_KEYS = listOf("▲", "▼")
    private val CHANNEL_KEYS = listOf("CH+", "CH−")
}
