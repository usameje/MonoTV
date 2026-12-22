package tv.own.owntv.player

/**
 * Whether the playhead is where the next-episode card shows. With [autoPlay] it goes when the episode moves on;
 * without, nothing moves on by itself, so the card stays to the very end and waits for a press.
 */
internal fun nextCardDue(positionMs: Long, durationMs: Long, upNext: UpNext, autoPlay: Boolean): Boolean =
    durationMs > 0L && positionMs >= upNext.cardAtMs && (!autoPlay || positionMs <= upNext.advanceAtMs)
