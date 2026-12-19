package tv.own.owntv.features.live

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.live.hasFixedOrder
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryEmptyState
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.categorylock.ListPinFocus
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.epg.ProgrammeDayPage
import tv.own.owntv.features.epg.ProgrammeDetailDialog
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.gridFocusTarget
import tv.own.owntv.ui.components.onDpadLeft
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.format.rememberBestDateFormatter
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.components.mono.MonoInlineSearchField
import tv.own.owntv.ui.components.mono.MonoKeyHints
import tv.own.owntv.ui.components.mono.MonoToolPill
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark

internal class LiveOverlayState {
    var renaming by mutableStateOf<ChannelEntity?>(null)
    var matchingEpg by mutableStateOf<ChannelEntity?>(null)
    var offsettingEpg by mutableStateOf<ChannelEntity?>(null)
    var catchupChannel by mutableStateOf<ChannelEntity?>(null)
    var schedulingChannel by mutableStateOf<ChannelEntity?>(null)
    var catchupDetail by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var contextChannel by mutableStateOf<ChannelEntity?>(null)
    var contextCategory by mutableStateOf<LiveRailItem?>(null)
    var contextCategoryKey by mutableStateOf<LiveKey?>(null)
    var railFocusRow by mutableStateOf<Int?>(null)
    var moveItem by mutableStateOf<ChannelEntity?>(null)
    var moveOriginKey by mutableStateOf<String?>(null)
    var moveOriginName by mutableStateOf<String?>(null)
    var creatingCategory by mutableStateOf(false)
    var contextChannelId by mutableStateOf<Long?>(null)
    var enteringMoveMode by mutableStateOf(false)
    var programmeDetails by mutableStateOf<ChannelEntity?>(null)
    var programmeDay by mutableIntStateOf(0)
}

internal suspend fun revealListRow(listState: LazyListState, idx: Int) {
    val info = listState.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == idx }
    val fullyVisible = row != null && row.offset >= info.viewportStartOffset && row.offset + row.size <= info.viewportEndOffset
    if (!fullyVisible) runCatching { listState.scrollToItem(idx) }
}

internal suspend fun stepListRow(listState: LazyListState, i: Int, rowFocus: (Int) -> FocusRequester) {
    val info = listState.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == i }
    val step = ((info.visibleItemsInfo.firstOrNull()?.size ?: 0) + info.mainAxisItemSpacing).toFloat()
    val delta = when {
        row == null -> if (i > (info.visibleItemsInfo.lastOrNull()?.index ?: 0)) step else -step
        row.offset - step < info.viewportStartOffset -> row.offset - step - info.viewportStartOffset
        row.offset + row.size + step > info.viewportEndOffset -> row.offset + row.size + step - info.viewportEndOffset
        else -> 0f
    }
    if (delta != 0f) runCatching { listState.scrollBy(delta) }
    if (listState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { listState.scrollToItem(i) }
    withFrameNanos { }
    runCatching { rowFocus(i).requestFocus() }
}

@Composable
internal fun LiveFocusRestoreEffects(
    overlay: LiveOverlayState,
    moveState: Any?,
    categoryMoveState: Any?,
    railItems: List<LiveRailItem>,
    railFocus: FocusRequester,
    restoreToContextRow: suspend () -> Unit,
) {
    LaunchedEffect(moveState) { if (moveState != null) overlay.enteringMoveMode = false }
    var contextMenuOpen by remember { mutableStateOf(false) }
    LaunchedEffect(overlay.contextChannel) {
        if (overlay.contextChannel != null) { contextMenuOpen = true; return@LaunchedEffect }
        if (!contextMenuOpen) return@LaunchedEffect
        contextMenuOpen = false
        val hasFollowUp = overlay.renaming != null || overlay.matchingEpg != null || overlay.offsettingEpg != null ||
            overlay.catchupChannel != null || overlay.schedulingChannel != null || overlay.enteringMoveMode ||
            overlay.moveItem != null || overlay.creatingCategory
        if (!hasFollowUp) restoreToContextRow()
    }
    RestoreOnCloseEffect(overlay.moveItem != null || overlay.creatingCategory, restoreToContextRow)
    RestoreOnCloseEffect(overlay.renaming != null, repeatCount = 5, restore = restoreToContextRow)
    RestoreOnCloseEffect(overlay.catchupChannel != null || overlay.catchupDetail != null, restoreToContextRow)
    RestoreOnCloseEffect(overlay.schedulingChannel != null, restoreToContextRow)
    RestoreOnCloseEffect(moveState != null, restoreToContextRow)
    RestoreOnCloseEffect(overlay.matchingEpg != null, repeatCount = 5, restore = restoreToContextRow)
    RestoreOnCloseEffect(overlay.offsettingEpg != null, restoreToContextRow)

    var contextCatWasOpen by remember { mutableStateOf(false) }
    var catMoveWasOpen by remember { mutableStateOf(false) }
    fun restoreToContextCategory() {
        val row = overlay.contextCategoryKey?.let { k -> railItems.indexOfFirst { it.key == k } }?.takeIf { it >= 0 }
        overlay.contextCategoryKey = null
        if (row != null) overlay.railFocusRow = row else runCatching { railFocus.requestFocus() }
    }
    LaunchedEffect(overlay.contextCategory, categoryMoveState) {
        if (overlay.contextCategory != null) contextCatWasOpen = true
        if (categoryMoveState != null) catMoveWasOpen = true
        if (overlay.contextCategory == null && contextCatWasOpen && categoryMoveState == null) {
            contextCatWasOpen = false
            if (!catMoveWasOpen) { delay(60); restoreToContextCategory() }
        }
        if (categoryMoveState == null && catMoveWasOpen) {
            catMoveWasOpen = false; delay(60); restoreToContextCategory()
        }
    }
}

@Composable
private fun RestoreOnCloseEffect(isOpen: Boolean, restore: suspend () -> Unit, repeatCount: Int = 1) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(isOpen) {
        if (isOpen) { wasOpen = true; return@LaunchedEffect }
        if (!wasOpen) return@LaunchedEffect
        wasOpen = false
        if (repeatCount == 1) restore()
        else repeat(repeatCount) { delay(200); restore() }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun ColumnScope.LiveChannelListContent(
    vm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    channels: LazyPagingItems<ChannelEntity>,
    effectiveListState: LazyListState,
    selectedKey: LiveKey,
    selectedItem: LiveRailItem?,
    headerLabel: String,
    searchQuery: String,
    searchEditing: Boolean,
    onSearchEditingChange: (Boolean) -> Unit,
    sortMode: SettingsRepository.SortMode,
    separate: Boolean,
    lockedKey: LiveKey?,
    previewShown: Boolean,
    previewChannel: ChannelEntity?,
    paneChannel: ChannelEntity?,
    previewOnOk: Boolean,
    effectivePreview: Boolean,
    externalPlayerOn: Boolean,
    nowNext: EpgNowNext?,
    nowProgrammes: Map<Long, XtEpgEntry>,
    nowPlaying: Map<Long, String>,
    favoriteIds: Set<Long>,
    showChannelNumbers: Boolean,
    playlistMarks: Map<Long, PlaylistMark>,
    rowClockMs: Long,
    targetChannelIdState: State<Long?>,
    overlay: LiveOverlayState,
    selFocus: FocusRequester,
    contextFocus: FocusRequester,
    firstItemFocus: FocusRequester,
    listSearchFocus: FocusRequester,
    listPin: ListPinFocus,
    liveHints: List<Pair<String, String>>,
    listWidth: Dp,
    rowFocus: (Int) -> FocusRequester,
    stepTarget: () -> Int?,
    onStep: (Int) -> Unit,
    onRememberChannel: (Long) -> Unit,
    onOpenCategories: () -> Unit,
    onOpenGuide: () -> Unit,
    onFullscreen: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        modifier = Modifier.fillMaxWidth().focusGroup(),
    ) {
        MonoInlineSearchField(
            query = searchQuery,
            onQueryChange = vm::setSearchQuery,
            onEditingChange = onSearchEditingChange,
            placeholder = if (separate) stringResource(R.string.common_search) else stringResource(R.string.content_search_in, headerLabel),
            height = 38.dp,
            modifier = Modifier
                .weight(1f)
                .focusRequester(listSearchFocus)
                .onDpadLeft({ !searchEditing && lockedKey == null }) { onOpenCategories() },
        )
        val fixedOrder = selectedKey.hasFixedOrder
        MonoToolPill(
            icon = OwnTVIcon.SORT,
            value = when {
                fixedOrder -> stringResource(R.string.content_newest_first)
                sortMode == SettingsRepository.SortMode.ALPHA -> stringResource(R.string.settings_sort_alpha)
                else -> stringResource(R.string.content_epg_sort_provider)
            },
            onClick = vm::toggleSort,
            enabled = !fixedOrder,
        )
        MonoToolPill(
            text = stringResource(R.string.content_live_guide_view),
            icon = OwnTVIcon.GRID,
            onClick = onOpenGuide,
        )
    }
    Spacer(Modifier.height(spacing.md))
    if (channels.itemCount == 0) {
        Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
            CategoryEmptyState(
                if (selectedItem?.sealed == true) stringResource(R.string.content_category_locked_placeholder)
                else if (searchQuery.isNotBlank()) stringResource(R.string.content_no_channels_found, searchQuery.trim())
                else stringResource(R.string.content_no_channels_here),
                sealed = selectedItem?.sealed == true,
                pinFocus = firstItemFocus,
                horizontalAlignment = Alignment.CenterHorizontally,
                onEnterPin = { selectedItem?.let { listPin.askedFromList(); lockVm.open(MediaType.LIVE, it.key) } },
                onNavigateLeft = { onOpenCategories() }.takeIf { lockedKey == null },
            )
        }
    } else {
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            LazyColumn(
                state = effectiveListState,
                verticalArrangement = Arrangement.spacedBy(spacing.xs),
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = spacing.md),
            ) {
                items(count = channels.itemCount, key = channels.itemKey { it.id }, contentType = channels.itemContentType { "channel" }) { index ->
                    val channel = channels[index] ?: return@items
                    val isPreviewed by remember(channel.id) { derivedStateOf { previewChannel?.id == channel.id } }
                    val isTarget by remember(channel.id) { derivedStateOf { targetChannelIdState.value == channel.id } }
                    val parsed = remember(channel.name) { ProviderTags.parse(channel.name) }
                    LiveStageRow(
                        nowMs = rowClockMs,
                        channel = channel,
                        name = parsed,
                        now = if (isPreviewed) nowNext?.now ?: nowProgrammes[channel.id] else nowProgrammes[channel.id],
                        nowTitle = nowPlaying[channel.id],
                        isFavorite = favoriteIds.contains(channel.id),
                        showNumber = showChannelNumbers,
                        mark = playlistMarks[channel.sourceId],
                        modifier = Modifier
                            .gridFocusTarget(
                                itemId = channel.id, index = index,
                                contextId = overlay.contextChannelId, contextFocus = contextFocus,
                                selectedId = if (isTarget) channel.id else null, selectedFocus = selFocus,
                                firstItemFocus = firstItemFocus,
                            )
                            .focusRequester(rowFocus(index))
                            .onPreviewKeyEvent { e ->
                                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when (e.key) {
                                    Key.Menu -> { overlay.contextChannel = channel; overlay.contextChannelId = channel.id; true }
                                    Key.DirectionLeft -> if (lockedKey != null) false else { onOpenCategories(); true }
                                    Key.DirectionRight, Key.Info -> { overlay.contextChannelId = channel.id; overlay.programmeDay = 0; overlay.programmeDetails = channel; true }
                                    Key.DirectionDown -> (stepTarget() ?: index).let { from -> from + 1 < channels.itemCount && run { onStep(from + 1); true } }
                                    Key.DirectionUp -> (stepTarget() ?: index).let { from -> from > 0 && run { onStep(from - 1); true } }
                                    else -> false
                                }
                            },
                        onFocus = { vm.onChannelFocused(channel); onRememberChannel(channel.id) },
                        onClick = {
                            when (okAction(previewOnOk, effectivePreview && previewShown, paneChannel?.id, channel.id)) {
                                OkAction.PREVIEW -> vm.playPreview(channel)
                                OkAction.WATCH -> {
                                    vm.watchFullscreen(channel, channels.itemSnapshotList.items.filterNotNull())
                                    if (!externalPlayerOn) onFullscreen()
                                }
                            }
                        },
                        onLongClick = { overlay.contextChannel = channel; overlay.contextChannelId = channel.id },
                    )
                }
            }
        }
    }
    if (lockedKey == null && !previewShown) {
        MonoKeyHints(liveHints, modifier = Modifier.padding(top = spacing.sm, bottom = spacing.md))
    }
}

@Composable
internal fun LiveScreenOverlays(
    vm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    overlay: LiveOverlayState,
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    headerLabel: String,
    favoriteIds: Set<Long>,
    showChannelNumbers: Boolean,
    externalPlayerOn: Boolean,
    catchupPlayer: SettingsRepository.CatchupPlayer,
    categoriesOpen: Boolean,
    onCloseCategories: () -> Unit,
    listPin: ListPinFocus,
    scope: CoroutineScope,
    restoreToContextRow: suspend () -> Unit,
    focusChannelList: () -> Unit,
    onFullscreen: () -> Unit,
) {
    val liveSettings = koinInject<SettingsRepository>()
    val multiviewEnabled by liveSettings.multiviewEnabled.collectAsStateWithLifecycle(false)
    val multiviewTiles by liveSettings.multiviewTiles.collectAsStateWithLifecycle(DEFAULT_MULTIVIEW_TILES)
    val multiviewToast = rememberInAppToast()
    val recordingChannelIds by vm.recordingChannelIds.collectAsStateWithLifecycle()
    val multiviewRes = LocalResources.current

    overlay.programmeDetails?.let { ch ->
        val epgVm: EpgViewModel = koinViewModel()
        ProgrammeDayPage(
            vm = epgVm, channel = ch, showNumber = showChannelNumbers, focusStartMs = null, startDay = overlay.programmeDay,
            onWatch = { vm.watchFullscreen(ch, emptyList()); if (!externalPlayerOn) onFullscreen() },
            onPlayFromStart = { p -> vm.playCatchupProgramme(ch, p); if (!externalPlayerOn) onFullscreen() },
            onDismiss = { overlay.programmeDetails = null; scope.launch { restoreToContextRow() } },
        )
    }
    overlay.catchupChannel?.let { ch ->
        CatchupDialog(
            channelName = ch.name,
            loadProgrammes = { vm.catchupProgrammes(ch) },
            onPick = { prog -> overlay.catchupChannel = null; overlay.catchupDetail = ch to prog },
            jumpOffsetsSec = remember(ch.id) { vm.catchupJumpOptions(ch) },
            jumpWindowSec = remember(ch.id) { vm.catchupWindowOf(ch) },
            onJump = { offset -> overlay.catchupChannel = null; vm.playCatchupAt(ch, offset); if (!externalPlayerOn) onFullscreen() },
            onDismiss = { overlay.catchupChannel = null },
        )
    }
    overlay.catchupDetail?.let { (ch, prog) ->
        ProgrammeDetailDialog(
            channelName = ch.name, programme = prog, loadDescription = { vm.programmeDescription(it) },
            canCatchup = true, isFavorite = favoriteIds.contains(ch.id), onToggleFavorite = { vm.toggleFavorite(ch) },
            onWatch = { overlay.catchupDetail = null; vm.watchFullscreen(ch, emptyList()); if (!externalPlayerOn) onFullscreen() },
            onPlayCatchup = { overlay.catchupDetail = null; vm.playCatchupProgramme(ch, prog); onFullscreen() },
            onPlayCatchupExternal = { overlay.catchupDetail = null; vm.playCatchupExternal(ch, prog) },
            catchupPlayer = catchupPlayer, onDismiss = { overlay.catchupDetail = null }, compact = true,
        )
    }
    overlay.renaming?.let { ch ->
        TextInputDialog(
            title = stringResource(R.string.content_rename_channel), initial = ch.name, hint = stringResource(R.string.content_rename_hint),
            onConfirm = { vm.renameChannel(ch, it.takeIf { t -> t.isNotBlank() }); overlay.renaming = null },
            onDismiss = { overlay.renaming = null },
        )
    }
    overlay.matchingEpg?.let { ch ->
        EpgMatchDialog(
            channelName = ch.name, currentMatch = vm.currentEpgMatch(ch), loadChannels = { q -> vm.availableEpgChannels(ch.name, q) },
            onPick = { vm.setEpgMatch(ch, it); overlay.matchingEpg = null },
            onClear = { vm.setEpgMatch(ch, null); overlay.matchingEpg = null },
            onDismiss = { overlay.matchingEpg = null },
        )
    }
    overlay.offsettingEpg?.let { ch ->
        EpgOffsetDialog(ch.name, vm.currentEpgShift(ch), vm.globalEpgShift(), { vm.setEpgShift(ch, it) }) { overlay.offsettingEpg = null }
    }
    LiveSecondaryOverlays(
        vm, lockVm, overlay, railItems, selectedKey, headerLabel, favoriteIds, showChannelNumbers,
        recordingChannelIds, multiviewEnabled, multiviewTiles, multiviewToast, multiviewRes,
        categoriesOpen, onCloseCategories, listPin, scope, focusChannelList,
    )
    InAppToast(multiviewToast)
}

@Composable
private fun LiveSecondaryOverlays(
    vm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    overlay: LiveOverlayState,
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    headerLabel: String,
    favoriteIds: Set<Long>,
    showChannelNumbers: Boolean,
    recordingChannelIds: Set<Long>,
    multiviewEnabled: Boolean,
    multiviewTiles: Int,
    multiviewToast: tv.own.owntv.ui.components.InAppToastState,
    multiviewRes: android.content.res.Resources,
    categoriesOpen: Boolean,
    onCloseCategories: () -> Unit,
    listPin: ListPinFocus,
    scope: CoroutineScope,
    focusChannelList: () -> Unit,
) {
    overlay.contextChannel?.let { ch ->
        val menuHasGuide by produceState(false, ch.id) { value = vm.hasGuideData(ch) }
        ChannelContextMenu(
            channel = ch, showNumber = showChannelNumbers, title = ch.name,
            subtitle = listOfNotNull(headerLabel, vm.sourceNameOf(ch.sourceId)).joinToString(" · "),
            isFavorite = favoriteIds.contains(ch.id), epgMatchManual = vm.currentEpgMatch(ch) != null,
            epgShiftMinutes = vm.currentEpgShift(ch),
            canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites,
            isHistory = selectedKey == LiveKey.History,
            onToggleFavorite = { vm.toggleFavorite(ch); overlay.contextChannel = null },
            onRename = { overlay.renaming = ch; overlay.contextChannel = null },
            onHide = { vm.hideChannel(ch); overlay.contextChannel = null },
            onMatchEpg = { overlay.matchingEpg = ch; overlay.contextChannel = null },
            onEpgOffset = { overlay.offsettingEpg = ch; overlay.contextChannel = null },
            onCatchup = { overlay.contextChannel = null; scope.launch { if (vm.hasGuideData(ch)) { overlay.programmeDay = -1; overlay.programmeDetails = ch } else overlay.catchupChannel = ch } },
            hasGuide = menuHasGuide, isRecording = ch.id in recordingChannelIds,
            onRecord = { if (ch.id in recordingChannelIds) vm.stopRecordingOn(ch) else vm.recordNow(ch); overlay.contextChannel = null },
            onScheduleRecord = { overlay.schedulingChannel = ch; overlay.contextChannel = null },
            onDetails = { overlay.programmeDay = 0; overlay.programmeDetails = ch; overlay.contextChannel = null },
            onPlayExternal = { vm.playExternal(ch); overlay.contextChannel = null },
            onAddToMultiview = if (multiviewEnabled) {
                {
                    vm.addToMultiview(ch, multiviewTiles)
                    multiviewToast.show(multiviewRes.getString(R.string.multiview_added, vm.multiviewSelection.value.size, multiviewTiles).westernDigits())
                    overlay.contextChannel = null
                }
            } else null,
            onMove = { overlay.contextChannel = null; overlay.enteringMoveMode = true; vm.enterMoveMode(ch, selectedKey) },
            onMoveToCategory = {
                overlay.moveOriginKey = when (val k = selectedKey) {
                    is LiveKey.Folder -> vm.folderKey(k.id); is LiveKey.Custom -> k.id; LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT; else -> null
                }
                overlay.moveOriginName = railItems.firstOrNull { it.key == selectedKey }?.title
                overlay.moveItem = ch; overlay.contextChannel = null
            },
            onRemoveFromHistory = { vm.removeFromHistory(ch.id); overlay.contextChannel = null },
            onRemoveFromCategory = (selectedKey as? LiveKey.Custom)?.let { k -> { vm.removeFromCustomCategory(ch, k); overlay.contextChannel = null } },
            onDismiss = { overlay.contextChannel = null },
        )
    }
    val scheduledDay = rememberBestDateFormatter("EEEMMMd")
    val scheduledTime = rememberSystemTimeFormatter()
    overlay.schedulingChannel?.let { ch ->
        ScheduleRecordingDialog(ch.name, { s, e -> vm.recordingClashes(ch, s, e) }, { s, e ->
            overlay.schedulingChannel = null
            vm.scheduleRecording(ch, s, e) { at -> multiviewToast.show(multiviewRes.getString(R.string.recording_scheduled_for, (scheduledDay(at) + " " + scheduledTime(at)).westernDigits())) }
        }) { overlay.schedulingChannel = null }
    }
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    if (overlay.creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create), allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); overlay.creatingCategory = false },
            onDismiss = { overlay.creatingCategory = false },
        )
    } else overlay.moveItem?.let { ch ->
        val originKey = overlay.moveOriginKey ?: return@let
        MoveToCategoryDialog(
            moveTargets = moveTargets.filterNot { it.id == originKey },
            originName = overlay.moveOriginName ?: stringResource(R.string.settings_customize_this_category),
            onNewCategory = { overlay.creatingCategory = true },
            onMove = { targetId, keep -> vm.moveToCategory(CustomizeKeys.channel(ch), ch.id, originKey, targetId, keep); overlay.moveItem = null },
            onDismiss = { overlay.moveItem = null },
        )
    }
    vm.moveState.collectAsStateWithLifecycle().value?.let { ms ->
        MoveOrderOverlay(stringResource(R.string.content_reorder_channel), ms.items.map { it.name }, ms.activeIndex, vm::move, vm::commitMove, vm::cancelMove)
    }
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    categoryMoveState?.let { ms ->
        MoveOrderOverlay(stringResource(R.string.content_move), ms.items, ms.activeIndex, vm::moveCategory, vm::commitCategoryMove, vm::cancelCategoryMove)
    }
    LaunchedEffect(categoryMoveState != null) { if (categoryMoveState != null) overlay.contextCategory = null }
    overlay.contextCategory?.takeIf { categoryMoveState == null }?.let { item ->
        RailCategoryMenu(
            item, item.displayLabel(), vm::categoryRestorePlan,
            onHide = vm::hideCategory, onMove = vm::enterCategoryMoveMode, onRestore = vm::restoreCategory,
            onToggleLock = { lockVm.toggleLock(MediaType.LIVE, it) },
            onSealedAction = { key, action -> lockVm.open(MediaType.LIVE, key, action) },
            onClose = { overlay.contextCategory = null },
        )
    }
    CategoryLockPrompts(MediaType.LIVE, onAction = { key, action -> action.run(key, vm::hideCategory, vm::enterCategoryMoveMode, vm::restoreCategory) }) { key, opened ->
        if (listPin.takeClose(opened)) Unit
        else if (opened && categoriesOpen) { onCloseCategories(); focusChannelList(); listPin.openedFromCategories() }
        else overlay.railFocusRow = railItems.indexOfFirst { it.key == key }.takeIf { it >= 0 }
    }
}
