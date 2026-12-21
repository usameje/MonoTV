package tv.own.owntv.features.details.series

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.details.EPISODE_STILL_LIST_SIZE
import tv.own.owntv.features.details.EpisodeDeleteSubtitlesOverlay
import tv.own.owntv.features.details.EpisodeOptionsPopup
import tv.own.owntv.features.details.SeriesTmdbOverrideDialog
import tv.own.owntv.features.details.buildEpisodeReadingDetails
import tv.own.owntv.features.details.cleanEpisodeTitle
import tv.own.owntv.features.details.episodeStillUrl
import tv.own.owntv.features.details.shared.DetailsOverlay
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.components.MediaDetailsScreen
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoTrailerScreen

/** The page's open overlay in its own window: the ⋯, season and sort panels, the trailer and the episode menu. */
@Composable
internal fun SeriesOverlayHost(
    series: SeriesEntity,
    vm: SeriesViewModel,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    toast: InAppToastState,
    play: (EpisodeEntity, Long) -> Unit,
    openPlayer: (EpisodeEntity) -> Unit,
) {
    val close = { page.overlay = DetailsOverlay.NONE }
    // A pick closes its panel and hands focus to the strip, on the shown season's next-up episode.
    fun pickedIn(shown: List<EpisodeEntity>) {
        strip.last = null
        page.returnFocus = if (shown.isEmpty()) strip.sort else strip.card
        close()
    }
    when (page.overlay) {
        DetailsOverlay.OPTIONS -> SeriesOptionsPanel(
            series, ui, episodes, vm, toast,
            SeriesOptionsCallbacks(
                onStartOver = { page.returnFocus = null; close(); episodes.playNext?.let { play(it, 0L) } },
                onSetTmdbName = { page.overlay = DetailsOverlay.TMDB_NAME },
                onDismiss = close,
            ),
        )
        DetailsOverlay.TMDB_NAME -> SeriesTmdbOverrideDialog(series, vm, toast, onDismiss = close)
        DetailsOverlay.SEASONS -> SeasonPanel(
            episodes,
            onPick = { season ->
                vm.selectSeason(season)
                val hidden = if (episodes.hideWatched) episodes.completed else emptySet()
                pickedIn(stripEpisodes(episodes.all, season, episodes.order.episodesDescending, hidden))
            },
            onDismiss = close,
        )
        DetailsOverlay.SORT -> SeriesSortPanel(
            episodes,
            onPick = { vm.setSeriesOrder(it.seasonsDescending, it.episodesDescending); pickedIn(episodes.strip) },
            onToggleHideWatched = { vm.setHideWatched(!episodes.hideWatched) },
            onDismiss = close,
        )
        // The keys it opened with: a background refresh of old keys must not restart a playing trailer.
        DetailsOverlay.TRAILER -> remember { ui.trailerKey }?.let { key ->
            val cantPlay = stringResource(R.string.player_trailer_blocked_title)
            MonoTrailerScreen(videoKey = key, title = ui.title, onFailed = { toast.show(cantPlay, kind = ToastKind.ERROR); close() }, onExit = close)
        } ?: LaunchedEffect(Unit) { close() }
        DetailsOverlay.EPISODE, DetailsOverlay.EPISODE_DETAILS, DetailsOverlay.DELETE_SUBS ->
            episodes.all.firstOrNull { it.id == strip.focused }?.let { EpisodeOverlays(it, series, vm, ui, episodes, page, toast, openPlayer) }
                ?: LaunchedEffect(Unit) { close() }
        DetailsOverlay.MORE, DetailsOverlay.NONE -> Unit
    }
}

/** Today's hold-OK episode menu with the two windows it opens; stage 3 redesigns it. */
@Composable
private fun EpisodeOverlays(
    episode: EpisodeEntity,
    series: SeriesEntity,
    vm: SeriesViewModel,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    toast: InAppToastState,
    openPlayer: (EpisodeEntity) -> Unit,
) {
    var subs by remember(episode.id) { mutableStateOf<List<LinkedSubtitle>>(emptyList()) }
    LaunchedEffect(episode.id) { subs = runCatching { vm.downloadedSubtitles(episode) }.getOrDefault(emptyList()) }
    val tmdbWins = ui.metadataMode.tmdbWins
    val meta = episodes.metaOf(episode)
    val close = { page.overlay = DetailsOverlay.NONE }
    when (page.overlay) {
        DetailsOverlay.EPISODE_DETAILS -> MediaDetailsScreen(buildEpisodeReadingDetails(episode, series, meta, tmdbWins), onExit = close)
        DetailsOverlay.DELETE_SUBS -> EpisodeDeleteSubtitlesOverlay(
            series = series, ep = episode, subs = subs, metadataMode = ui.metadataMode, seasonMeta = episodes.meta, vm = vm,
            onSubsChanged = { subs = it },
            onClose = { closeMenu -> page.overlay = if (closeMenu) DetailsOverlay.NONE else DetailsOverlay.EPISODE },
        )
        else -> EpisodeOptionsPopup(
            series = series, seriesTitle = ui.title, ep = episode,
            epTitle = cleanEpisodeTitle(episode, series, meta, tmdbWins, stringResource(R.string.player_episode_number, episode.episodeNumber)),
            stillUrl = episodeStillUrl(episode, meta, series, EPISODE_STILL_LIST_SIZE),
            cacheForEp = meta, watched = episode.id in episodes.completed,
            alreadyDownloaded = episodes.downloads[episode.id] != null, subs = subs,
            metadataMode = ui.metadataMode, vm = vm, toast = toast, onDismiss = close,
            // The menu starts the episode itself; the page only opens the player.
            onPlayFullscreen = { page.returnFocus = null; openPlayer(it) },
            onDetails = { page.overlay = DetailsOverlay.EPISODE_DETAILS },
            onDeleteSubs = { page.overlay = DetailsOverlay.DELETE_SUBS },
        )
    }
}
