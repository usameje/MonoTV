package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.series.SeriesViewModel

@Composable
internal fun MonoSeriesOptionsHost(vm: SeriesViewModel, series: SeriesEntity, callbacks: MonoMenuCallbacks) {
    val meta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val cache = meta?.takeIf { it.seriesId == series.id }?.cache
    VodOptionsPanel(
        ui = VodOptionsUi(
            title = series.cardTitle(),
            film = false,
            favourite = series.id in favoriteIds,
            watched = false,
            trailerKey = if (metadataMode.enrich) cache?.trailerKey else null,
            enrich = metadataMode.enrich,
            list = selectedKey,
        ),
        railItems = railItems,
        calls = VodOptionsCalls(
            onFavorite = { vm.toggleFavorite(series) },
            onWatched = {},
            onDownload = { vm.askBulkDownload(series, null) },
            onRemoveHistory = { vm.removeFromHistory(series.id) },
            onChangePlace = { vm.enterMoveMode(series, selectedKey) },
            onRefetch = { vm.refetchSeriesMeta(series) },
            onHide = { vm.hideSeries(series) },
            folderKey = vm::folderKey,
        ),
        callbacks = callbacks,
    )
}
