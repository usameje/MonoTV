package tv.own.owntv.features.details.series

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.details.shared.DetailsMenuRow
import tv.own.owntv.features.details.shared.DetailsOptionsPanel
import tv.own.owntv.features.details.shared.detailsMenuPages
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.PanelRow
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelSection

/** The season picker: every season with how many episodes it has; picking one goes to its next-up episode. */
@Composable
internal fun SeasonPanel(episodes: SeriesEpisodesUi, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    val current = remember { FocusRequester() }
    val counts = remember(episodes.all) { episodes.all.groupingBy { it.seasonNumber }.eachCount() }
    MonoSidePanelHost(title = stringResource(R.string.details_select_season), onBack = onDismiss, initialFocus = current) {
        episodes.seasons.forEach { season ->
            MonoSidePanelItem(
                text = seasonLabel(season),
                onClick = { onPick(season) },
                modifier = if (season == episodes.season) Modifier.focusRequester(current) else Modifier,
                count = counts[season],
                checked = season == episodes.season,
            )
        }
    }
}

/** Sort: the order of the episodes and (with more than one) of the seasons, kept per series, and Hide watched. */
@Composable
internal fun SeriesSortPanel(
    episodes: SeriesEpisodesUi,
    onPick: (SeriesViewModel.SeriesOrder) -> Unit,
    onToggleHideWatched: () -> Unit,
    onDismiss: () -> Unit,
) {
    val current = remember { FocusRequester() }
    val order = episodes.order
    MonoSidePanelHost(title = stringResource(R.string.content_episode_order), onBack = onDismiss, initialFocus = current) {
        OrderSection(R.string.content_episodes, order.episodesDescending, current) { onPick(order.copy(episodesDescending = it)) }
        if (episodes.manySeasons) {
            OrderSection(R.string.content_seasons, order.seasonsDescending, null) { onPick(order.copy(seasonsDescending = it)) }
        }
        MonoSidePanelDivider()
        MonoSidePanelItem(
            text = stringResource(R.string.content_hide_watched_episodes),
            onClick = onToggleHideWatched,
            icon = OwnTVIcon.EYE_OFF,
            checked = episodes.hideWatched,
        )
    }
}

@Composable
private fun ColumnScope.OrderSection(title: Int, descending: Boolean, current: FocusRequester?, onPick: (Boolean) -> Unit) {
    MonoSidePanelSection(text = stringResource(title))
    listOf(false to R.string.content_oldest_first, true to R.string.content_newest_first).forEach { (newestFirst, label) ->
        val checked = newestFirst == descending
        MonoSidePanelItem(
            text = stringResource(label),
            onClick = { onPick(newestFirst) },
            modifier = if (checked && current != null) Modifier.focusRequester(current) else Modifier,
            checked = checked,
        )
    }
}

/** What the ⋯ panel asks the page to do. */
internal class SeriesOptionsCallbacks(val onStartOver: () -> Unit, val onSetTmdbName: () -> Unit, val onDismiss: () -> Unit)

/**
 * The page's ⋯ options, as on the movie page: Start over is for the episode Play would resume. My List, Trailer and
 * Download season are on the hero; watched is set per episode, in the episode's own menu.
 */
@Composable
internal fun SeriesOptionsPanel(
    series: SeriesEntity,
    ui: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    vm: SeriesViewModel,
    toast: InAppToastState,
    callbacks: SeriesOptionsCallbacks,
) {
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val dismiss = callbacks.onDismiss
    DetailsOptionsPanel(
        title = ui.title,
        pages = seriesMenuPages(ui, episodes),
        startOver = episodes.resumed?.code,
        onRow = { row ->
            when (row) {
                DetailsMenuRow.START_OVER -> callbacks.onStartOver()
                DetailsMenuRow.DOWNLOAD_ALL -> { dismiss(); vm.askBulkDownload(series, null) }
                DetailsMenuRow.REFETCH -> { dismiss(); toast.show(refetching); vm.refetchSeriesMeta(series) }
                DetailsMenuRow.SET_NAME -> callbacks.onSetTmdbName()
                DetailsMenuRow.WATCHED, DetailsMenuRow.FIX_INFO -> Unit
            }
        },
        onDismiss = dismiss,
    )
}

/** The episode Play would go on with. */
private val SeriesEpisodesUi.resumed: EpisodeEntity? get() = playNext?.takeIf { resumeAt(it) > 0L }

internal fun seriesMenuPages(ui: SeriesDetailsUi, episodes: SeriesEpisodesUi): PanelPages<PanelRow<DetailsMenuRow>> = detailsMenuPages(
    film = false,
    resumable = episodes.resumed != null,
    downloadAll = ui.downloadsAllowed && episodes.all.isNotEmpty(),
    enrich = ui.metadataMode.enrich,
)
