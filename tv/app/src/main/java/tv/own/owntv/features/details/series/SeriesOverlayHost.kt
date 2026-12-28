package tv.own.owntv.features.details.series

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.details.shared.DetailsOverlay
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.details.shared.EpisodeMenuRow
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoTrailerScreen
import tv.own.owntv.features.details.shared.TmdbNameWindow
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.series.WatchedMark
import tv.own.owntv.features.series.watchedUpTo

/** The page's open overlay in its own window: the ⋯, season and sort panels, the trailer and an episode's panel. */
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
        DetailsOverlay.TMDB_NAME -> SeriesTmdbNameWindow(series, vm, toast, onDismiss = close)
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
        DetailsOverlay.EPISODE, DetailsOverlay.WATCHED_UP_TO ->
            episodes.all.firstOrNull { it.id == strip.focused }?.let { EpisodeOverlays(it, series, vm, ui, episodes, page, toast, openPlayer) }
                ?: LaunchedEffect(Unit) { close() }
        // Drawn on the page itself (DetailsLayers).
        DetailsOverlay.MORE, DetailsOverlay.EPISODE_DETAILS, DetailsOverlay.NONE -> Unit
    }
}

@Composable
private fun SeriesTmdbNameWindow(series: SeriesEntity, vm: SeriesViewModel, toast: InAppToastState, onDismiss: () -> Unit) {
    val researching = stringResource(R.string.content_researching_tmdb)
    TmdbNameWindow(
        load = { vm.seriesTmdbNamePrefill(series).let { TmdbName(it.title, it.year, it.hasOverride) } },
        onSave = { title, year -> onDismiss(); vm.setSeriesTmdbName(series, title, year); toast.show(researching) },
        onClear = { onDismiss(); vm.clearSeriesTmdbName(series); toast.show(researching) },
        onDismiss = onDismiss,
    )
}

/** The Hold-OK panel of one episode and the question "Watched up to here" asks; Back from it returns to its row. */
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
    var focusOn by remember(episode.id) { mutableStateOf<EpisodeMenuRow?>(null) }
    val close = { page.overlay = DetailsOverlay.NONE }
    val backToPanel = { page.overlay = DetailsOverlay.EPISODE }
    when (page.overlay) {
        DetailsOverlay.WATCHED_UP_TO -> WatchedUpToQuestion(
            count = episodes.unwatchedUpTo(episode), episode = episode, title = episodeTitle(series, ui, episodes, episode),
            onConfirm = { close(); vm.markEpisodesWatched(episodes.marksUpTo(episode)) },
            onDismiss = backToPanel,
        )
        else -> EpisodePanel(
            series, ui, episodes, episode, focusOn,
            onRow = episodeRowClicks(episode, vm, episodes, page, toast, openPlayer) { focusOn = it },
            onDismiss = close,
        )
    }
}

@Composable
private fun episodeRowClicks(
    episode: EpisodeEntity,
    vm: SeriesViewModel,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    toast: InAppToastState,
    openPlayer: (EpisodeEntity) -> Unit,
    onOpenedFrom: (EpisodeMenuRow) -> Unit,
): (EpisodeMenuRow) -> Unit {
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)
    val close = { page.overlay = DetailsOverlay.NONE }
    return { row ->
        when (row) {
            EpisodeMenuRow.FROM_START -> { page.returnFocus = null; close(); vm.playEpisode(episode, 0L) { openPlayer(episode) } }
            EpisodeMenuRow.WATCHED -> {
                close()
                if (episode.id in episodes.completed) vm.markEpisodeUnwatched(episode) else vm.markEpisodeWatched(episode)
            }
            EpisodeMenuRow.WATCHED_UP_TO -> { onOpenedFrom(row); page.overlay = DetailsOverlay.WATCHED_UP_TO }
            EpisodeMenuRow.DETAILS -> page.overlay = DetailsOverlay.EPISODE_DETAILS
            EpisodeMenuRow.DOWNLOAD -> {
                close()
                if (episodes.downloads[episode.id] != null) toast.show(alreadyDownloaded) else vm.downloadEpisode(episode)
            }
        }
    }
}

/** The rows "Mark watched up to here" writes for [episode], from the state on screen. */
private fun SeriesEpisodesUi.marksUpTo(episode: EpisodeEntity): List<WatchedMark> {
    val latest = progress.values.maxByOrNull { it.updatedAt }
    return watchedUpTo(
        all, episode, completed,
        lastWatched = latest?.let { row -> all.firstOrNull { it.id == row.itemId } },
        lastWatchedAt = latest?.updatedAt ?: 0L,
        now = System.currentTimeMillis(),
    )
}
