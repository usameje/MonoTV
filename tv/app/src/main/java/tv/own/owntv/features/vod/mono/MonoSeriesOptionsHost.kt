package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu

@Composable
internal fun MonoSeriesOptionsHost(vm: SeriesViewModel, series: SeriesEntity, callbacks: MonoMenuCallbacks) {
    val meta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    val cache = meta?.takeIf { it.seriesId == series.id }?.cache
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, series.id) { value = vm.isInHistory(series) }
    val favourite = series.id in favoriteIds

    val actions = seriesWatchActions(vm, series, callbacks, trailerKey) +
        seriesLibraryActions(vm, series, callbacks, favourite) +
        seriesOrganiseActions(vm, series, callbacks, selectedKey, railItems) +
        seriesDetailActions(vm, series, callbacks, metadataMode)

    MonoVodOptionsMenu(
        title = series.name,
        subtitle = series.year?.toString(),
        posterUrl = series.posterUrl?.takeIf { it.isNotBlank() } ?: cachedPosters[series.id],
        menu = ContentMenu.SERIES,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
        ),
        onDismiss = callbacks.dismiss,
    )
}

@Composable
private fun seriesWatchActions(
    vm: SeriesViewModel,
    series: SeriesEntity,
    callbacks: MonoMenuCallbacks,
    trailerKey: String?,
): List<MenuAction> = buildList {
    add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
        trailerKey?.let { callbacks.dismiss(); callbacks.playTrailer(series.name, it) }
    })
}

@Composable
private fun seriesLibraryActions(
    vm: SeriesViewModel,
    series: SeriesEntity,
    callbacks: MonoMenuCallbacks,
    favourite: Boolean,
): List<MenuAction> = buildList {
    add(MenuAction("favourite", stringResource(if (favourite) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
        vm.toggleFavorite(series); callbacks.dismiss()
    })
    add(MenuAction("download", stringResource(R.string.content_download_all_episodes), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
        vm.askBulkDownload(series, null); callbacks.dismiss()
    })
    add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
        vm.removeFromHistory(series.id); callbacks.dismiss()
    })
}

@Composable
private fun seriesOrganiseActions(
    vm: SeriesViewModel,
    series: SeriesEntity,
    callbacks: MonoMenuCallbacks,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
): List<MenuAction> = buildList {
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites
    if (canMove) {
        add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
            callbacks.dismiss(); vm.enterMoveMode(series, selectedKey)
        })
        add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = VodGroupOrganise) {
            val originKey = when (val k = selectedKey) {
                is LiveKey.Folder -> vm.folderKey(k.id)
                is LiveKey.Custom -> k.id
                LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                else -> null
            }
            val originName = railItems.firstOrNull { it.key == selectedKey }?.title
            callbacks.dismiss(); callbacks.moveToCategory(originKey, originName)
        })
    }
    add(MenuAction("hide", stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF, group = VodGroupOrganise) {
        vm.hideSeries(series); callbacks.dismiss()
    })
}

@Composable
private fun seriesDetailActions(
    vm: SeriesViewModel,
    series: SeriesEntity,
    callbacks: MonoMenuCallbacks,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
): List<MenuAction> = buildList {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    add(MenuAction("tmdb_details", stringResource(R.string.content_series_details), OwnTVIcon.INFO, group = VodGroupDetails) {
        callbacks.dismiss(); callbacks.openDetails()
    })
    if (metadataMode.enrich) {
        add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
            callbacks.dismiss(); callbacks.toast.show(refetchingMsg); vm.refetchSeriesMeta(series)
        })
        add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
            callbacks.dismiss(); callbacks.setTmdbName()
        })
    }
    add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
        callbacks.dismiss(); TheIntroDbCheckRequests.series(series)
    })
}
