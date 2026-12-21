package tv.own.owntv.features.details.series

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge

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
 * The page's ⋯ options, as on the movie page: Start over for the episode Play would resume, Download all
 * episodes and Remove from history, then the metadata tools. My List, Trailer and Download season are on the
 * hero; watched is set per episode, in the episode's own menu.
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
    val first = remember { FocusRequester() }
    val inHistory by produceState(false, series.id) { value = vm.isInHistory(series) }
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val dismiss = callbacks.onDismiss
    val resumed = episodes.playNext?.takeIf { episodes.resumeAt(it) > 0L }
    val canDownload = ui.downloadsAllowed && episodes.all.isNotEmpty()
    // The first row the panel really has takes focus.
    val firstRow = if (resumed != null) 0 else if (canDownload) 1 else 2
    fun focusIf(row: Int) = if (row == firstRow) Modifier.focusRequester(first) else Modifier
    MonoSidePanelHost(title = ui.title, titleMaxLines = 2, onBack = dismiss, initialFocus = first) {
        if (resumed != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_start_over), icon = OwnTVIcon.REFRESH, modifier = focusIf(0),
                subtitle = formatSeasonEpisodeBadge(resumed.seasonNumber, resumed.episodeNumber), onClick = callbacks.onStartOver,
            )
        }
        if (canDownload) {
            Item(R.string.content_download_all_episodes, OwnTVIcon.DOWNLOADS, focusIf(1)) { dismiss(); vm.askBulkDownload(series, null) }
        }
        if (inHistory) Item(R.string.content_remove_history, OwnTVIcon.HISTORY) { vm.removeFromHistory(series.id); dismiss() }
        MonoSidePanelDivider()
        MonoSidePanelSection(
            text = stringResource(R.string.browse_more_options),
            icon = { tint -> OwnTVIcon(OwnTVIcon.LIST, tint, Modifier.size(18.dp)) },
        )
        Item(R.string.content_check_theintrodb, OwnTVIcon.SKIP_NEXT, focusIf(2)) { dismiss(); TheIntroDbCheckRequests.series(series) }
        if (ui.metadataMode.enrich) {
            Item(R.string.content_refetch_tmdb, OwnTVIcon.REFRESH) { dismiss(); toast.show(refetching); vm.refetchSeriesMeta(series) }
            Item(R.string.content_set_tmdb_name, OwnTVIcon.PENCIL) { callbacks.onSetTmdbName() }
        }
    }
}

@Composable
private fun Item(label: Int, icon: OwnTVIcon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MonoSidePanelItem(text = stringResource(label), icon = icon, onClick = onClick, modifier = modifier)
}
