package tv.own.owntv.core.player

/** From here on a film or episode is finished, everywhere in both apps. */
object WatchedRule {
    const val PERCENT = 90

    fun isWatched(positionMs: Long, durationMs: Long): Boolean =
        durationMs > 0 && positionMs >= durationMs * PERCENT / 100
}
