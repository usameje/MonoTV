package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.shared.components.RatingFilterOption


/**
 * The Series Hold-OK options menu and its auxiliary dialogs — the same actions the old
 * single-level screen offered.
 */
@Composable
internal fun MonoSeriesOptionsHost(
    vm: SeriesViewModel,
    series: SeriesEntity,
    index: Int,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
    favoriteIds: Set<Long>,
    selectedSeriesMeta: SeriesViewModel.SeriesMeta?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    posterUrl: String?,
    toast: tv.own.owntv.ui.components.InAppToastState,
    onOpenDetails: (Int) -> Unit,
    onPlayTrailer: (String, String) -> Unit,
    onMoveToCategory: (String?, String?) -> Unit,
    onSetTmdbName: () -> Unit,
    onDismiss: () -> Unit,
) {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    val cache = selectedSeriesMeta?.takeIf { it.seriesId == series.id }?.cache
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, series.id) { value = vm.isInHistory(series) }
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites

    val actions = buildList {
        add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let { onDismiss(); onPlayTrailer(series.name, it) }
        })
        add(MenuAction("favourite", stringResource(if (series.id in favoriteIds) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(series); onDismiss()
        })
        add(MenuAction("download", stringResource(R.string.content_download_all_episodes), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            vm.askBulkDownload(series, null); onDismiss()
        })
        add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(series.id); onDismiss()
        })
        if (canMove) {
            add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
                onDismiss(); vm.enterMoveMode(series, selectedKey)
            })
            add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = VodGroupOrganise) {
                val originKey = when (val k = selectedKey) {
                    is LiveKey.Folder -> vm.folderKey(k.id)
                    is LiveKey.Custom -> k.id
                    LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                    else -> null
                }
                val originName = railItems.firstOrNull { it.key == selectedKey }?.title
                onDismiss(); onMoveToCategory(originKey, originName)
            })
        }
        add(MenuAction("hide", stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF, group = VodGroupOrganise) {
            vm.hideSeries(series); onDismiss()
        })
        add(MenuAction("tmdb_details", stringResource(R.string.content_series_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            onDismiss(); onOpenDetails(index)
        })
        if (metadataMode.enrich) {
            add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchSeriesMeta(series)
            })
            add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onDismiss(); onSetTmdbName()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.series(series)
        })
    }

    MonoVodOptionsMenu(
        title = series.name,
        subtitle = series.year?.toString(),
        posterUrl = posterUrl,
        menu = ContentMenu.SERIES,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
        ),
        onDismiss = onDismiss,
    )
}

@Composable
internal fun MonoSeriesAuxiliaryOverlays(
    vm: SeriesViewModel,
    lockVm: CategoryLockViewModel,
    toast: tv.own.owntv.ui.components.InAppToastState,
    moveItem: SeriesEntity?,
    moveOriginKey: String?,
    moveOriginName: String?,
    creatingCategory: Boolean,
    setTmdbNameSeries: SeriesEntity?,
    trailerTarget: Pair<String, String>?,
    moveState: SeriesViewModel.SeriesMoveState?,
    categoryMoveState: tv.own.owntv.core.customize.CategoryMove?,
    contextCategory: LiveRailItem?,
    onCreatingCategory: (Boolean) -> Unit,
    onClearMoveItem: () -> Unit,
    onClearTmdbName: () -> Unit,
    onClearTrailer: () -> Unit,
    onCloseContextCategory: () -> Unit,
) {
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    val researchingMsg = stringResource(R.string.content_researching_tmdb)

    if (creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); onCreatingCategory(false) },
            onDismiss = { onCreatingCategory(false) },
        )
    } else if (moveItem != null && moveOriginKey != null) {
        MoveToCategoryDialog(
            moveTargets = moveTargets.filterNot { it.id == moveOriginKey },
            originName = moveOriginName ?: stringResource(R.string.settings_customize_this_category),
            onNewCategory = { onCreatingCategory(true) },
            onMove = { targetId, keepInOrigin ->
                vm.moveToCategory(CustomizeKeys.series(moveItem), moveItem.id, moveOriginKey, targetId, keepInOrigin)
                onClearMoveItem()
            },
            onDismiss = onClearMoveItem,
        )
    }

    setTmdbNameSeries?.let { s ->
        var prefill by remember(s.id) { mutableStateOf<SeriesViewModel.TmdbNamePrefill?>(null) }
        LaunchedEffect(s.id) { prefill = vm.seriesTmdbNamePrefill(s) }
        prefill?.let { p ->
            SetTmdbNameDialog(
                initialTitle = p.title,
                initialYear = p.year,
                hasOverride = p.hasOverride,
                onSave = { title, year -> onClearTmdbName(); vm.setSeriesTmdbName(s, title, year); toast.show(researchingMsg) },
                onClear = { onClearTmdbName(); vm.clearSeriesTmdbName(s); toast.show(researchingMsg) },
                onDismiss = onClearTmdbName,
            )
        }
    }

    trailerTarget?.let { (title, key) ->
        TrailerPlayerScreen(videoKey = key, title = title, onExit = onClearTrailer)
    }

    moveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_series),
            itemNames = ms.items.map { it.name },
            activeIndex = ms.activeIndex,
            onMove = vm::move,
            onCommit = vm::commitMove,
            onCancel = vm::cancelMove,
        )
    }

    categoryMoveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = ms.items,
            activeIndex = ms.activeIndex,
            onMove = vm::moveCategory,
            onCommit = vm::commitCategoryMove,
            onCancel = vm::cancelCategoryMove,
        )
    }

    contextCategory?.takeIf { categoryMoveState == null }?.let { item ->
        RailCategoryMenu(
            item = item,
            name = item.displayLabel(R.string.content_category_all_series),
            restorePlan = vm::categoryRestorePlan,
            onHide = vm::hideCategory,
            onMove = vm::enterCategoryMoveMode,
            onRestore = vm::restoreCategory,
            onToggleLock = { lockVm.toggleLock(MediaType.SERIES, it) },
            onSealedAction = { key, action -> lockVm.open(MediaType.SERIES, key, action) },
            onClose = onCloseContextCategory,
        )
    }

    CategoryLockPrompts(
        MediaType.SERIES,
        onAction = { key, action -> action.run(key, vm::hideCategory, vm::enterCategoryMoveMode, vm::restoreCategory) },
    ) { _, _ -> }
}
