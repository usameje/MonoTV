package tv.own.owntv.ui.components.mono.player

import androidx.media3.common.Player

/** [MonoPlayback] over a Media3 [Player]: the trailer's engine. */
class Media3Playback(private val player: Player) : MonoPlayback {
    override fun positionMs(): Long = player.currentPosition.coerceAtLeast(0L)

    override fun durationMs(): Long = player.duration.takeIf { it > 0L } ?: 0L

    override fun bufferedMs(): Long = player.bufferedPosition.coerceAtLeast(0L)

    override fun togglePlay() {
        if (player.isPlaying) player.pause() else player.play()
    }

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)
}
