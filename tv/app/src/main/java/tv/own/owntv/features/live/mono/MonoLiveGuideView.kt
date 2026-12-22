package tv.own.owntv.features.live.mono

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import tv.own.owntv.features.live.LiveExit
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.collectRowsOf

private const val TOP_BAR_FADE_MS = 180

internal class MonoLiveTimelineState(
    val windowStart: Long,
    val windowEnd: Long,
) {
    var timelinePx by mutableIntStateOf(0)
    var scrollPx by mutableIntStateOf(0)
    var cursorMs by mutableLongStateOf(System.currentTimeMillis())
        private set

    /** The user chose another time; until then the cursor runs with the clock. */
    private var moved = false

    val ppm: Float get() = monoPxPerMin(timelinePx.toFloat())
    fun pxAt(t: Long): Float = ((t - windowStart) / 60_000f) * ppm
    fun maxScroll(): Int = (pxAt(windowEnd) - timelinePx).toInt().coerceAtLeast(0)
    fun scrollToTime(t: Long) {
        if (timelinePx <= 0) return
        scrollPx = (pxAt(t) - timelinePx * 0.12f).toInt().coerceIn(0, maxScroll())
    }
    fun toNow(nowMs: Long) { cursorMs = nowMs; moved = false }
    fun follow(nowMs: Long) { if (!moved) cursorMs = nowMs }
    fun step(programmes: List<EpgProgrammeEntity>, dir: Int, nowMs: Long) = goTo(monoStepTime(programmes, cursorMs, dir, windowStart, windowEnd, nowMs), nowMs)
    fun goTo(timeMs: Long, nowMs: Long) {
        cursorMs = timeMs
        moved = timeMs != nowMs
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
    val channels = liveVm.list.collectRowsOf(selectedKey)
    val headings by liveVm.headings.collectAsStateWithLifecycle()
    val sealed by liveVm.selectedSealed.collectAsStateWithLifecycle()

    val nowMs = rememberMinuteClock()
    val (windowStart, windowEnd) = remember(nowMs / (30L * 60_000L)) { monoGuideWindow(nowMs) }
    val timeline = remember(windowStart, windowEnd) { MonoLiveTimelineState(windowStart, windowEnd) }
    val gridListState = rememberLazyListState()
    val railListState = rememberLazyListState()
    val grid = remember { MonoGridFocus(gridListState) }
    val rail = remember { MonoRailFocus(railListState) }
    var contentFocused by remember { mutableStateOf(false) }
    val overlay = remember { MonoLiveOverlayState() }
    val rows = remember(channels, headings) { MonoLiveRows(channels, headings) }

    val effectivePreview = previewEnabled && livePreviewSetting && !overlay.hasAnyModal && !sealed
    val activePreview = if (sealed) null else previewCandidate(liveVm, rows, grid, previewChannel)
    // Nothing plays behind a closed category's lock or its PIN.
    LaunchedEffect(sealed, previewEnabled) { if (sealed && previewEnabled) liveVm.stopPreview() }

    MonoLiveLifecycleEffects(
        liveVm, rows, grid, rail, timeline, nowMs, selectedKey, activePreview, effectivePreview,
        contentFocused, restoreFocus, previewChannel, overlay, onEntryHook, onRestored,
    )
    MonoLiveBack(contentFocused && !overlay.hasAnyModal, timeline, grid, rail, monoLive.onFocusBar)

    val watchChannel: (ChannelEntity) -> Unit = { ch ->
        epgVm.noteChannelTuned(ch)
        onPlayChannel(ch, channels.itemSnapshotList.items.filterNotNull(), selectedKey)
    }
    val watchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit = { ch, prog ->
        epgVm.noteChannelTuned(ch)
        onPlayCatchup(ch, prog)
    }

    MonoLiveBody(
        liveVm, epgVm, settingsVm, monoLive.topBar, rows, timeline, nowMs, sealed,
        activePreview, effectivePreview, contentFocused, favoriteIds, grid, rail,
        railActions = monoRailActions(liveVm, lockVm, overlay, grid, monoLive.onFocusBar),
        gridActions = monoGridActions(liveVm, epgVm, overlay, grid, rail, monoLive.onFocusBar, watchChannel, watchCatchup),
        onContentFocusChanged = { contentFocused = it },
        modifier = modifier,
    )

    MonoLiveOverlaysHost(
        liveVm, epgVm, lockVm, overlay, nowMs, favoriteIds, sortMode,
        monoLive.hasMultiplePlaylists, monoLive.onOpenPlaylistPicker,
        watchChannel, watchCatchup, onOpenFullscreen,
        onJumpTime = { target -> timeline.goTo(target, System.currentTimeMillis()); timeline.scrollToTime(target) },
        onPinClosed = { opened -> if (opened) grid.entering = 0 else rail.request() },
    )
}

@Composable
private fun monoRailActions(
    liveVm: LiveViewModel,
    lockVm: CategoryLockViewModel,
    overlay: MonoLiveOverlayState,
    grid: MonoGridFocus,
    onFocusBar: () -> Unit,
): MonoRailActions {
    val focusBar by rememberUpdatedState(onFocusBar)
    return remember(liveVm, lockVm, overlay, grid) {
        MonoRailActions(
            onOpenFilter = { overlay.filterDialogOpen = true },
            onSelect = { item ->
                LivePerf.categoryChosen(item.key)
                liveVm.select(item.key)
                if (item.sealed) lockVm.open(MediaType.LIVE, item.key) else grid.entering = 0
            },
            onLongPress = { item -> if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) overlay.categoryMenuFor = item },
            onNavigateToGrid = { grid.entering = grid.row },
            onRequestTopBar = { focusBar() },
            onWalked = { grid.entering = null },
        )
    }
}

/** Kept for the page's life, so a redraw of the page is no change for the rows. */
@Composable
private fun monoGridActions(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    overlay: MonoLiveOverlayState,
    grid: MonoGridFocus,
    rail: MonoRailFocus,
    onFocusBar: () -> Unit,
    onWatchChannel: (ChannelEntity) -> Unit,
    onWatchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
): MonoGridActions {
    val focusBar by rememberUpdatedState(onFocusBar)
    val watch by rememberUpdatedState(onWatchChannel)
    val replay by rememberUpdatedState(onWatchCatchup)
    return remember(liveVm, epgVm, overlay, grid, rail) {
        MonoGridActions(
            onFocusedRow = { idx, ch, prog ->
                grid.row = idx
                grid.programme = prog
                if (grid.channel != ch) { grid.channel = ch; liveVm.onChannelFocused(ch) }
            },
            onRequestTopBar = { focusBar() },
            onBackToRail = { grid.leave(); rail.request() },
            onOk = { ch, prog ->
                val now = System.currentTimeMillis()
                when {
                    prog != null && prog.stopMs <= now && epgVm.canCatchup(ch, prog, now) -> replay(ch, prog)
                    prog != null && prog.startMs > now -> overlay.futurePromptFor = ch to prog
                    else -> watch(ch)
                }
            },
            onMenu = { ch, prog -> overlay.optionsFor = ch to prog },
            onDetails = { ch, prog -> overlay.daySheetFor = ch to (prog?.startMs ?: System.currentTimeMillis()) },
        )
    }
}

/** What the preview shows: the focused channel, else the one shown last, else the list's first. */
@Composable
private fun previewCandidate(liveVm: LiveViewModel, rows: MonoLiveRows, grid: MonoGridFocus, previewChannel: ChannelEntity?): ChannelEntity? {
    // Not a channel a relock has sealed since it had focus; it is back once the PIN opens its category.
    val sealedCategories by liveVm.sealedCategories.collectAsStateWithLifecycle()
    val first = rows.channels.itemSnapshotList.items.firstOrNull { it.id !in rows.headings }
    return firstUnsealed(listOf(grid.channel, previewChannel, first), sealedCategories) { it.categoryId }
}

/** Another time returns to now, the grid to the category list, the list to the tabs. */
@Composable
private fun MonoLiveBack(enabled: Boolean, timeline: MonoLiveTimelineState, grid: MonoGridFocus, rail: MonoRailFocus, onFocusBar: () -> Unit) {
    BackHandler(enabled = enabled) {
        val now = System.currentTimeMillis()
        when (LiveSteps.onBack(grid.active, LiveSteps.placeOf(timeline.cursorMs, grid.programme, now))) {
            LiveExit.NOW -> { timeline.toNow(now); timeline.scrollToTime(now) }
            LiveExit.CATEGORY_LIST -> { grid.leave(); rail.request() }
            else -> onFocusBar()
        }
    }
}

@Composable
private fun MonoLiveBody(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    settingsVm: SettingsViewModel,
    topBar: @Composable () -> Unit,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    sealed: Boolean,
    activePreview: ChannelEntity?,
    effectivePreview: Boolean,
    contentFocused: Boolean,
    favoriteIds: Set<Long>,
    grid: MonoGridFocus,
    rail: MonoRailFocus,
    railActions: MonoRailActions,
    gridActions: MonoGridActions,
    onContentFocusChanged: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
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
                .padding(top = heroOffset, start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, bottom = spacing.tvSafeVertical)
                .onFocusChanged { onContentFocusChanged(it.hasFocus) },
        ) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                MonoLiveColumns(liveVm, epgVm, settingsVm, rows, timeline, nowMs, sealed, favoriteIds, grid, rail, railActions, gridActions)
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
            topBar()
        }
    }
}

/** The category list and the grid beside it. */
@Composable
private fun RowScope.MonoLiveColumns(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    settingsVm: SettingsViewModel,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    sealed: Boolean,
    favoriteIds: Set<Long>,
    grid: MonoGridFocus,
    rail: MonoRailFocus,
    railActions: MonoRailActions,
    gridActions: MonoGridActions,
) {
    val railItems by liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val searchQuery by liveVm.searchQuery.collectAsStateWithLifecycle()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()

    val paging = remember(chNavEnabled, chNavUpSkip, chNavDownSkip) { MonoChPaging(chNavEnabled, chNavUpSkip, chNavDownSkip) }
    val marks = remember(favoriteIds, recordingRows, reminderRows) {
        MonoRowMarks(
            favorites = favoriteIds,
            recordings = recordingRows.filter { it.status != RecordingStatus.CANCELLED }
                .groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() },
            reminders = reminderRows.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() },
        )
    }
    val categoryTitle = remember(railItems, selectedKey) { railItems.firstOrNull { it.key == selectedKey } }
        ?.let { monoCategoryLabel(it) } ?: CategoryLabel(stringResource(R.string.content_category_all_channels))

    MonoLiveCategoryRail(railItems, selectedKey, searchQuery, rail, paging, railActions)
    MonoLiveEpgGrid(epgVm, rows, categoryTitle, timeline, nowMs, grid, sealed, marks, paging, gridActions, Modifier.weight(1f))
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
    onPinClosed: (opened: Boolean) -> Unit,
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
    MonoLiveSecondaryDialogs(liveVm, epgVm, lockVm, overlay, nowMs, sortMode, onOpenFullscreen, onJumpTime, onPinClosed)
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
    onPinClosed: (opened: Boolean) -> Unit,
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
    ) { key, opened ->
        if (key == liveVm.selectedKey.value) onPinClosed(opened)
    }
}
