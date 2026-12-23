package tv.own.owntv.player

import android.os.Handler
import androidx.media3.exoplayer.ExoPlayer

/**
 * Tells whether a player still reacts. ExoPlayer does its work on a thread of its own, and that thread can hang
 * inside a hardware decoder; from outside the player then looks as if it were loading. Each [ask] sends a
 * message through that thread; when none came back for [stuckAfterMs], [onStuck] hears it, once for a player.
 * Main thread only.
 */
internal class PlayerPulse(
    private val handler: Handler,
    private val nowMs: () -> Long,
    private val log: (String) -> Unit,
    private val onStuck: (ExoPlayer) -> Unit,
) {
    var stuckAfterMs = STUCK_AFTER_MS

    private var player: ExoPlayer? = null

    /** When the oldest question still open was asked; 0 when all are answered. */
    private var openSinceMs = 0L
    private var asked = 0L
    private var answered = 0L
    private val check = Runnable { look() }

    /** [what] was just asked of [p]; [report] puts its answer in the log. */
    fun ask(p: ExoPlayer, what: String, report: Boolean = false) {
        if (player !== p) forget()
        player = p
        val number = ++asked
        val at = nowMs()
        if (openSinceMs == 0L) {
            openSinceMs = at
            handler.postDelayed(check, stuckAfterMs)
        }
        runCatching {
            p.createMessage { _, _ -> handler.post { answer(p, number, at, what, report) } }.send()
        }
    }

    private fun answer(p: ExoPlayer, number: Long, at: Long, what: String, report: Boolean) {
        if (player !== p) return
        if (report) log("player: reacted to $what ms=${nowMs() - at}")
        answered = maxOf(answered, number)
        // An answer to an earlier question proves life as well: the time counts from here for the rest.
        handler.removeCallbacks(check)
        openSinceMs = if (answered >= asked) 0L else nowMs()
        if (openSinceMs != 0L) handler.postDelayed(check, stuckAfterMs)
    }

    /** How long [p] has owed an answer; 0 when it owes none. */
    fun silentMs(p: ExoPlayer?): Long = if (p == null || p !== player || openSinceMs == 0L) 0L else nowMs() - openSinceMs

    /** The player is gone; nothing it still answers counts. */
    fun forget() {
        handler.removeCallbacks(check)
        player = null
        openSinceMs = 0L
        answered = asked
    }

    private fun look() {
        val p = player ?: return
        if (openSinceMs == 0L) return
        val silent = nowMs() - openSinceMs
        if (silent < stuckAfterMs) { handler.postDelayed(check, stuckAfterMs - silent); return }
        log("player: no reaction for ${silent}ms")
        forget()
        onStuck(p)
    }

    companion object {
        const val STUCK_AFTER_MS = 2_000L
    }
}
