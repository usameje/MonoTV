package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel

internal class PlayingFavorite(val toggle: (() -> Unit)?, val active: Boolean)

/**
 * Favorite toggle for whatever is playing: the live channel, the movie, or the series (episodes
 * favorite their parent series). Picked by the section that armed the stream. Shared because
 * the audio capsule in the top bar carries the same control as the fullscreen HUD.
 */
@Composable
internal fun playingFavorite(
    zapSource: MainSection?,
    liveVm: LiveViewModel,
    movieVm: MovieViewModel,
    seriesVm: SeriesViewModel,
): PlayingFavorite {
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val liveFavoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val playingMovie by movieVm.playingMovie.collectAsStateWithLifecycle()
    val movieFavoriteIds by movieVm.favoriteIds.collectAsStateWithLifecycle()
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val seriesFavoriteIds by seriesVm.favoriteIds.collectAsStateWithLifecycle()
    val toggle: (() -> Unit)? = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { ch -> { liveVm.toggleFavorite(ch) } }
        MainSection.MOVIES -> playingMovie?.let { m -> { movieVm.toggleFavorite(m) } }
        MainSection.SERIES -> playingSeries?.let { s -> { seriesVm.toggleFavorite(s) } }
        else -> null
    }
    val active = when (zapSource) {
        MainSection.LIVE_TV -> previewChannel?.let { liveFavoriteIds.contains(it.id) } ?: false
        MainSection.MOVIES -> playingMovie?.let { movieFavoriteIds.contains(it.id) } ?: false
        MainSection.SERIES -> playingSeries?.let { seriesFavoriteIds.contains(it.id) } ?: false
        else -> false
    }
    return PlayingFavorite(toggle, active)
}
