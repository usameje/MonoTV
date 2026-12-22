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
import tv.own.owntv.features.details.shared.DetailsOverlay
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoTrailerScreen
import tv.own.owntv.features.details.shared.TmdbNamePanel
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.details.shared.DeleteSubtitlesPanel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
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
        DetailsOverlay.TMDB_NAME -> SeriesTmdbNamePanel(series, vm, toast, onDismiss = close)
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
        DetailsOverlay.EPISODE, DetailsOverlay.WATCHED_UP_TO, DetailsOverlay.DELETE_SUBS ->
            episodes.all.firstOrNull { it.id == strip.focused }?.let { EpisodeOverlays(it, series, vm, ui, episodes, page, toast, openPlayer) }
                ?: LaunchedEffect(Unit) { close() }
        // Drawn on the page itself (DetailsLayers).
        DetailsOverlay.MORE, DetailsOverlay.EPISODE_DETAILS, DetailsOverlay.NONE -> Unit
    }
}

@Composable
private fun SeriesTmdbNamePanel(series: SeriesEntity, vm: SeriesViewModel, toast: InAppToastState, onDismiss: () -> Unit) {
    val researching = stringResource(R.string.content_researching_tmdb)
    TmdbNamePanel(
        load = { vm.seriesTmdbNamePrefill(series).let { TmdbName(it.title, it.year, it.hasOverride) } },
        onSave = { title, year -> onDismiss(); vm.setSeriesTmdbName(series, title, year); toast.show(researching) },
        onClear = { onDismiss(); vm.clearSeriesTmdbName(series); toast.show(researching) },
        onDismiss = onDismiss,
    )
}

/** The Hold-OK panel of one episode and the two panels its rows open; Back from those returns to their row. */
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
    var focusOn by remember(episode.id) { mutableStateOf(EpisodePanelRow.FIRST) }
    val close = { page.overlay = DetailsOverlay.NONE }
    val backToPanel = { page.overlay = DetailsOverlay.EPISODE }
    when (page.overlay) {
        DetailsOverlay.WATCHED_UP_TO -> WatchedUpToPanel(
            count = episodes.unwatchedUpTo(episode), episode = episode, title = episodeTitle(series, ui, episodes, episode),
            onConfirm = { close(); vm.markEpisodesWatched(episodes.marksUpTo(episode)) },
            onDismiss = backToPanel,
        )
        DetailsOverlay.DELETE_SUBS -> DeleteSubtitlesPanel(
            subs,
            onDelete = { deleted ->
                vm.deleteSubtitle(deleted.cacheId)
                subs = subs.filterNot { it.cacheId == deleted.cacheId }
                if (subs.isEmpty()) close()
            },
            onBack = backToPanel,
        )
        else -> EpisodePanel(
            series, ui, episodes, episode, hasSubtitles = subs.isNotEmpty(), focusOn = focusOn,
            actions = episodePanelActions(episode, series, vm, episodes, page, toast, openPlayer) { focusOn = it },
        )
    }
}

@Composable
private fun episodePanelActions(
    episode: EpisodeEntity,
    series: SeriesEntity,
    vm: SeriesViewModel,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    toast: InAppToastState,
    openPlayer: (EpisodeEntity) -> Unit,
    onOpenedFrom: (EpisodePanelRow) -> Unit,
): EpisodePanelActions {
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val close = { page.overlay = DetailsOverlay.NONE }
    return EpisodePanelActions(
        onPlayFromStart = { page.returnFocus = null; close(); vm.playEpisode(episode, 0L) { openPlayer(episode) } },
        onToggleWatched = {
            close()
            if (episode.id in episodes.completed) vm.markEpisodeUnwatched(episode) else vm.markEpisodeWatched(episode)
        },
        onWatchedUpTo = { onOpenedFrom(EpisodePanelRow.WATCHED_UP_TO); page.overlay = DetailsOverlay.WATCHED_UP_TO },
        onDownload = { close(); if (episodes.downloads[episode.id] != null) toast.show(alreadyDownloaded) else vm.downloadEpisode(episode) },
        onDetails = { page.overlay = DetailsOverlay.EPISODE_DETAILS },
        onExternal = { close(); vm.playEpisodeExternal(episode) },
        onRefetch = { close(); toast.show(refetching); vm.refetchEpisodeMeta(series, episode) },
        onCheckIntros = { close(); TheIntroDbCheckRequests.series(series, episode) },
        onDeleteSubtitles = { onOpenedFrom(EpisodePanelRow.DELETE_SUBTITLES); page.overlay = DetailsOverlay.DELETE_SUBS },
        onDismiss = close,
    )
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
