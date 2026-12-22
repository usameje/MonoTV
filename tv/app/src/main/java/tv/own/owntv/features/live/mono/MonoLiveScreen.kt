package tv.own.owntv.features.live.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.compose.collectAsLazyPagingItems
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.SealedCategoryAction
import tv.own.owntv.core.categorylock.firstUnsealed
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.DEFAULT_MULTIVIEW_TILES
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.CatchupJumpDialog
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.ScheduleRecordingDialog
import tv.own.owntv.features.live.rememberMinuteClock
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.components.CategoryContextMenu
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween
import tv.own.owntv.features.live.LocalChannelNames

private const val TOP_BAR_FADE_MS = 180

internal class MonoLiveTimelineState(
    val windowStart: Long,
    val windowEnd: Long,
) {
    var timelinePx by mutableIntStateOf(0)
    var scrollPx by mutableIntStateOf(0)
    var cursorMs by mutableLongStateOf(System.currentTimeMillis())

    val ppm: Float get() = monoPxPerMin(timelinePx.toFloat())
    fun pxAt(t: Long): Float = ((t - windowStart) / 60_000f) * ppm
    fun maxScroll(): Int = (pxAt(windowEnd) - timelinePx).toInt().coerceAtLeast(0)
    fun scrollToTime(t: Long) {
        if (timelinePx <= 0) return
        scrollPx = (pxAt(t) - timelinePx * 0.12f).toInt().coerceIn(0, maxScroll())
    }
    fun ensureCursorVisible() {
        if (timelinePx <= 0) return
        val x = pxAt(cursorMs)
        val margin = (MonoLiveMetrics.SlotMinutes * 0.6f) * ppm
        when {
            x < scrollPx + margin -> scrollPx = (x - margin).toInt().coerceIn(0, maxScroll())
            x > scrollPx + timelinePx - margin -> scrollPx = (x - timelinePx + margin).toInt().coerceIn(0, maxScroll())
        }
    }
}

/**
 * Brand-new unified Prime Video Live TV + EPG screen for `MonoShell` (zero OwnTV Stage reuse):
 * full-bleed top live preview (~37% height), auto-hiding Mono `TabBar`, compact 148dp category rail,
 * compact 5–6 row EPG grid with discrete focused-row expansion, and Hold-OK near-opaque menus.
 */
@Composable
internal fun MonoLiveScreen(
    monoLive: MonoLiveHost,
    previewEnabled: Boolean,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onPlayChannel: (ChannelEntity, List<ChannelEntity>, LiveKey) -> Unit,
    onPlayCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onOpenFullscreen: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val liveVm: LiveViewModel = koinViewModel()
    val epgVm: EpgViewModel = koinViewModel()
    val settingsVm: SettingsViewModel = koinViewModel()
    val lockVm: CategoryLockViewModel = koinViewModel()

    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val favoriteIds by liveVm.favoriteIds.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val livePreviewSetting by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val sortMode by liveVm.sortMode.collectAsStateWithLifecycle()
    val channels = liveVm.channels.collectAsLazyPagingItems()
    val headings by liveVm.headings.collectAsStateWithLifecycle()

    val nowMs = rememberMinuteClock()
    val (windowStart, windowEnd) = remember(nowMs / (30L * 60_000L)) { monoGuideWindow(nowMs) }
    val timeline = remember(windowStart, windowEnd) { MonoLiveTimelineState(windowStart, windowEnd) }

    val scope = rememberCoroutineScope()
    val gridListState = rememberLazyListState()
    val railListState = rememberLazyListState()
    val railFocus = remember { FocusRequester() }
    val rowRequesters = remember { HashMap<Int, FocusRequester>() }
    fun rowFocus(index: Int): FocusRequester = rowRequesters.getOrPut(index) { FocusRequester() }

    var focusedRow by remember { mutableIntStateOf(0) }
    var focusedChannel by remember { mutableStateOf<ChannelEntity?>(null) }
    var contentFocused by remember { mutableStateOf(false) }
    var gridHasFocus by remember { mutableStateOf(false) }
    val overlay = remember { MonoLiveOverlayState() }

    val effectivePreview = previewEnabled && livePreviewSetting && !overlay.hasAnyModal
    // Not a channel a relock has sealed since it had focus; it is back once the PIN opens its category.
    val sealedCategories by liveVm.sealedCategories.collectAsStateWithLifecycle()
    val activePreview = firstUnsealed(
        listOf(focusedChannel, previewChannel, channels.itemSnapshotList.items.firstOrNull { it.id !in headings }), sealedCategories,
    ) { it.categoryId }
    val rows = MonoLiveRows(channels, headings)
    val focusGridRow: (Int) -> Unit = { idx ->
        focusGridOrRail(scope, rows, idx, gridListState, railFocus, ::rowFocus) { focusedRow = it }
    }

    MonoLiveLifecycleEffects(
        liveVm, rows, timeline, selectedKey, activePreview, effectivePreview,
        restoreFocus, previewChannel, focusedChannel, focusedRow, overlay.hasAnyModal,
        gridListState, railFocus, ::rowFocus, onEntryHook, { focusedRow = it }, onRestored,
    )

    BackHandler(enabled = contentFocused && !overlay.hasAnyModal) {
        if (timeline.cursorMs > nowMs + 60_000L || timeline.cursorMs < nowMs - 30 * 60_000L) {
            timeline.cursorMs = nowMs; timeline.scrollToTime(nowMs)
        } else {
            monoLive.onFocusBar()
        }
    }

    val watchChannel: (ChannelEntity) -> Unit = { ch ->
        epgVm.noteChannelTuned(ch)
        onPlayChannel(ch, channels.itemSnapshotList.items.filterNotNull(), selectedKey)
    }
    val watchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit = { ch, prog ->
        epgVm.noteChannelTuned(ch)
        onPlayCatchup(ch, prog)
    }

    MonoLiveBody(
        liveVm, epgVm, settingsVm, lockVm, monoLive, rows, timeline, nowMs,
        activePreview, effectivePreview, contentFocused, gridHasFocus, focusedRow, favoriteIds,
        gridListState, railListState, railFocus, ::rowFocus,
        onContentFocusChanged = { contentFocused = it },
        onGridFocusChanged = { gridHasFocus = it },
        onFocusedRowChanged = { idx, ch -> focusedRow = idx; focusedChannel = ch; liveVm.onChannelFocused(ch) },
        onFocusGrid = focusGridRow,
        onWatchChannel = watchChannel,
        onWatchCatchup = watchCatchup,
        overlay = overlay,
        modifier = modifier,
    )

    MonoLiveOverlaysHost(
        liveVm, epgVm, lockVm, overlay, nowMs, favoriteIds, sortMode,
        monoLive.hasMultiplePlaylists, monoLive.onOpenPlaylistPicker,
        watchChannel, watchCatchup, onOpenFullscreen,
        onJumpTime = { target -> timeline.cursorMs = target; timeline.scrollToTime(target) },
        onRestoreGridFocus = { focusGridRow(focusedRow) },
    )
}

@Composable
private fun MonoLiveBody(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    settingsVm: SettingsViewModel,
    lockVm: CategoryLockViewModel,
    monoLive: MonoLiveHost,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    activePreview: ChannelEntity?,
    effectivePreview: Boolean,
    contentFocused: Boolean,
    gridHasFocus: Boolean,
    focusedRow: Int,
    favoriteIds: Set<Long>,
    gridListState: LazyListState,
    railListState: LazyListState,
    railFocus: FocusRequester,
    rowFocus: (Int) -> FocusRequester,
    onContentFocusChanged: (Boolean) -> Unit,
    onGridFocusChanged: (Boolean) -> Unit,
    onFocusedRowChanged: (Int, ChannelEntity) -> Unit,
    onFocusGrid: (Int) -> Unit,
    onWatchChannel: (ChannelEntity) -> Unit,
    onWatchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    overlay: MonoLiveOverlayState,
    modifier: Modifier = Modifier,
) {
    val railItems by liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val searchQuery by liveVm.searchQuery.collectAsStateWithLifecycle()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()

    val recordingStarts = remember(recordingRows) {
        recordingRows.filter { it.status != RecordingStatus.CANCELLED }
            .groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() }
    }
    val reminderStarts = remember(reminderRows) {
        reminderRows.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() }
    }
    val categoryTitle = remember(railItems, selectedKey) { railItems.firstOrNull { it.key == selectedKey } }
        ?.let { monoCategoryLabel(it) } ?: CategoryLabel(stringResource(R.string.content_category_all_channels))
    val topBarAlpha by animateFloatAsState(if (contentFocused) 0f else 1f, ownTvTween(TOP_BAR_FADE_MS))
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing

    BoxWithConstraints(modifier.fillMaxSize().background(colors.background)) {
        val heroOffset = (maxHeight * 0.35f).coerceIn(156.dp, 204.dp)
        MonoLivePreviewHero(
            channel = activePreview,
            previewEngine = liveVm.previewEngine,
            showVideo = effectivePreview,
            topBarVisible = !contentFocused,
            modifier = Modifier.fillMaxSize(),
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(
                    top = heroOffset,
                    start = spacing.tvSafeHorizontal,
                    end = spacing.tvSafeHorizontal,
                    bottom = spacing.tvSafeVertical,
                )
                .onFocusChanged { onContentFocusChanged(it.hasFocus) },
        ) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MonoLiveCategoryRail(
                    railItems = railItems,
                    selectedKey = selectedKey,
                    searchQuery = searchQuery,
                    listState = railListState,
                    railFocus = railFocus,
                    chNavEnabled = chNavEnabled,
                    chNavUpSkip = chNavUpSkip,
                    chNavDownSkip = chNavDownSkip,
                    onOpenFilter = { overlay.filterDialogOpen = true },
                    onSelectCategory = { item ->
                        liveVm.select(item.key)
                        if (item.sealed) lockVm.open(MediaType.LIVE, item.key) else onFocusGrid(0)
                    },
                    onLongPressCategory = { item ->
                        if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) overlay.categoryMenuFor = item
                    },
                    onNavigateToGrid = { onFocusGrid(focusedRow) },
                    onRequestTopBar = monoLive.onFocusBar,
                )
                MonoLiveEpgGrid(
                    epgVm = epgVm,
                    rows = rows,
                    categoryTitle = categoryTitle,
                    windowStart = timeline.windowStart,
                    windowEnd = timeline.windowEnd,
                    nowMs = nowMs,
                    cursorMs = timeline.cursorMs,
                    scrollPx = timeline.scrollPx,
                    onTimelineWidthPx = { timeline.timelinePx = it },
                    listState = gridListState,
                    focusedRow = focusedRow,
                    gridHasFocus = gridHasFocus,
                    favoriteIds = favoriteIds,
                    recordingStarts = recordingStarts,
                    reminderStarts = reminderStarts,
                    chNavEnabled = chNavEnabled,
                    chNavUpSkip = chNavUpSkip,
                    chNavDownSkip = chNavDownSkip,
                    rowFocus = rowFocus,
                    onGridFocusChanged = onGridFocusChanged,
                    onFocusedRowChanged = { idx, ch, _ -> onFocusedRowChanged(idx, ch) },
                    onCursorChange = { timeline.cursorMs = it },
                    onRequestTopBar = monoLive.onFocusBar,
                    onBackToRail = { runCatching { railFocus.requestFocus() } },
                    onOk = { ch, prog ->
                        val now = System.currentTimeMillis()
                        when {
                            prog != null && prog.stopMs <= now && epgVm.canCatchup(ch, prog, now) -> onWatchCatchup(ch, prog)
                            prog != null && prog.startMs > now -> overlay.futurePromptFor = ch to prog
                            else -> onWatchChannel(ch)
                        }
                    },
                    onMenu = { ch, prog -> overlay.optionsFor = ch to prog },
                    onDetails = { ch, prog -> overlay.daySheetFor = ch to (prog?.startMs ?: nowMs) },
                    modifier = Modifier.weight(1f),
                )
            }
            MonoText(
                text = stringResource(R.string.live_hold_ok_hint),
                style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp),
                color = colors.onSurfaceMuted.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.Start).padding(top = 4.dp),
            )
        }
        Box(Modifier.fillMaxWidth().padding(top = spacing.tvSafeVertical).graphicsLayer { alpha = topBarAlpha }) {
            monoLive.topBar()
        }
    }
}

@Composable
private fun MonoLiveOverlaysHost(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    nowMs: Long,
    favoriteIds: Set<Long>,
    sortMode: SettingsRepository.SortMode,
    hasMultiplePlaylists: Boolean,
    onOpenPlaylistPicker: () -> Unit,
    onWatchChannel: (ChannelEntity) -> Unit,
    onWatchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onOpenFullscreen: () -> Unit,
    onJumpTime: (Long) -> Unit,
    onRestoreGridFocus: () -> Unit,
) {
    overlay.optionsFor?.let { (ch, prog) ->
        MonoLiveOptionsMenu(
            liveVm = liveVm,
            epgVm = epgVm,
            channel = ch,
            programme = prog,
            nowMs = nowMs,
            isFavorite = ch.id in favoriteIds,
            hasMultiplePlaylists = hasMultiplePlaylists,
            onWatchChannel = { onWatchChannel(ch) },
            onWatchFromStart = { p -> onWatchCatchup(ch, p) },
            onOpenDaySheet = { overlay.daySheetFor = ch to (prog?.startMs ?: nowMs) },
            onOpenCatchupJump = { overlay.catchupJumpFor = ch },
            onOpenScheduleRecording = { overlay.scheduleRecordingFor = ch },
            onOpenDayPicker = { overlay.dayPickerOpen = true },
            onOpenSortPicker = { overlay.sortPickerOpen = true },
            onOpenMatchEpg = { overlay.matchEpgFor = ch },
            onOpenOffsetEpg = { overlay.offsetEpgFor = ch },
            onOpenRename = { overlay.renameFor = ch },
            onOpenPlaylistPicker = onOpenPlaylistPicker,
            onAddToMultiview = { liveVm.addToMultiview(ch, DEFAULT_MULTIVIEW_TILES) },
            onDismiss = { overlay.optionsFor = null },
        )
    }
    overlay.futurePromptFor?.let { (ch, prog) ->
        MonoFutureProgrammeMenu(
            epgVm = epgVm,
            channel = ch,
            programme = prog,
            nowMs = nowMs,
            onWatchLive = { onWatchChannel(ch) },
            onOpenDetails = { overlay.daySheetFor = ch to prog.startMs },
            onDismiss = { overlay.futurePromptFor = null },
        )
    }
    overlay.daySheetFor?.let { (ch, dayMs) ->
        MonoProgrammeDaySheet(
            epgVm = epgVm,
            channel = ch,
            initialDayMs = dayMs,
            nowMs = nowMs,
            onWatchChannel = { onWatchChannel(ch) },
            onWatchFromStart = { p -> onWatchCatchup(ch, p) },
            onDismiss = { overlay.daySheetFor = null },
        )
    }
    MonoLiveSecondaryDialogs(liveVm, epgVm, lockVm, overlay, nowMs, sortMode, onOpenFullscreen, onJumpTime, onRestoreGridFocus)
}

@Composable
private fun MonoLiveSecondaryDialogs(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    nowMs: Long,
    sortMode: SettingsRepository.SortMode,
    onOpenFullscreen: () -> Unit,
    onJumpTime: (Long) -> Unit,
    onRestoreGridFocus: () -> Unit,
) {
    if (overlay.filterDialogOpen) {
        val query by liveVm.searchQuery.collectAsStateWithLifecycle()
        MonoLiveFilterDialog(query, liveVm::setSearchQuery) { overlay.filterDialogOpen = false }
    }
    if (overlay.dayPickerOpen) {
        MonoLiveDayMenu(nowMs, { onJumpTime(System.currentTimeMillis()) }, onJumpTime) { overlay.dayPickerOpen = false }
    }
    if (overlay.sortPickerOpen) {
        MonoLiveSortMenu(sortMode, liveVm::toggleSort) { overlay.sortPickerOpen = false }
    }
    overlay.catchupJumpFor?.let { ch ->
        CatchupJumpDialog(
            title = LocalChannelNames.current.of(ch).name,
            offsetsSec = liveVm.catchupJumpOptions(ch),
            windowSec = liveVm.catchupWindowOf(ch),
            onPick = { offset -> overlay.catchupJumpFor = null; liveVm.playCatchupAt(ch, offset, onOpenFullscreen) },
            onDismiss = { overlay.catchupJumpFor = null },
        )
    }
    overlay.scheduleRecordingFor?.let { ch ->
        ScheduleRecordingDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            clashesFor = { s, e -> liveVm.recordingClashes(ch, s, e) },
            onSchedule = { s, e -> liveVm.scheduleRecording(ch, s, e) {}; overlay.scheduleRecordingFor = null },
            onDismiss = { overlay.scheduleRecordingFor = null },
        )
    }
    overlay.renameFor?.let { ch ->
        TextInputDialog(
            title = stringResource(R.string.content_rename_channel),
            initial = ch.name,
            hint = stringResource(R.string.content_rename_hint),
            onConfirm = { newName -> liveVm.renameChannel(ch, newName.trim().ifBlank { null }); overlay.renameFor = null },
            onDismiss = { overlay.renameFor = null },
        )
    }
    overlay.matchEpgFor?.let { ch ->
        MonoEpgMatchDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            currentMatch = epgVm.currentEpgMatch(ch),
            loadChannels = { q -> epgVm.availableEpgChannels(ch.name, q) },
            onPick = { id -> epgVm.setEpgMatch(ch, id); liveVm.setEpgMatch(ch, id); overlay.matchEpgFor = null },
            onClear = { epgVm.setEpgMatch(ch, null); liveVm.setEpgMatch(ch, null); overlay.matchEpgFor = null },
            onDismiss = { overlay.matchEpgFor = null },
        )
    }
    overlay.offsetEpgFor?.let { ch ->
        MonoEpgOffsetDialog(
            channelName = LocalChannelNames.current.of(ch).name,
            currentMinutes = epgVm.currentEpgShift(ch),
            globalMinutes = epgVm.globalEpgShift(),
            onSet = { mins -> epgVm.setEpgShift(ch, mins); liveVm.setEpgShift(ch, mins) },
            onDismiss = { overlay.offsetEpgFor = null },
        )
    }
    overlay.categoryMenuFor?.let { item ->
        CategoryContextMenu(
            categoryName = monoCategoryTitle(item),
            canHide = true,
            canMove = false,
            onHide = {
                SealedCategoryAction.HIDE.guarded(item.sealed, askPin = { lockVm.open(MediaType.LIVE, item.key, it) }) {
                    liveVm.hideCategory(item.key)
                }
                overlay.categoryMenuFor = null
            },
            onMove = { overlay.categoryMenuFor = null },
            onDismiss = { overlay.categoryMenuFor = null },
            locked = item.locked,
            onToggleLock = { lockVm.toggleLock(MediaType.LIVE, item.key); overlay.categoryMenuFor = null },
        )
    }
    // Hide is the only action this menu has that asks for the PIN first.
    CategoryLockPrompts(
        MediaType.LIVE,
        nameOf = { key -> liveVm.railItems.value.firstOrNull { it.key == key }?.label?.name },
        onAction = { key, action -> action.run(key, liveVm::hideCategory, {}, {}) },
    ) { _, opened ->
        if (opened) onRestoreGridFocus()
    }
}
