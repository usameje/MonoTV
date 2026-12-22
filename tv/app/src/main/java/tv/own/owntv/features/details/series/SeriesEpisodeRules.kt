package tv.own.owntv.features.details.series

import tv.own.owntv.core.database.entity.EpisodeEntity

/** The seasons as the picker lists them, Specials always last. */
internal fun seasonsInOrder(episodes: List<EpisodeEntity>, descending: Boolean): List<Int> =
    episodes.map { it.seasonNumber }.distinct()
        .let { if (descending) it.sortedDescending() else it.sorted() }
        .sortedBy { it == 0 }

/** [season]'s episodes in the strip's order, without the [hidden] ones (the watched ones while they are hidden). */
internal fun stripEpisodes(episodes: List<EpisodeEntity>, season: Int, descending: Boolean, hidden: Set<Long>): List<EpisodeEntity> {
    val shown = episodes.filter { it.seasonNumber == season && it.id !in hidden }
    return if (descending) shown.sortedByDescending { it.episodeNumber } else shown.sortedBy { it.episodeNumber }
}

/**
 * The episode of the shown season to play next: the show's own next-up when it is here, else the season's
 * first unwatched one in watching order, else its first. Whatever the strip's order is.
 */
internal fun seasonNextUp(strip: List<EpisodeEntity>, nextUpId: Long?, completed: Set<Long>): EpisodeEntity? {
    strip.firstOrNull { it.id == nextUpId }?.let { return it }
    return strip.filter { it.id !in completed }.minByOrNull { it.episodeNumber } ?: strip.minByOrNull { it.episodeNumber }
}

/**
 * Where focus goes when [lost] leaves the strip (hidden as watched): the first episode after it in the strip as
 * it was ([before]) that is still in it ([now]), else the last one before it, else null (an empty strip).
 */
internal fun episodeAfterLost(before: List<Long>, lost: Long, now: List<Long>): Long? {
    val at = before.indexOf(lost)
    if (at < 0) return now.firstOrNull()
    val left = now.toSet()
    return before.drop(at + 1).firstOrNull { it in left } ?: before.take(at).lastOrNull { it in left }
}
