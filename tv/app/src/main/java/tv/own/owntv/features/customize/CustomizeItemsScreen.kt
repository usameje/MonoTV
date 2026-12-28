package tv.own.owntv.features.customize

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import kotlinx.coroutines.launch
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.features.library.onUpKey
import tv.own.owntv.features.settings.mono.MonoActionPill
import tv.own.owntv.features.settings.page.SettingsActions
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.rememberShownAgainNote
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.mpx
import tv.own.owntv.features.settings.StageFullPage
import tv.own.owntv.features.settings.StageSettingRow
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.settings.PickerDialog
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.trapVerticalFocusExit
import tv.own.owntv.core.customize.MoveKind
import tv.own.owntv.core.customize.SpanSelector

/**
 * Category items screen — shows every item (channel/movie/series) in a category, including hidden
 * ones (marked "Hidden"), with hide/show, rename (Live only), reorder controls and span selection.
 *
 * Reached from [CategoriesPage], from the panel of a category.
 */
@Composable
fun CustomizeItemsScreen(
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val parentVm: CustomizeViewModel = koinViewModel()
    val vm: CustomizeItemsViewModel = koinViewModel()
    val shownAgain = rememberShownAgainNote()
    val selectedCategory by parentVm.selectedCategory.collectAsStateWithLifecycle()
    val section by parentVm.section.collectAsStateWithLifecycle()
    val isLive = section == MediaType.LIVE
    val catInfo by vm.catInfo.collectAsStateWithLifecycle()
    val rangeAnchorKey by vm.rangeAnchorKey.collectAsStateWithLifecycle()
    val rangeMode by vm.rangeMode.collectAsStateWithLifecycle()
    val rangeEndKey by vm.rangeEndKey.collectAsStateWithLifecycle()
    val rangeSelectedKeys by vm.rangeSelectedKeys.collectAsStateWithLifecycle()
    val visibilityFilter by vm.visibilityFilter.collectAsStateWithLifecycle()

    // Propagate the category info from the parent ViewModel into the items ViewModel.
    val ctx = parentVm.ctxForItems()
    LaunchedEffect(selectedCategory) {
        val row = selectedCategory
        if (row != null && ctx != null) {
            vm.open(
                CustomizeItemsViewModel.CatInfo(
                    categoryId = ctx.categoryId,
                    contextKey = row.key,
                    mediaType = ctx.mediaType,
                    sourceIds = ctx.sourceIds,
                )
            )
        } else {
            vm.close()
        }
    }

    if (selectedCategory == null) return

    val items = vm.items.collectAsLazyPagingItems()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var listPaneFocused by remember { mutableStateOf(false) }
    var focusedItemIndex by remember { mutableIntStateOf(0) }
    var focusedItemKey by remember { mutableStateOf<String?>(null) }
    var pendingMove by remember { mutableStateOf<Pair<String, MoveKind>?>(null) }
    var renaming by remember { mutableStateOf<CustomizeItemRow?>(null) }
    var showFilterPicker by remember { mutableStateOf(false) }
    // The item whose Hide button was clicked to close a range — opens the Show/Hide/Cancel prompt.
    var rangeEnd by remember { mutableStateOf<CustomizeItemRow?>(null) }
    // The item the "Move to…" dialog is moving; creatingCategory swaps the dialog for the
    // new-category name prompt.
    var movingItem by remember { mutableStateOf<CustomizeItemRow?>(null) }
    var creatingCategory by remember { mutableStateOf(false) }
    val backFocus = remember { FocusRequester() }
    val filterFocus = remember { FocusRequester() }
    val renameItemsFocus = remember { FocusRequester() }
    val autoCleanupFocus = remember { FocusRequester() }
    val rowFocusers = remember { mutableMapOf<String, FocusRequester>() }
    /** The item whose actions are open in the panel. */
    var acting by remember { mutableStateOf<String?>(null) }
    val anyDialogOpen = acting != null || showFilterPicker || renaming != null || rangeEnd != null || movingItem != null || creatingCategory
    // Focus the row that opened a dialog (rename / move) when it closes (a dialog close can land
    // focus on the screen's first focusable otherwise).
    var dialogReturn by tv.own.owntv.ui.components.rememberDialogFocusRestore(
        anyDialogOpen = anyDialogOpen,
    )
    // Focus the first row once the screen opens (rows arrive via paging, so wait for them).
    var firstLanding by remember { mutableStateOf(true) }

    BackHandler { if (rangeAnchorKey != null) vm.cancelRange() else onBack() }

    LaunchedEffect(items.itemCount) {
        if (firstLanding && items.itemCount > 0) {
            firstLanding = false
            kotlinx.coroutines.delay(60)
            items[0]?.let { rowFocusers[it.key] }?.let { runCatching { it.requestFocus() } }
        } else if (firstLanding && items.itemCount == 0) {
            // Empty custom categories are valid. Their screen still needs a deterministic focus
            // owner while Paging is empty (and the first row takes over later if data arrives).
            kotlinx.coroutines.delay(60)
            runCatching { backFocus.requestFocus() }
        }
    }

    RecoverItemListFocus(
        items = items,
        listState = listState,
        rowFocusers = rowFocusers,
        backFocus = backFocus,
        firstLanding = firstLanding,
        anyDialogOpen = anyDialogOpen,
        focusedItemIndex = focusedItemIndex,
        focusedItemKey = focusedItemKey,
        pendingMove = pendingMove,
        onClearFocusedKey = { focusedItemKey = null },
        onClearPendingMove = { pendingMove = null },
    )

    // Customize › the category. Its tool row above the list, the items as rows and the panel
    // with the focused item's actions and the span help.
    val about = when (section) {
        MediaType.LIVE -> stringResource(R.string.settings_customize_channels_description)
        MediaType.MOVIE -> stringResource(R.string.settings_customize_movies_description)
        else -> stringResource(R.string.settings_customize_series_description)
    }
    StageFullPage(
        parents = listOf(stringResource(R.string.settings_customize_title)),
        settingsRoot = false,
        title = selectedCategory!!.displayName,
        count = "",
        onBack = onBack,
        modifier = modifier,
        handleBack = false,
        toolbar = {
            // Bulk rename — Movies/Series only: rename the WHOLE category, optionally with the ✨ Auto
            // cleanup preset applied immediately. Live renames go per row or via span.
            if (!isLive) {
                MonoActionPill(
                    stringResource(R.string.settings_customize_rename_items),
                    onClick = { focusedItemKey = null; pendingMove = null; dialogReturn = renameItemsFocus; vm.bulkRenameAll(autocleanup = false) },
                    icon = OwnTVIcon.PENCIL, modifier = Modifier.focusRequester(renameItemsFocus),
                )
                MonoActionPill(
                    stringResource(R.string.settings_bulk_rename_auto_cleanup),
                    onClick = { focusedItemKey = null; pendingMove = null; dialogReturn = autoCleanupFocus; vm.bulkRenameAll(autocleanup = true) },
                    icon = OwnTVIcon.SPARKLE, modifier = Modifier.focusRequester(autoCleanupFocus),
                )
            }
            MonoActionPill(
                stringResource(
                    R.string.settings_customize_filter_button,
                    stringResource(
                        when (visibilityFilter) {
                            CustomizeVisibilityFilter.ALL -> R.string.settings_customize_filter_all
                            CustomizeVisibilityFilter.VISIBLE -> R.string.settings_customize_filter_visible
                            CustomizeVisibilityFilter.HIDDEN -> R.string.settings_customize_filter_hidden
                        },
                    ),
                ),
                onClick = { focusedItemKey = null; pendingMove = null; dialogReturn = filterFocus; showFilterPicker = true },
                icon = OwnTVIcon.EYE_OFF,
                modifier = Modifier.focusRequester(filterFocus).focusRequester(backFocus),
            )
        },
        list = { pos ->
            Column(pos) {
                if (rangeAnchorKey != null) {
                    StageSettingRow(
                        icon = OwnTVIcon.LAYERS,
                        title = when {
                            rangeMode == SpanSelector.Mode.HIDE -> stringResource(R.string.settings_customize_range_hide_start)
                            rangeMode == SpanSelector.Mode.RENAME -> stringResource(R.string.settings_customize_range_rename_start)
                            rangeEndKey == null -> stringResource(R.string.settings_customize_range_move_start)
                            else -> pluralStringResource(R.plurals.settings_customize_move_items_selected, rangeSelectedKeys.size, rangeSelectedKeys.size)
                        },
                        desc = null,
                        value = SettingValue.Action(stringResource(R.string.common_cancel)),
                        onClick = { vm.cancelRange() },
                        marked = true,
                    )
                    Spacer(Modifier.height(6.mpx))
                }
                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(6.mpx),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 40.mpx),
                    modifier = Modifier
                        .fillMaxSize()
                        .trapVerticalFocusExit()
                        .onFocusChanged { listPaneFocused = it.hasFocus }
                        .chNavPaging(
                            enabled = chNavEnabled,
                            upSkip = chNavUpSkip,
                            downSkip = chNavDownSkip,
                            isFocused = { listPaneFocused },
                            lastIndex = { items.itemCount - 1 },
                            currentTargetIndex = { focusedItemIndex },
                            onJumpToIndex = { idx ->
                                focusedItemIndex = idx
                                focusedItemKey = null
                                pendingMove = null
                                scope.jumpLazyListTo(listState, idx) {
                                    items[idx]?.let { rowFocusers[it.key] }?.let { runCatching { it.requestFocus() } }
                                }
                            },
                        ),
                ) {
                    items(
                        count = items.itemCount,
                        key = items.itemKey { it.key },
                        contentType = items.itemContentType(),
                    ) { index ->
                        val row = items[index]
                        if (row == null) {
                            // Not loaded: a row's height, or the whole category would fit on the screen and load.
                            Spacer(Modifier.height(56.dp))
                            return@items
                        }
                        ItemRow(
                            row = row,
                            about = about,
                            isLive = isLive,
                            isInSpan = row.key in rangeSelectedKeys || renaming?.key == row.key,
                            modifier = Modifier
                                .focusRequester(remember(row.key) { rowFocusers.getOrPut(row.key) { FocusRequester() } })
                                .then(if (index == 0) Modifier.onUpKey { runCatching { backFocus.requestFocus() } } else Modifier)
                                .onFocusChanged { if (it.isFocused) { focusedItemIndex = index; focusedItemKey = row.key } },
                        ) {
                            dialogReturn = rowFocusers[row.key]
                            when {
                                // The first one again: nothing to choose after all.
                                row.key == rangeAnchorKey && rangeMode != SpanSelector.Mode.MOVE -> vm.cancelRange()
                                rangeAnchorKey != null && rangeMode == SpanSelector.Mode.HIDE -> rangeEnd = row
                                // No active span (its first one vanished?): the single rename.
                                rangeAnchorKey != null && rangeMode == SpanSelector.Mode.RENAME -> if (vm.finishRenameRange(row) == null) renaming = row
                                else -> acting = row.key
                            }
                        }
                    }
                }
            }
        },
    )

    acting?.let { key ->
        val row = items.itemSnapshotList.items.firstOrNull { it.key == key }
        if (row == null) {
            LaunchedEffect(key) { acting = null }
        } else {
            val all = rangeAnchorKey != null
            val move = { kind: MoveKind ->
                pendingMove = key to kind
                // While several are chosen the whole block moves, not this row.
                if (all) vm.moveRange(row, kind)
                else if (kind == MoveKind.UP || kind == MoveKind.DOWN) vm.move(row, up = kind == MoveKind.UP)
                else vm.moveToEdge(row, top = kind == MoveKind.TOP)
                if (kind == MoveKind.TOP || kind == MoveKind.BOTTOM) {
                    scope.jumpLazyListTo(listState, moveFallbackIndex(kind, focusedItemIndex, items.itemCount))
                }
            }
            val actions = moveActions(move) + if (all) emptyList() else listOfNotNull(
                // Channels are renamed one by one; films and series as a whole category, from the buttons over the list.
                if (isLive) StageAction(OwnTVIcon.PENCIL, stringResource(R.string.settings_customize_rename), { renaming = row }) else null,
                StageAction(OwnTVIcon.FOLDER, stringResource(R.string.settings_customize_move_to), { pendingMove = null; movingItem = row }),
                if (catInfo?.isCustom == true) StageAction(OwnTVIcon.CLOSE, stringResource(R.string.content_remove_from_category), { pendingMove = null; vm.removeFromCategory(row) }) else null,
                StageAction(
                    OwnTVIcon.EYE_OFF, stringResource(if (row.hidden) R.string.common_show else R.string.common_hide),
                    { pendingMove = null; vm.setItemHidden(row, !row.hidden); if (row.hidden) shownAgain() },
                ),
                StageAction(OwnTVIcon.LAYERS, stringResource(R.string.settings_customize_span_move), { vm.beginMoveRange(row) }),
                if (isLive) StageAction(OwnTVIcon.LAYERS, stringResource(R.string.settings_customize_span_rename), { vm.beginRenameRange(row) }) else null,
                StageAction(OwnTVIcon.LAYERS, stringResource(R.string.settings_customize_span_hide), { vm.beginRange(row) }),
            )
            SettingsActions(if (isLive) OwnTVIcon.LIVE_TV else OwnTVIcon.MOVIES, row.displayName, null, actions) { acting = null }
        }
    }

    if (showFilterPicker) {
        PickerDialog(
            title = stringResource(R.string.settings_customize_filter_title),
            options = listOf(
                CustomizeVisibilityFilter.ALL.name to stringResource(R.string.settings_customize_filter_all),
                CustomizeVisibilityFilter.VISIBLE.name to stringResource(R.string.settings_customize_filter_visible),
                CustomizeVisibilityFilter.HIDDEN.name to stringResource(R.string.settings_customize_filter_hidden),
            ),
            selected = visibilityFilter.name,
            onSelect = { value ->
                CustomizeVisibilityFilter.entries.firstOrNull { it.name == value }
                    ?.let(vm::setVisibilityFilter)
                scope.launch { listState.scrollToItem(0) }
                showFilterPicker = false
            },
            onDismiss = { showFilterPicker = false },
        )
    }

    renaming?.let { row ->
        TextInputDialog(
            title = stringResource(R.string.content_rename_channel),
            initial = row.displayName,
            hint = stringResource(R.string.settings_customize_rename_item_hint, row.originalName),
            onConfirm = { vm.renameItem(row, it.takeIf { t -> t.isNotBlank() }); renaming = null },
            onDismiss = { renaming = null },
        )
    }

    rangeEnd?.let { row ->
        val count = vm.keysInRange(row)?.size ?: 0
        ItemsRangeHideDialog(
            count = count,
            onHide = { vm.applyRange(row, hidden = true); rangeEnd = null },
            onShow = { vm.applyRange(row, hidden = false); rangeEnd = null; shownAgain() },
            onDismiss = { vm.cancelRange(); rangeEnd = null },
        )
    }

    // Bulk rename: choice popup, rule builder, review, restore-confirm, refusal.
    // Its popups restore D-pad focus to the row that opened the flow when the whole flow closes.
    BulkRenameFlow(vm.bulk, returnFocus = dialogReturn)

    // Move to…: pick a combined category; "＋ New category…" swaps this dialog for the
    // name prompt, then the move dialog re-opens with the fresh category listed.
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    if (creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.window_new_category_line),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); creatingCategory = false },
            onDismiss = { creatingCategory = false },
        )
    } else {
        movingItem?.let { row ->
            MoveToCategoryDialog(
                moveTargets = moveTargets,
                originName = selectedCategory?.displayName ?: stringResource(R.string.settings_customize_this_category),
                onNewCategory = { creatingCategory = true },
                onMove = { targetId, keepInOrigin ->
                    vm.moveTo(row, targetId, keepInOrigin)
                    movingItem = null
                },
                onDismiss = { movingItem = null },
            )
        }
    }
}

/** Confirms a range select over ITEMS: hide or show every item in the chosen span (or cancel). */
@Composable
private fun ItemsRangeHideDialog(count: Int, onHide: () -> Unit, onShow: () -> Unit, onDismiss: () -> Unit) {
    val hideFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { hideFocus.requestFocus() } }
    BackHandler { onDismiss() }
    tv.own.owntv.ui.stage.StagePopup(
        onDismiss = onDismiss,
        icon = OwnTVIcon.EYE_OFF,
        title = stringResource(R.string.settings_customize_hide_show_items),
        body = pluralStringResource(R.plurals.settings_customize_selected_items, count, count),
        width = 864.mpx,
        buttons = {
            tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.common_show), onClick = onShow, primary = false)
            tv.own.owntv.ui.stage.StagePopupButton(stringResource(R.string.common_hide), onClick = onHide, modifier = Modifier.focusRequester(hideFocus))
        },
    )
}

/** Top, up, down and bottom: the panel stays open for the next step. */
@Composable
private fun moveActions(onMove: (MoveKind) -> Unit): List<StageAction> = listOf(
    StageAction(OwnTVIcon.PAGE_TOWARD_FIRST, stringResource(R.string.settings_customize_move_top), { onMove(MoveKind.TOP) }, repeats = true),
    StageAction(OwnTVIcon.CHEVRON_UP, stringResource(R.string.settings_row_menu_move_up), { onMove(MoveKind.UP) }, repeats = true),
    StageAction(OwnTVIcon.CHEVRON_DOWN, stringResource(R.string.settings_row_menu_move_down), { onMove(MoveKind.DOWN) }, repeats = true),
    StageAction(OwnTVIcon.PAGE_TOWARD_LAST, stringResource(R.string.settings_customize_move_bottom), { onMove(MoveKind.BOTTOM) }, repeats = true),
)

@Composable
private fun ItemRow(
    row: CustomizeItemRow,
    /** The page's explanation, for the end side. */
    about: String,
    isLive: Boolean,
    isInSpan: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val meta = listOfNotNull(
        row.hidden.takeIf { it }?.let { stringResource(R.string.settings_customize_hidden) },
        row.renamed.takeIf { it }?.let { stringResource(R.string.settings_customize_item_was, row.originalName) },
    ).joinToString(stringResource(R.string.settings_customize_metadata_separator))
    val chosen = if (isInSpan) Modifier.border(2.dp, MonoThemeTokens.colors.accent, MonoThemeTokens.shapes.large) else Modifier
    StageSettingRow(
        icon = if (isLive) OwnTVIcon.LIVE_TV else OwnTVIcon.MOVIES,
        title = row.displayName,
        desc = meta.ifBlank { null },
        value = null,
        onClick = onClick,
        help = SettingHelp(row.displayName, about),
        modifier = modifier.then(chosen),
    )
}

/** Keeps focus on the moved row (scrolling the list with it) or recovers focus when the focused row leaves the list. */
@Composable
private fun RecoverItemListFocus(
    items: androidx.paging.compose.LazyPagingItems<CustomizeItemRow>,
    listState: androidx.compose.foundation.lazy.LazyListState,
    rowFocusers: Map<String, FocusRequester>,
    backFocus: FocusRequester,
    firstLanding: Boolean,
    anyDialogOpen: Boolean,
    focusedItemIndex: Int,
    focusedItemKey: String?,
    pendingMove: Pair<String, MoveKind>?,
    onClearFocusedKey: () -> Unit,
    onClearPendingMove: () -> Unit,
) {
    val snapshot = items.itemSnapshotList
    LaunchedEffect(snapshot, anyDialogOpen) {
        if (firstLanding) return@LaunchedEffect
        val move = pendingMove
        if (anyDialogOpen) {
            if (move != null && items.itemCount > 0) {
                val loadedIdx = snapshot.items.indexOfFirst { it.key == move.first }
                if (loadedIdx >= 0) {
                    val idx = snapshot.placeholdersBefore + loadedIdx
                    if (!isIndexVisible(listState, idx)) runCatching { listState.scrollToItem(idx) }
                }
            }
            return@LaunchedEffect
        }
        val key = focusedItemKey ?: move?.first ?: return@LaunchedEffect
        val loadedIdx = snapshot.items.indexOfFirst { it.key == key }
        if (loadedIdx >= 0) {
            val idx = snapshot.placeholdersBefore + loadedIdx
            if (move?.first == key || !isIndexVisible(listState, idx)) {
                if (!isIndexVisible(listState, idx)) runCatching { listState.scrollToItem(idx) }
                requestFocusWithRetry { rowFocusers[key]?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true }
                if (move?.first == key) onClearPendingMove()
            }
            return@LaunchedEffect
        }
        if (items.itemCount == 0) {
            onClearFocusedKey()
            onClearPendingMove()
            requestFocusWithRetry { runCatching { backFocus.requestFocus() }.getOrDefault(false) }
            return@LaunchedEffect
        }
        if (move?.first == key) {
            runCatching { listState.scrollToItem(moveFallbackIndex(move.second, focusedItemIndex, items.itemCount)) }
            requestFocusWithRetry {
                rowFocusers[key]?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true ||
                    focusFirstVisible(listState, items, rowFocusers)
            }
            onClearPendingMove()
        } else {
            val fallbackIdx = focusedItemIndex.coerceAtMost(items.itemCount - 1)
            if (!isIndexVisible(listState, fallbackIdx)) runCatching { listState.scrollToItem(fallbackIdx) }
            requestFocusWithRetry {
                val idx = focusedItemIndex.coerceAtMost(items.itemCount - 1)
                idx >= 0 && items[idx]?.let { rowFocusers[it.key] }?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true
            }
        }
    }
}

private fun moveFallbackIndex(kind: MoveKind, currentIndex: Int, itemCount: Int): Int {
    val last = (itemCount - 1).coerceAtLeast(0)
    return when (kind) {
        MoveKind.TOP -> 0
        MoveKind.BOTTOM -> last
        MoveKind.UP -> (currentIndex - 1).coerceAtLeast(0)
        MoveKind.DOWN -> (currentIndex + 1).coerceAtMost(last)
    }
}

private fun isIndexVisible(listState: androidx.compose.foundation.lazy.LazyListState, index: Int): Boolean =
    listState.layoutInfo.visibleItemsInfo.any { it.index == index }

private fun focusFirstVisible(
    listState: androidx.compose.foundation.lazy.LazyListState,
    items: androidx.paging.compose.LazyPagingItems<CustomizeItemRow>,
    rowFocusers: Map<String, FocusRequester>,
): Boolean {
    for (info in listState.layoutInfo.visibleItemsInfo) {
        if (info.index in 0 until items.itemCount) {
            val requester = items[info.index]?.let { rowFocusers[it.key] }
            if (requester != null && runCatching { requester.requestFocus() }.getOrDefault(false)) return true
        }
    }
    return false
}

private suspend fun requestFocusWithRetry(focus: () -> Boolean) {
    repeat(10) {
        androidx.compose.runtime.withFrameNanos { }
        if (focus()) return
    }
}
