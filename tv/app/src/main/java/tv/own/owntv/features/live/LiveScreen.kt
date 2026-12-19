package tv.own.owntv.features.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.PanelSection
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.categorylock.focusListAfterSheet
import tv.own.owntv.features.categorylock.rememberListPinFocus
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.data.computePanelWidths
import tv.own.owntv.features.settings.rememberPanelShares
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.MonoKeyHints
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Live TV in Mono design: channel list + live preview pane beside it + category sheet or separate
 * column, working seamlessly inside both `MonoShell` and legacy `OwnTVShell`.
 */
@Composable
fun LiveScreen(
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
    previewEnabled: Boolean = true,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    lockedKey: LiveKey? = null,
    onOpenGuide: () -> Unit = {},
) {
    val vm: LiveViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()
    if (lockedKey != null) {
        DisposableEffect(lockedKey) { vm.lock(lockedKey); onDispose { vm.unlock() } }
    }
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val count by vm.count.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val showChannelNumbers by vm.showChannelNumbers.collectAsStateWithLifecycle()
    val externalPlayerOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val catchupPlayer by vm.catchupPlayer.collectAsStateWithLifecycle()
    val previewChannel by vm.previewChannel.collectAsStateWithLifecycle()
    val previewArmed by vm.previewArmed.collectAsStateWithLifecycle()
    val previewBlockedSingleSession by vm.previewBlockedSingleSession.collectAsStateWithLifecycle()
    val nowNext by vm.nowNext.collectAsStateWithLifecycle()
    val searchQuery by vm.searchQuery.collectAsStateWithLifecycle()
    var searchEditing by remember { mutableStateOf(false) }
    val sortMode by vm.sortMode.collectAsStateWithLifecycle()
    val livePreviewSetting by vm.livePreviewEnabled.collectAsStateWithLifecycle()
    val previewOnOk by vm.livePreviewOnOk.collectAsStateWithLifecycle()
    val paneChannel by vm.paneChannel.collectAsStateWithLifecycle()
    val channels = vm.channels.collectAsLazyPagingItems()
    val moveState by vm.moveState.collectAsStateWithLifecycle()
    val categoryMoveState by vm.categoryMoveState.collectAsStateWithLifecycle()
    val nowPlaying by vm.nowPlaying.collectAsStateWithLifecycle()
    val nowProgrammes by vm.nowProgrammes.collectAsStateWithLifecycle()
    val playlistMarks by vm.playlistMarks.collectAsStateWithLifecycle()
    val liveLayout by vm.liveLayout.collectAsStateWithLifecycle()

    val loadedChannels = channels.itemSnapshotList.items.filterNotNull()
    LaunchedEffect(loadedChannels.size, loadedChannels.firstOrNull()?.id, loadedChannels.lastOrNull()?.id) {
        vm.ensureNowPlaying(loadedChannels)
    }
    LaunchedEffect(Unit) {
        while (true) {
            delay(60_000 - (System.currentTimeMillis() % 60_000))
            vm.refreshNowPlaying(channels.itemSnapshotList.items.filterNotNull())
        }
    }
    val rowClockMs = rememberMinuteClock()
    val effectivePreview = previewEnabled && livePreviewSetting
    LaunchedEffect(previewChannel?.id, effectivePreview, previewArmed, previewOnOk) {
        if (previewOnOk || !effectivePreview || !previewArmed) return@LaunchedEffect
        val ch = previewChannel ?: return@LaunchedEffect
        delay(700)
        vm.playPreview(ch)
    }
    LaunchedEffect(effectivePreview, previewArmed, previewOnOk) {
        if (!previewOnOk || !effectivePreview || !previewArmed) return@LaunchedEffect
        vm.paneChannel.value?.let(vm::playPreview)
    }

    val listState = rememberLazyListState()
    val catListState = rememberLazyListState()
    val railFocus = remember { FocusRequester() }
    val selFocus = remember { FocusRequester() }
    val firstItemFocus = remember { FocusRequester() }
    val listSearchFocus = remember { FocusRequester() }
    val contextFocus = remember { FocusRequester() }
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    val rememberLive by settingsVm.rememberLastLive.collectAsStateWithLifecycle()

    val perCategoryStates = remember { mutableStateMapOf<LiveKey, LazyListState>() }
    val perCategoryChannelIds = remember { mutableStateMapOf<LiveKey, Long>() }
    val effectiveListState = if (rememberLive) perCategoryStates.getOrPut(selectedKey) { LazyListState() } else listState
    LaunchedEffect(selectedKey, rememberLive) { if (!rememberLive) runCatching { listState.scrollToItem(0) } }

    val scope = rememberCoroutineScope()
    val overlay = remember { LiveOverlayState() }
    var channelPaneFocused by remember { mutableStateOf(false) }
    var railPaneFocused by remember { mutableStateOf(false) }
    val rowRequesters = remember { HashMap<Int, FocusRequester>() }
    fun rowFocus(i: Int): FocusRequester = rowRequesters.getOrPut(i) { FocusRequester() }
    var stepTarget by remember { mutableStateOf<Int?>(null) }
    var stepJob by remember { mutableStateOf<Job?>(null) }
    fun stepTo(i: Int) {
        stepTarget = i
        stepJob?.cancel()
        stepJob = scope.launch { stepListRow(effectiveListState, i, ::rowFocus); stepTarget = null }
    }
    suspend fun restoreToContextRow() {
        val targetId = overlay.contextChannelId
        if (targetId == null) { runCatching { selFocus.requestFocus() }; return }
        val idx = channels.itemSnapshotList.items.indexOfFirst { it.id == targetId }
        if (idx >= 0) {
            revealListRow(effectiveListState, idx)
            withFrameNanos { }
            runCatching { contextFocus.requestFocus() }
        } else {
            overlay.contextChannelId = null
            runCatching { firstItemFocus.requestFocus() }
        }
    }

    LiveFocusRestoreEffects(overlay, moveState, categoryMoveState, railItems, railFocus, ::restoreToContextRow)

    LaunchedEffect(restoreFocus, channels.itemCount) {
        if (!restoreFocus || channels.itemCount == 0) return@LaunchedEffect
        val idx = previewChannel?.let { pc -> channels.itemSnapshotList.items.indexOfFirst { it.id == pc.id } } ?: -1
        if (idx >= 0) { revealListRow(effectiveListState, idx); delay(60); runCatching { selFocus.requestFocus() } }
        else { delay(60); runCatching { firstItemFocus.requestFocus() } }
        onRestored()
    }
    val reveal by vm.reveal.collectAsStateWithLifecycle()
    LaunchedEffect(reveal, selectedKey) {
        val r = reveal ?: return@LaunchedEffect
        if (selectedKey != r.key) return@LaunchedEffect
        if (rememberLive) perCategoryChannelIds[selectedKey] = r.id
        var found = false
        for (attempt in 0 until 50) {
            if (channels.itemCount > 0) {
                val idx = channels.itemSnapshotList.indexOfFirst { it?.id == r.id }
                if (idx >= 0) {
                    revealListRow(effectiveListState, idx); withFrameNanos { }
                    if (runCatching { selFocus.requestFocus() }.getOrDefault(false)) found = true
                    if (found && attempt >= 8) break
                } else runCatching { effectiveListState.scrollToItem(r.position.coerceAtMost(channels.itemCount - 1)) }
            }
            delay(100)
        }
        if (!found) runCatching { firstItemFocus.requestFocus() }
        vm.revealDone()
    }

    val selectedIndex = railItems.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    val selectedItem = railItems.getOrNull(selectedIndex)
    val selectedLabel = selectedItem?.displayLabel() ?: stringResource(R.string.content_category_all_channels)
    val separate = liveLayout == SettingsRepository.LiveLayout.SEPARATE && lockedKey == null
    var categoriesOpen by remember { mutableStateOf(false) }
    var sheetHadFocus by remember { mutableStateOf(false) }
    fun focusCurrentRow(): Boolean =
        runCatching { selFocus.requestFocus() }.getOrDefault(false) ||
            runCatching { contextFocus.requestFocus() }.getOrDefault(false) ||
            runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)

    val categoriesVisible = lockedKey == null && (separate || categoriesOpen)
    val railCounts by (if (categoriesVisible) vm.railCounts else remember { MutableStateFlow(emptyMap<LiveKey, Int>()) }).collectAsStateWithLifecycle()
    val categoryQuery by vm.categoryQuery.collectAsStateWithLifecycle()
    LaunchedEffect(categoriesOpen) {
        if (categoriesOpen) { withFrameNanos { }; runCatching { railFocus.requestFocus() } } else sheetHadFocus = false
    }
    fun focusChannelList() {
        val targetId = if (rememberLive) perCategoryChannelIds[selectedKey] ?: previewChannel?.id else previewChannel?.id
        scope.launch {
            if (channels.itemCount > 0) {
                val idx = targetId?.let { id -> channels.itemSnapshotList.items.indexOfFirst { it.id == id }.takeIf { it >= 0 } } ?: 0
                revealListRow(effectiveListState, idx); withFrameNanos { }
                repeat(3) {
                    if (targetId != null && focusCurrentRow()) return@launch
                    if (runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)) return@launch
                    withFrameNanos { }
                }
            } else if (!runCatching { firstItemFocus.requestFocus() }.getOrDefault(false)) {
                runCatching { listSearchFocus.requestFocus() }
            }
        }
    }
    val listPin = rememberListPinFocus(channels.itemCount, firstItemFocus, { revealListRow(effectiveListState, 0) }) { focusChannelList() }
    BackHandler(enabled = categoriesOpen) { categoriesOpen = false; focusListAfterSheet(scope, ::focusCurrentRow, { channelPaneFocused }, ::focusChannelList) }
    fun openCategories() { if (separate) runCatching { railFocus.requestFocus() } else categoriesOpen = true }

    val (categoryEntries, groupsHeading) = liveCategoryEntries(railItems, railCounts)
    val headerLabel = if (selectedItem?.key is LiveKey.Folder || selectedItem?.key is LiveKey.Custom) ProviderTags.parse(selectedLabel).name else selectedLabel
    var catFocusIndex by remember { mutableStateOf<Int?>(null) }
    val categoriesModifier = Modifier
        .onFocusChanged {
            railPaneFocused = it.hasFocus
            if (it.hasFocus) sheetHadFocus = true
            else if (sheetHadFocus && categoriesOpen && overlay.contextCategory == null && categoryMoveState == null && !lockVm.prompting) {
                sheetHadFocus = false; categoriesOpen = false
            }
        }
        .chNavPaging(
            enabled = chNavEnabled,
            upSkip = chNavUpSkip,
            downSkip = chNavDownSkip,
            isFocused = { railPaneFocused },
            lastIndex = { railItems.size - 1 },
            currentTargetIndex = { catFocusIndex ?: selectedIndex },
            onJumpToIndex = { idx -> catFocusIndex = idx; overlay.railFocusRow = idx },
        )
    val onCategorySelect: (Int) -> Unit = { idx ->
        val item = railItems.getOrNull(idx)
        item?.let { vm.select(it.key) }
        if (item?.sealed == true) lockVm.open(MediaType.LIVE, item.key)
        else if (categoriesOpen) { categoriesOpen = false; focusChannelList() }
    }
    val onCategoryLongSelect: (Int) -> Unit = { idx ->
        railItems.getOrNull(idx)?.let { item ->
            if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) {
                overlay.contextCategory = item; overlay.contextCategoryKey = item.key
            }
        }
    }

    val panelShares = rememberPanelShares(PanelSection.LIVE, settingsVm)
    val panelOn by settingsVm.panelWidthEnabled.getValue(PanelSection.LIVE).collectAsStateWithLifecycle()
    val stageSaved by settingsVm.liveStageWidths.collectAsStateWithLifecycle()
    val stageWidths = stageSaved.takeIf { panelOn && !separate }
    val spacing = MonoThemeTokens.spacing
    val topPad = belowShellTop(spacing.tvSafeVertical, spacing.tvSafeVertical)
    val targetChannelIdState = remember { derivedStateOf { if (rememberLive) perCategoryChannelIds[selectedKey] ?: previewChannel?.id else previewChannel?.id } }

    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val margin = spacing.tvSafeHorizontal
        val rowW = (maxWidth - margin * 2).coerceAtLeast(320.dp)
        val previewShown = if (separate) panelShares?.preview != 0 else stageWidths?.preview != 0
        val liveHints = listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_watch),
            "◀" to stringResource(R.string.content_category_browser_title),
            "▶" to stringResource(R.string.content_programme_details),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
        val gapCat = spacing.md
        val gapStage = spacing.lg
        val (colW, listW, stageW, sheetW) = computeLiveMonoWidths(maxWidth, rowW, separate, previewShown, gapCat, gapStage, panelShares, stageWidths)
        val listX = if (separate) margin + colW + gapCat else margin
        val listWidth = if (previewShown) listW else rowW - (listX - margin)
        val contentTop = topPad + 44.dp

        if (separate) {
            LiveCategories(
                entries = categoryEntries, selectedIndex = selectedIndex, groupsHeading = groupsHeading,
                sheet = false, listState = catListState, onSelect = onCategorySelect, onLongSelect = onCategoryLongSelect,
                onNavigateRight = ::focusChannelList, focusRequester = railFocus, focusRowIndex = overlay.railFocusRow,
                onRowFocused = { overlay.railFocusRow = null }, onRowFocus = { catFocusIndex = it },
                searchQuery = categoryQuery, onSearchQueryChange = vm::setCategoryQuery,
                modifier = categoriesModifier.padding(start = margin, top = contentTop, bottom = spacing.lg).width(colW).fillMaxHeight(),
            )
        }

        Box(Modifier.fillMaxSize().then(if (categoriesOpen) Modifier.graphicsLayer { alpha = 0.4f } else Modifier)) {
            LiveHeader(
                category = headerLabel,
                count = count.takeUnless { selectedItem?.sealed == true },
                showChevron = !separate && lockedKey == null,
                modifier = Modifier.padding(start = margin, top = topPad).width(listX - margin + listWidth),
            )
            Column(
                modifier = Modifier
                    .padding(start = listX, top = contentTop, bottom = spacing.lg)
                    .width(listWidth)
                    .fillMaxHeight()
                    .onFocusChanged { channelPaneFocused = it.hasFocus }
                    .chNavPaging(
                        enabled = chNavEnabled, upSkip = chNavUpSkip, downSkip = chNavDownSkip,
                        isFocused = { channelPaneFocused }, longPressEnabled = { selectedKey != LiveKey.All },
                        lastIndex = { channels.itemCount - 1 },
                        currentTargetIndex = {
                            val pc = previewChannel
                            if (pc != null) channels.itemSnapshotList.items.indexOfFirst { it.id == pc.id }.takeIf { it >= 0 } ?: effectiveListState.firstVisibleItemIndex
                            else effectiveListState.firstVisibleItemIndex
                        },
                        onJumpToIndex = { idx ->
                            val target = channels.itemSnapshotList.items.getOrNull(idx)?.id
                            scope.launch {
                                runCatching { effectiveListState.scrollToItem(idx) }; withFrameNanos { }
                                val item = target?.let { id -> channels.itemSnapshotList.items.firstOrNull { it.id == id } }
                                if (item != null) {
                                    vm.onChannelFocused(item)
                                    if (rememberLive) perCategoryChannelIds[selectedKey] = item.id
                                    withFrameNanos { }; runCatching { rowFocus(idx).requestFocus() }
                                } else runCatching { firstItemFocus.requestFocus() }
                            }
                        },
                    )
                    .focusProperties { onEnter = { if (targetChannelIdState.value == null || !focusCurrentRow()) runCatching { firstItemFocus.requestFocus() } } }
                    .focusProperties {
                        onExit = {
                            when (requestedFocusDirection) {
                                FocusDirection.Left, FocusDirection.Right -> cancelFocusChange()
                                FocusDirection.Up, FocusDirection.Down -> if (lockedKey == null) cancelFocusChange()
                                else -> Unit
                            }
                        }
                    }
                    .focusGroup(),
            ) {
                LiveChannelListContent(
                    vm, lockVm, channels, effectiveListState, selectedKey, selectedItem, headerLabel,
                    searchQuery, searchEditing, { searchEditing = it }, sortMode, separate, lockedKey,
                    previewShown, previewChannel, paneChannel, previewOnOk, effectivePreview, externalPlayerOn,
                    nowNext, nowProgrammes, nowPlaying, favoriteIds, showChannelNumbers, playlistMarks,
                    rowClockMs, targetChannelIdState, overlay, selFocus, contextFocus, firstItemFocus,
                    listSearchFocus, listPin, liveHints, listWidth, ::rowFocus, { stepTarget }, ::stepTo,
                    { id -> if (rememberLive) perCategoryChannelIds[selectedKey] = id }, ::openCategories, onOpenGuide, onFullscreen,
                )
            }
            if (lockedKey == null && previewShown) {
                MonoKeyHints(liveHints, modifier = Modifier.align(Alignment.BottomEnd).padding(end = margin, bottom = spacing.lg))
            }
        }

        if (previewShown) {
            val videoChannel = if (previewOnOk) paneChannel ?: previewChannel else previewChannel
            LiveStagePane(
                channel = videoChannel,
                channelName = videoChannel?.let { ProviderTags.parse(it.name).name },
                nowNext = nowNext, previewEngine = vm.previewEngine,
                showVideo = effectivePreview && (!previewOnOk || paneChannel != null),
                singleSessionBlocked = previewBlockedSingleSession, showNumber = showChannelNumbers,
                modifier = Modifier.padding(start = maxWidth - margin - stageW, top = contentTop).width(stageW),
            )
        }

        if (categoriesOpen) {
            LiveCategories(
                entries = categoryEntries, selectedIndex = selectedIndex, groupsHeading = groupsHeading,
                sheet = true, listState = catListState, onSelect = onCategorySelect, onLongSelect = onCategoryLongSelect,
                onNavigateRight = { categoriesOpen = false; focusChannelList() }, focusRequester = railFocus,
                focusRowIndex = overlay.railFocusRow, onRowFocused = { overlay.railFocusRow = null },
                onRowFocus = { catFocusIndex = it }, searchQuery = categoryQuery, onSearchQueryChange = vm::setCategoryQuery,
                modifier = categoriesModifier.padding(start = spacing.lg, top = spacing.lg, bottom = spacing.lg).width(sheetW).fillMaxHeight(),
            )
        }
    }

    LiveScreenOverlays(
        vm, lockVm, overlay, railItems, selectedKey, headerLabel, favoriteIds, showChannelNumbers,
        externalPlayerOn, catchupPlayer, categoriesOpen, { categoriesOpen = false }, listPin, scope,
        ::restoreToContextRow, ::focusChannelList, onFullscreen,
    )
}

private data class LiveMonoWidths(val colW: Dp, val listW: Dp, val stageW: Dp, val sheetW: Dp)

private fun computeLiveMonoWidths(
    screenW: Dp,
    rowW: Dp,
    separate: Boolean,
    previewShown: Boolean,
    gapCat: Dp,
    gapStage: Dp,
    panelShares: tv.own.owntv.core.settings.PanelShares?,
    stageWidths: tv.own.owntv.core.settings.LiveStageWidths?,
): LiveMonoWidths = when {
    separate && panelShares != null -> {
        val p = computePanelWidths(panelShares, rowW, gapCat + if (previewShown) gapStage else 0.dp)
        LiveMonoWidths(p.category, p.list, p.preview, 0.dp)
    }
    !separate && stageWidths != null -> {
        val rest = (rowW - if (previewShown) gapStage else 0.dp).coerceAtLeast(1.dp)
        val listW = rest * (stageWidths.list / 100f)
        LiveMonoWidths(0.dp, listW, rest - listW, screenW * (stageWidths.sheet / 100f))
    }
    separate -> {
        val colW = (rowW * 0.22f).coerceIn(180.dp, 240.dp)
        val rest = (rowW - colW - gapCat - if (previewShown) gapStage else 0.dp).coerceAtLeast(1.dp)
        LiveMonoWidths(colW, rest * 0.48f, rest * 0.52f, 0.dp)
    }
    else -> {
        val rest = (rowW - if (previewShown) gapStage else 0.dp).coerceAtLeast(1.dp)
        LiveMonoWidths(0.dp, rest * 0.50f, rest * 0.50f, 260.dp)
    }
}
