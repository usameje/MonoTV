package tv.own.owntv.ui.components.mono.player

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One press of Left / Right moves the picture this far. */
internal const val SEEK_STEP_MS = 10_000L

/** While a key is held, the target moves at most once per this long, whatever the remote's repeat rate. */
internal const val SEEK_REPEAT_INTERVAL_MS = 200L

/** A pending target with no key up after this long is played anyway (a lost key up). */
internal const val SEEK_IDLE_COMMIT_MS = 800L

/** The playback never seeks closer than this to the end ([androidx.media3.common.Player.STATE_ENDED] closes the trailer). */
private const val SEEK_END_GUARD_MS = 1_000L

/**
 * How far one step moves for a key held [repeatCount] repeats (the platform's key repeat count; 0 is
 * the press itself): 10 s, then faster the longer it is held, 20 s, 30 s and 60 s.
 */
internal fun seekStepMs(repeatCount: Int): Long = when {
    repeatCount < 10 -> SEEK_STEP_MS
    repeatCount < 25 -> 20_000L
    repeatCount < 45 -> 30_000L
    else -> 60_000L
}

/**
 * Left / Right seeking, for any engine: a press moves a pending [targetMs] (shown at once), and the
 * engine seeks to it once, on key up (or after [SEEK_IDLE_COMMIT_MS] without one), so a held key never
 * floods a stream with seeks. [forward] is the physical key (Right), never the layout direction: the
 * timeline runs left to right in every language. Nothing moves while the length is unknown.
 */
@Stable
internal class SeekScrubber {
    var targetMs by mutableStateOf<Long?>(null)
        private set
    private var lastStepAt = Long.MIN_VALUE

    /** One key down (or repeat); returns the new target, or null when this repeat is skipped or seeking is impossible. */
    fun press(forward: Boolean, repeatCount: Int, nowMs: Long, positionMs: Long, durationMs: Long): Long? {
        if (durationMs <= 0L) return null
        if (repeatCount > 0 && nowMs - lastStepAt < SEEK_REPEAT_INTERVAL_MS) return null
        lastStepAt = nowMs
        val base = targetMs ?: positionMs
        val step = seekStepMs(repeatCount)
        val target = (if (forward) base + step else base - step)
            .coerceIn(0L, (durationMs - SEEK_END_GUARD_MS).coerceAtLeast(0L))
        targetMs = target
        return target
    }

    /** The target to seek to now (key up, or idle), clearing it; null when nothing is pending. */
    fun commit(): Long? {
        val t = targetMs
        targetMs = null
        lastStepAt = Long.MIN_VALUE
        return t
    }
}

/** What one press of Back does in the player: one step at a time, never two. */
internal sealed interface PlayerBackStep {
    /** A setting's own panel (Subtitle style → Size) returns to the style list, its row focused. */
    data object ToStyleList : PlayerBackStep
    /** A nested panel returns to the panel it was opened from, its row focused. */
    data class ToPanel(val panel: PlayerPanel) : PlayerBackStep
    /** A picker closes; its button takes the focus. */
    data object ClosePanel : PlayerBackStep
    data object HideControls : PlayerBackStep
    data object Exit : PlayerBackStep
}

/**
 * The player's Back order: open side panel → close it (a nested one returns to its parent: a style
 * setting's panel to the style list, the style list to Subtitles), controls shown → hide them,
 * controls hidden → leave the player.
 */
internal fun playerBackStep(panel: PlayerPanel?, styleSettingOpen: Boolean, controlsVisible: Boolean): PlayerBackStep = when {
    panel == PlayerPanel.SUBTITLE_STYLE && styleSettingOpen -> PlayerBackStep.ToStyleList
    panel == PlayerPanel.SUBTITLE_STYLE -> PlayerBackStep.ToPanel(PlayerPanel.SUBTITLES)
    panel != null -> PlayerBackStep.ClosePanel
    controlsVisible -> PlayerBackStep.HideControls
    else -> PlayerBackStep.Exit
}

/**
 * The controls' shown state and open picker, held by the screen so its window's Back ([back]) can ask
 * them: Back reaches the player only through that one path (a side panel, its own window, handles its own).
 */
@Stable
class MonoPlayerHud {
    var visible by mutableStateOf(true)
        internal set
    internal var panel by mutableStateOf<PlayerPanel?>(null)

    /** Back with no panel open: hide the controls, or [exit] when they are already hidden. */
    fun back(exit: () -> Unit) {
        when (playerBackStep(panel, styleSettingOpen = false, controlsVisible = visible)) {
            PlayerBackStep.HideControls -> visible = false
            PlayerBackStep.Exit -> exit()
            else -> Unit
        }
    }
}
