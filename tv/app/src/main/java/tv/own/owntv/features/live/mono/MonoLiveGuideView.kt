package tv.own.owntv.features.live.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.firstUnsealed
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.rememberMinuteClock
import tv.own.owntv.features.vod.mono.canBeManaged
import tv.own.owntv.ui.components.mono.LocalMonoHint
import tv.own.owntv.ui.components.mono.MonoHintBar
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.rememberHintRoom
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.live.LiveExit
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LiveSteps
import tv.own.owntv.features.live.collectRowsOf
import org.koin.compose.koinInject
import tv.own.owntv.features.vod.mono.MonoBrowseSettings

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
 * The guide behind `TV guide`: the category list and the timetable, over the page's own preview. It opens
 * on the card it was opened from, and the cards go on at the channel it was left on.
 */
@Composable
internal fun MonoLiveGuideView(
    monoLive: MonoLiveHost,
    page: LivePageViewModel,
    hero: LiveHeroState,
    previewEnabled: Boolean,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onPlayChannel: (ChannelEntity, List<ChannelEntity>, LiveKey) -> Unit,
    onPlayCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onOpenFullscreen: () -> Unit,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val liveVm: LiveViewModel = koinViewModel()
    val epgVm: EpgViewModel = koinViewModel()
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
    val rail = remember { LiveListFocus(railListState) }
    var contentFocused by remember { mutableStateOf(false) }
    val overlay = remember { MonoLiveOverlayState() }
    val rows = remember(channels, headings) { MonoLiveRows(channels, headings) }

    val effectivePreview = previewEnabled && livePreviewSetting && !overlay.hasAnyModal && !sealed
    val activePreview = if (sealed) null else previewCandidate(liveVm, rows, grid, previewChannel)
    LaunchedEffect(activePreview) { hero.channel = activePreview }

    MonoLiveLifecycleEffects(
        liveVm, rows, grid, rail, timeline, nowMs, selectedKey, activePreview, effectivePreview,
        contentFocused, restoreFocus, previewChannel, overlay, onEntryHook, onRestored,
    )
    GuideOpeningEffect(page, grid, timeline)
    val close = { page.leaveGuide(selectedKey, grid); onClose() }
    MonoLiveBack(contentFocused && !overlay.hasAnyModal, timeline, grid, close)

    val watchChannel: (ChannelEntity) -> Unit = { ch ->
        epgVm.noteChannelTuned(ch)
        onPlayChannel(ch, channels.itemSnapshotList.items.filterNotNull(), selectedKey)
    }
    val watchCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit = { ch, prog ->
        epgVm.noteChannelTuned(ch)
        onPlayCatchup(ch, prog)
    }

    MonoLiveBody(
        liveVm, epgVm, rows, timeline, nowMs, sealed, favoriteIds, grid, rail,
        railActions = monoRailActions(liveVm, lockVm, overlay, grid, monoLive.onFocusBar),
        gridActions = monoGridActions(liveVm, epgVm, overlay, grid, rail, monoLive.onFocusBar, watchChannel, watchCatchup),
        hintHidden = overlay.hasAnyModal,
        modifier = modifier.onFocusChanged { contentFocused = it.hasFocus },
    )

    MonoLiveOverlaysHost(
        liveVm, epgVm, lockVm, overlay, nowMs, favoriteIds, sortMode,
        monoLive.hasMultiplePlaylists, monoLive.onOpenPlaylistPicker,
        watchChannel, watchCatchup, onOpenFullscreen,
        onJumpTime = { target -> timeline.goTo(target, System.currentTimeMillis()); timeline.scrollToTime(target) },
        onPinClosed = { opened -> if (opened) grid.entering = 0 else rail.request() },
    )
}

/** Into the row of the card the guide was opened from, at the time that was asked for. */
@Composable
private fun GuideOpeningEffect(page: LivePageViewModel, grid: MonoGridFocus, timeline: MonoLiveTimelineState) {
    LaunchedEffect(page.guideOpening, timeline.timelinePx) {
        val opening = page.guideOpening ?: return@LaunchedEffect
        if (timeline.timelinePx <= 0) return@LaunchedEffect
        page.guideOpening = null
        grid.enteringId = opening.spot?.channelId
        grid.entering = opening.spot?.index ?: 0
        opening.timeMs?.let { time ->
            timeline.goTo(time, System.currentTimeMillis())
            timeline.scrollToTime(time)
        }
    }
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
            onLongPress = { item -> if (item.canBeManaged) overlay.categoryMenuFor = item },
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
    rail: LiveListFocus,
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

/** Another time returns to now, anything else to the cards. */
@Composable
private fun MonoLiveBack(enabled: Boolean, timeline: MonoLiveTimelineState, grid: MonoGridFocus, onClose: () -> Unit) {
    BackHandler(enabled = enabled) {
        val now = System.currentTimeMillis()
        if (LiveSteps.onBack(grid.active, LiveSteps.placeOf(timeline.cursorMs, grid.programme, now)) == LiveExit.NOW) {
            timeline.toNow(now)
            timeline.scrollToTime(now)
        } else {
            grid.leave()
            onClose()
        }
    }
}

@Composable
private fun MonoLiveBody(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    sealed: Boolean,
    favoriteIds: Set<Long>,
    grid: MonoGridFocus,
    rail: LiveListFocus,
    railActions: MonoRailActions,
    gridActions: MonoGridActions,
    hintHidden: Boolean,
    modifier: Modifier = Modifier,
) {
    val hints = remember { MonoHintState() }
    Column(modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CompositionLocalProvider(LocalMonoHint provides hints) {
                MonoLiveColumns(liveVm, epgVm, rows, timeline, nowMs, sealed, favoriteIds, grid, rail, railActions, gridActions)
            }
        }
        // The view ends at the safe edge: this is the bar's strip, there with and without a hint.
        Box(Modifier.fillMaxWidth().height(rememberHintRoom() - MonoThemeTokens.spacing.tvSafeVertical), contentAlignment = Alignment.BottomEnd) {
            MonoHintBar(hints.hint.takeUnless { hintHidden })
        }
    }
}

/** The category list and the grid beside it. */
@Composable
private fun RowScope.MonoLiveColumns(
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    sealed: Boolean,
    favoriteIds: Set<Long>,
    grid: MonoGridFocus,
    rail: LiveListFocus,
    railActions: MonoRailActions,
    gridActions: MonoGridActions,
) {
    val railItems by liveVm.railItems.collectAsStateWithLifecycle()
    val selectedKey by liveVm.selectedKey.collectAsStateWithLifecycle()
    val searchQuery by liveVm.searchQuery.collectAsStateWithLifecycle()
    val recordingRows by epgVm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by epgVm.reminderRows.collectAsStateWithLifecycle()
    val paging = rememberChPaging()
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

/** CH+ and CH- as the user set them. The settings screen's view model has them too, but it is far too heavy to build for that. */
@Composable
internal fun rememberChPaging(): MonoChPaging {
    val settings = koinInject<MonoBrowseSettings>()
    val enabled by settings.chNavEnabled.collectAsStateWithLifecycle()
    val up by settings.chNavUpSkip.collectAsStateWithLifecycle()
    val down by settings.chNavDownSkip.collectAsStateWithLifecycle()
    return remember(enabled, up, down) { MonoChPaging(enabled, up, down) }
}
