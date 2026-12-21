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
