package tv.own.owntv.features.series

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.player.enginePinKey

/**
 * Where the open series stands: the season its page shows and the episode last played, which take focus when
 * the player closes. The player moves on by itself (auto-next, the HUD's previous / next, the first episode of
 * the next season), so every one of those moves is reported here too.
 */
internal class SeriesPlaybackCursor {
    private val _season = MutableStateFlow(1)
    val season: StateFlow<Int> = _season.asStateFlow()

    private val _lastPlayed = MutableStateFlow<Long?>(null)
    val lastPlayed: StateFlow<Long?> = _lastPlayed.asStateFlow()

    /** Another show was opened: nothing played in it yet, as far as this visit knows. */
    fun reset() {
        _season.value = 1
        _lastPlayed.value = null
    }

    /** The show's saved state arrived: it opens on [next]'s season; [lastPlayed] is its latest saved episode. */
    fun opened(next: EpisodeEntity?, lastPlayed: Long?) {
        if (next != null) _season.value = next.seasonNumber
        _lastPlayed.value = lastPlayed
    }

    fun showSeason(season: Int) { _season.value = season }

    /**
     * The player is on [episode] now. When it plays for a show other than the one open ([openSeriesId]), the
     * open page keeps its place.
     */
    fun playing(episode: EpisodeEntity, openSeriesId: Long?) {
        if (openSeriesId != null && openSeriesId != episode.seriesId) return
        _season.value = episode.seasonNumber
        _lastPlayed.value = episode.id
    }
}

/**
 * The episode to play next: the last watched one while unfinished, the one after it once finished (across
 * seasons, Specials last), the first when nothing was watched, or null once the whole show is finished.
 */
internal fun nextUpEpisode(episodes: List<EpisodeEntity>, lastWatched: Long?, lastFinished: Boolean): EpisodeEntity? {
    val ordered = episodes.sortedWith(EpisodeOrder.episodes)
    if (lastWatched == null) return ordered.firstOrNull()
    val at = ordered.indexOfFirst { it.id == lastWatched }
    return if (lastFinished && at >= 0) ordered.getOrNull(at + 1) else ordered.getOrNull(at)
}

/** The first episode of the season watched after [finished]'s, or null when the show ends there. */
internal fun nextSeasonOpener(episodes: List<EpisodeEntity>, finished: EpisodeEntity): EpisodeEntity? {
    val season = EpisodeOrder.seasonAfter(episodes.map { it.seasonNumber }, finished.seasonNumber) ?: return null
    return episodes.filter { it.seasonNumber == season }.minByOrNull { it.episodeNumber }
}

/**
 * The episode the player has just finished: matched by its stable content key, so a Stalker URL minted
 * per play still matches its stored row. Rows with no `remoteId` have no such key and fall back to the
 * stream URL, as before.
 */
internal fun finishedEpisode(
    episodes: List<EpisodeEntity>,
    sourceId: Long,
    currentContentKey: String?,
    currentUrl: String?,
): EpisodeEntity? = episodes.firstOrNull { episode ->
    val key = enginePinKey(sourceId, "EPISODE", episode.remoteId)
    if (key != null) key == currentContentKey
    else currentUrl != null && episode.streamUrl == currentUrl
}

/**
 * The least position worth saving for an episode, the one Continue watching needs. Leaving a few seconds into
 * an auto-played episode saves nothing, so the finished one stays the latest and every list offers this one
 * next; a position under it would make Continue watching drop the show.
 */
internal const val MIN_SAVED_EPISODE_MS = 10_000L

/** One episode to set as watched, [at] the time its row gets. */
internal data class WatchedMark(val episodeId: Long, val at: Long)

/** Rows of "Mark watched up to here" written in one transaction. */
internal const val WATCHED_BATCH = 100

/**
 * [target] and every episode before it, across seasons, in watching order. The Specials come after the last
 * season, so they are never "earlier" than a regular episode; for a Special only the Specials before it count,
 * not the whole show.
 */
internal fun episodesUpTo(episodes: List<EpisodeEntity>, target: EpisodeEntity): List<EpisodeEntity> = episodes
    .filter {
        if (target.seasonNumber == 0) it.seasonNumber == 0 && it.episodeNumber <= target.episodeNumber
        else it.seasonNumber != 0 && EpisodeOrder.episodes.compare(it, target) <= 0
    }
    .sortedWith(EpisodeOrder.episodes)

/**
 * What "Mark watched up to here" writes: the episodes up to [target] not in [completed]. Their times rise in
 * watching order and end [now] at [target], so the episode after it is the next one; a target already watched
 * is written again for that. When the show's latest row ([lastWatched], at [lastWatchedAt]) is a later episode,
 * the user is further on: the times then end before it, and it keeps its place.
 */
internal fun watchedUpTo(
    episodes: List<EpisodeEntity>,
    target: EpisodeEntity,
    completed: Set<Long>,
    lastWatched: EpisodeEntity?,
    lastWatchedAt: Long,
    now: Long,
): List<WatchedMark> {
    val furtherOn = lastWatched != null && EpisodeOrder.episodes.compare(lastWatched, target) > 0
    val marked = episodesUpTo(episodes, target).filter { it.id !in completed || (it.id == target.id && !furtherOn) }
    val end = if (furtherOn) lastWatchedAt - 1 else now
    return marked.mapIndexed { i, episode -> WatchedMark(episode.id, end - (marked.lastIndex - i)) }
}
