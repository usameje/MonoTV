package tv.own.owntv.ui.components.mono.player

import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type

/** The remote keys the player acts on itself; any other key keeps its usual meaning (focus, OK, Back). */
internal enum class PlayerKey { LEFT, RIGHT, REWIND, FAST_FORWARD, PLAY_PAUSE, PLAY, PAUSE, OK }

/** Physical keys only: Left and Rewind are back, Right and Fast-forward forward, in every language. */
internal fun playerKeyOf(key: Key): PlayerKey? = when (key) {
    Key.DirectionLeft -> PlayerKey.LEFT
    Key.DirectionRight -> PlayerKey.RIGHT
    Key.MediaRewind -> PlayerKey.REWIND
    Key.MediaFastForward -> PlayerKey.FAST_FORWARD
    Key.MediaPlayPause -> PlayerKey.PLAY_PAUSE
    Key.MediaPlay -> PlayerKey.PLAY
    Key.MediaPause -> PlayerKey.PAUSE
    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> PlayerKey.OK
    else -> null
}

/** Where the remote is when a key comes: which decides what Left / Right do. */
internal enum class PlayerKeyArea { CONTROLS_HIDDEN, SEEK_BAR, BUTTON_ROW, SIDE_PANEL }

/** What a key press does. */
internal sealed interface PlayerKeyAction {
    /** Move the seek target; [revealSeekBar] shows the controls with the seek bar focused (they were hidden). */
    data class Seek(val forward: Boolean, val revealSeekBar: Boolean) : PlayerKeyAction
    data object TogglePlay : PlayerKeyAction
    data object Play : PlayerKeyAction
    data object Pause : PlayerKeyAction
    /** Not the player's: focus moves along the row or the panel's list as usual. */
    data object Pass : PlayerKeyAction
}

private val SEEK_KEYS = setOf(PlayerKey.LEFT, PlayerKey.RIGHT, PlayerKey.REWIND, PlayerKey.FAST_FORWARD)

/**
 * The player's key map. Rewind / Fast-forward seek wherever the focus is (focus and an open panel stay);
 * Left / Right seek only with the controls hidden or on the seek bar, and elsewhere move the focus.
 * Play/Pause, Play and Pause work everywhere without moving the focus. OK toggles play / pause on the
 * seek bar (the focus stays there); elsewhere it is not the player's (it presses the focused button or
 * row, or, with the controls hidden, only shows them).
 */
internal fun playerKeyAction(key: PlayerKey, area: PlayerKeyArea): PlayerKeyAction {
    val hidden = area == PlayerKeyArea.CONTROLS_HIDDEN
    return when (key) {
        PlayerKey.REWIND -> PlayerKeyAction.Seek(forward = false, revealSeekBar = hidden)
        PlayerKey.FAST_FORWARD -> PlayerKeyAction.Seek(forward = true, revealSeekBar = hidden)
        PlayerKey.LEFT, PlayerKey.RIGHT ->
            if (hidden || area == PlayerKeyArea.SEEK_BAR) {
                PlayerKeyAction.Seek(forward = key == PlayerKey.RIGHT, revealSeekBar = hidden)
            } else {
                PlayerKeyAction.Pass
            }
        PlayerKey.PLAY_PAUSE -> PlayerKeyAction.TogglePlay
        PlayerKey.OK -> if (area == PlayerKeyArea.SEEK_BAR) PlayerKeyAction.TogglePlay else PlayerKeyAction.Pass
        PlayerKey.PLAY -> PlayerKeyAction.Play
        PlayerKey.PAUSE -> PlayerKeyAction.Pause
    }
}

/**
 * Runs [playerKeyAction] against [playback], every seek through the one [scrubber] (same steps, speed-up,
 * target label, one real seek on release). The first seek key held wins: while it is down, any other seek
 * key, and OK, its press and its release, is swallowed and does nothing. A held toggle acts once. Every key it acts on is consumed on both
 * down and up, so neither the platform's media session nor a view handles it a second time.
 */
internal class PlayerKeyHandler(private val scrubber: SeekScrubber) {
    private var held: PlayerKey? = null
    private val swallowed = mutableSetOf<PlayerKey>()
    /** Keys whose down this handler acted on, so their up is consumed too. */
    private val acted = mutableSetOf<PlayerKey>()

    /** One key event; true when consumed. [reveal] shows the controls, moving the focus to the seek bar only when asked. */
    fun onKey(
        key: PlayerKey,
        down: Boolean,
        repeatCount: Int,
        nowMs: Long,
        area: PlayerKeyArea,
        playback: MonoPlayback,
        reveal: (focusSeekBar: Boolean) -> Unit,
    ): Boolean = if (down) onDown(key, repeatCount, nowMs, area, playback, reveal) else onUp(key, playback)

    private fun onDown(
        key: PlayerKey,
        repeatCount: Int,
        nowMs: Long,
        area: PlayerKeyArea,
        playback: MonoPlayback,
        reveal: (Boolean) -> Unit,
    ): Boolean {
        val owner = held
        if (owner != null && owner != key && (key in SEEK_KEYS || key == PlayerKey.OK)) {
            swallowed += key
            return true
        }
        val action = playerKeyAction(key, area)
        if (action == PlayerKeyAction.Pass) return false
        acted += key
        when (action) {
            is PlayerKeyAction.Seek -> {
                held = key
                scrubber.press(action.forward, repeatCount, nowMs, playback.positionMs(), playback.durationMs())
                reveal(action.revealSeekBar)
            }
            PlayerKeyAction.TogglePlay -> { if (repeatCount == 0) playback.togglePlay(); reveal(false) }
            PlayerKeyAction.Play -> { playback.play(); reveal(false) }
            PlayerKeyAction.Pause -> { playback.pause(); reveal(false) }
            PlayerKeyAction.Pass -> Unit
        }
        return true
    }

    private fun onUp(key: PlayerKey, playback: MonoPlayback): Boolean {
        if (swallowed.remove(key)) return true
        if (key == held) {
            held = null
            scrubber.commit()?.let(playback::seekTo)
        }
        return acted.remove(key)
    }

    /** The idle fallback played the target (a lost key up): no key counts as held any more. */
    fun released() {
        held = null
    }
}

/** [PlayerKeyHandler.onKey] for a Compose key event; false for keys the player does not own. */
internal fun PlayerKeyHandler.onKeyEvent(
    e: KeyEvent,
    area: PlayerKeyArea,
    playback: MonoPlayback,
    reveal: (focusSeekBar: Boolean) -> Unit,
): Boolean {
    val key = playerKeyOf(e.key) ?: return false
    val down = when (e.type) {
        KeyEventType.KeyDown -> true
        KeyEventType.KeyUp -> false
        else -> return false
    }
    return onKey(key, down, e.nativeKeyEvent.repeatCount, e.nativeKeyEvent.eventTime, area, playback, reveal)
}
