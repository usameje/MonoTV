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
    /** What to do about [note], in one short line. */
    @StringRes
    fun advice(note: PreviewNote): Int = when (note) {
        PreviewNote.NOT_SENT, PreviewNote.NOT_FOUND -> R.string.live_failure_later
        PreviewNote.OFFLINE -> R.string.live_failure_connection
        PreviewNote.ACCOUNT_BUSY, PreviewNote.ONE_STREAM -> R.string.live_failure_other_device
        PreviewNote.REFUSED -> R.string.live_failure_ask_provider
        PreviewNote.FORMAT, PreviewNote.PROTECTED, PreviewNote.OFF -> R.string.live_failure_another_channel
        PreviewNote.NO_ANSWER, PreviewNote.DECODER_BUSY, PreviewNote.FAILED -> R.string.live_failure_moment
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

    /** The keys that change channel, for the hint; null when none does. */
    @StringRes
    fun keysHint(options: PlayerRemoteOptions, canZap: Boolean): Int? = when {
        !canZap -> null
        options.dpadUpDown == PlayerDpadUpDownAction.ZAP -> R.string.live_failure_keys
        else -> R.string.live_failure_keys_ch
    }
}
