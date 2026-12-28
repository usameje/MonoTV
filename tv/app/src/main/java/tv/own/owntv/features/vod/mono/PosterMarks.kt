package tv.own.owntv.features.vod.mono

import tv.own.owntv.core.database.dao.SeriesProgressRow
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.player.WatchedRule

/** How far a title is watched: what its poster's bar shows (`WatchedProgress`). */
internal data class PosterMark(val finished: Boolean, val progress: Float?)

/** The marks of all films started so far, by film id. */
internal fun filmMarks(rows: List<PlaybackProgressEntity>): Map<Long, PosterMark> =
    rows.filter { it.durationMs > 0 }.associate { it.itemId to markOf(it.positionMs, it.durationMs) }

/**
 * The marks of all shows started so far, by show id: finished with its last episode, else how far the episode
 * watched last is. A show between two episodes has none.
 */
internal fun showMarks(latest: List<SeriesProgressRow>, finished: Collection<Long>): Map<Long, PosterMark> =
    latest.filter { it.durationMs > 0 }
        .associate { it.seriesId to markOf(it.positionMs, it.durationMs) }
        .filterValues { !it.finished } + finished.associateWith { PosterMark(finished = true, progress = null) }

/** Finished from 90% on, as everywhere in the app. */
private fun markOf(positionMs: Long, durationMs: Long): PosterMark {
    val finished = WatchedRule.isWatched(positionMs, durationMs)
    return PosterMark(finished, if (finished) null else positionMs.toFloat() / durationMs)
}

/** The title on a card and in its menu: the user's own name exactly as typed, else the cleaned one. */
internal fun MovieEntity.cardTitle(): String =
    ownName ?: TitleNormalizer.cleanTitle(canonicalTitle, name).ifBlank { name }

internal fun SeriesEntity.cardTitle(): String =
    ownName ?: TitleNormalizer.cleanTitle(canonicalTitle, name).ifBlank { name }
