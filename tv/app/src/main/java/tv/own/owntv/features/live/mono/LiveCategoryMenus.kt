package tv.own.owntv.features.live.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.SealedCategoryAction
import tv.own.owntv.core.customize.categoryRestoreSummary
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.shell.components.CategoryContextMenu
import tv.own.owntv.features.vod.mono.canBeManaged
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

/** What holding OK on a category opens: its menu, the list to move it in, and the PIN a closed one asks for. */
@Composable
internal fun LiveCategoryMenus(
    liveVm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    sortMode: SettingsRepository.SortMode,
    onPinClosed: (opened: Boolean) -> Unit,
    onHidden: () -> Unit,
) {
    val move by liveVm.categoryMoveState.collectAsStateWithLifecycle()
    SideEffect { overlay.categoryListShown = move != null }
    // The menu stays until the move list is loaded, and is gone in the frame that opens.
    LaunchedEffect(move != null) {
        if (move == null) return@LaunchedEffect
        overlay.categoryMenuFor = null
        overlay.optionsFor = null
    }
    val hide = { key: LiveKey -> liveVm.hideCategory(key); onHidden() }
    overlay.categoryMenuFor?.takeIf { move == null }?.let { LiveCategoryMenu(it, liveVm, lockVm, overlay, sortMode, hide) }
    move?.let { shown ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = shown.items,
            activeIndex = shown.activeIndex,
            icon = OwnTVIcon.FOLDER,
            onMove = liveVm::moveCategory,
            onCommit = liveVm::commitCategoryMove,
            onCancel = liveVm::cancelCategoryMove,
            reach = shown::groupOf,
        )
    }
    CategoryLockPrompts(
        MediaType.LIVE,
        nameOf = { key -> liveVm.railItems.value.firstOrNull { it.key == key }?.label?.let(::monoCategoryText) },
        onAction = { key, action -> action.run(key, hide, liveVm::enterCategoryMoveMode, liveVm::restoreCategory) },
    ) { key, opened ->
        if (key == liveVm.selectedKey.value) onPinClosed(opened)
    }
}

@Composable
private fun LiveCategoryMenu(
    item: LiveRailItem,
    liveVm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    sortMode: SettingsRepository.SortMode,
    onHide: (LiveKey) -> Unit,
) {
    val label = monoCategoryLabel(item)
    val close = { overlay.categoryMenuFor = null }
    val guarded = { action: SealedCategoryAction, run: (LiveKey) -> Unit ->
        action.guarded(item.sealed, askPin = { lockVm.open(MediaType.LIVE, item.key, it) }) { run(item.key) }
        close()
    }
    val restores = restoreLines(liveVm, item)
    CategoryContextMenu(
        categoryName = label.name.westernDigits(),
        badge = label.detail,
        canHide = item.canBeManaged,
        canMove = item.canBeManaged && !overlay.categoryMenuOnHome,
        onHide = { guarded(SealedCategoryAction.HIDE, onHide) },
        // The PIN panel takes the menu's place; without one the menu waits for the list.
        onMove = { if (item.sealed) guarded(SealedCategoryAction.MOVE, liveVm::enterCategoryMoveMode) else liveVm.enterCategoryMoveMode(item.key) },
        onDismiss = close,
        resetLabel = if (restores.isEmpty()) null else {
            stringResource(if (item.key is LiveKey.Custom) R.string.content_category_restore_custom else R.string.content_category_restore_playlist)
        },
        resetLines = restores,
        onReset = { guarded(SealedCategoryAction.RESTORE, liveVm::restoreCategory) },
        // A built-in list is in the menu for its order alone.
        locked = item.locked.takeIf { item.canBeManaged },
        onToggleLock = { lockVm.toggleLock(MediaType.LIVE, item.key); close() },
        favourite = item.favourite.takeIf { item.canBeManaged && !item.sealed },
        onToggleFavourite = { liveVm.setCategoryFavourite(item.key, !item.favourite); close() },
        sortValue = stringResource(
            if (sortMode == SettingsRepository.SortMode.ALPHA) R.string.content_epg_sort_alpha else R.string.content_epg_sort_provider,
        ),
        onSort = { close(); overlay.sortPickerOpen = true },
    )
}

/** What restoring the category would undo, once that is known; empty when there is nothing to restore. */
@Composable
private fun restoreLines(liveVm: LiveViewModel, item: LiveRailItem): List<String> {
    val resources = LocalResources.current
    val lines by produceState(emptyList<String>(), item.key) {
        if (item.canBeManaged) value = categoryRestoreSummary(liveVm.categoryRestorePlan(item.key), resources)
    }
    return lines
}
