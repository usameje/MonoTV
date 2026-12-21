package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.home.mono.VideoContentKey
import tv.own.owntv.core.home.mono.VideoResolutionRules
import tv.own.owntv.core.home.mono.VideoResolutionStore

/**
 * A film's quality rank for its badge ([tv.own.owntv.ui.shared.details.DetailsFactsResolver]): the real size
 * stored for it (measured, else the panel's `get_vod_info`) over the rank read from its title. Read from the
 * store's one in-memory map, so a card or header costs no request and updates when a size arrives.
 */
@Composable
internal fun rememberMovieQualityRank(movie: MovieEntity): Int {
    val stored by koinInject<VideoResolutionStore>().all.collectAsStateWithLifecycle()
    val row = VideoContentKey.movie(movie.sourceId, movie.remoteId)?.let { stored[it.text] }
    return VideoResolutionRules.qualityRank(movie.qualityRank, row)
}
