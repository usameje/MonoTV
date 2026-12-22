package tv.own.owntv.ui.components.mono.player

import androidx.media3.common.Player

/** [MonoPlayback] over a Media3 [Player]: the trailer's engine. */
class Media3Playback(private val player: Player) : MonoPlayback {
    override fun positionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    override fun durationMs(): Long = player.duration.takeIf { it > 0L } ?: 0L

    override fun bufferedMs(): Long = player.bufferedPosition.coerceAtLeast(0L)

    /** By what was asked (play when ready), not by what shows: while it buffers a toggle still pauses. */
    override fun togglePlay() {
        if (player.playWhenReady) player.pause() else player.play()
    }

    override fun play() = player.play()

    override fun pause() = player.pause()

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
}
