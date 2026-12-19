package tv.own.owntv.features.epg

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.model.RecordingStatus
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.OkAction
import tv.own.owntv.features.live.liveCategoryEntries
import tv.own.owntv.features.live.okAction
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val HEADER_DEBOUNCE_MS = 180L

/**
 * TV Guide in Mono design: debounced top live preview + programme header, compact Mono toolbar,
 * ruler + now-line, and fixed-geometry 2D EPG grid working cleanly in both `MonoShell` and `OwnTVShell`.
 */
@Composable
fun EpgScreen(
    modifier: Modifier = Modifier,
    onFullscreen: () -> Unit = {},
    onAddEpg: () -> Unit = {},
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onPlayChannel: (channel: ChannelEntity, channels: List<ChannelEntity>, key: LiveKey) -> Unit,
    onPlayCatchup: (channel: ChannelEntity, programme: EpgProgrammeEntity) -> Unit,
    previewEnabled: Boolean = true,
    liveMode: Boolean = false,
    onListView: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
) {
    val vm: EpgViewModel = koinViewModel()
    val liveVm: LiveViewModel = koinViewModel()
    val state by vm.state.collectAsStateWithLifecycle()
    val liveNow by produceState(initialValue = System.currentTimeMillis()) {
        while (true) { delay(30_000L); value = System.currentTimeMillis() }
    }
    val query by vm.query.collectAsStateWithLifecycle()
    val matching by vm.matching.collectAsStateWithLifecycle()
    val review by vm.review.collectAsStateWithLifecycle()
    val matchSummary by vm.matchSummary.collectAsStateWithLifecycle()
    val sortGuide by vm.sortGuide.collectAsStateWithLifecycle()
    val categoryFilter by vm.categoryFilter.collectAsStateWithLifecycle()
    val guideWidthShares by vm.guideWidthShares.collectAsStateWithLifecycle()
    val catchupPlayer by vm.catchupPlayer.collectAsStateWithLifecycle()
    val recordingRows by vm.recordingRows.collectAsStateWithLifecycle()
    val reminderRows by vm.reminderRows.collectAsStateWithLifecycle()
    val leadMinutes by vm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val railItems = liveVm.railItems.collectAsStateWithLifecycle().value.let { all -> remember(all) { all.filterNot { it.sealed } } }
    val liveSelected by liveVm.selectedKey.collectAsStateWithLifecycle()
    val playlistMarks by liveVm.playlistMarks.collectAsStateWithLifecycle()
    val livePreviewSetting by liveVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val showChannelNumbers by liveVm.showChannelNumbers.collectAsStateWithLifecycle()
    val previewChannel by liveVm.previewChannel.collectAsStateWithLifecycle()
    val previewArmed by liveVm.previewArmed.collectAsStateWithLifecycle()
    val guidePreview by vm.guidePreview.collectAsStateWithLifecycle()
    val previewOnOk by vm.guidePreviewOnOk.collectAsStateWithLifecycle()
    val paneChannel by liveVm.paneChannel.collectAsStateWithLifecycle()
    val followsLive by liveVm.guideFollowsLive.collectAsStateWithLifecycle()
    val categoryKey: LiveKey? = if (liveMode) liveSelected.takeUnless { it == LiveKey.All } else categoryFilter
    val effectivePreview = previewEnabled && livePreviewSetting && guidePreview

    EpgScreenLifecycleEffects(vm, liveVm, liveMode, liveSelected, restoreFocus, guidePreview, previewEnabled, previewChannel, effectivePreview, previewArmed, previewOnOk)

    val okPreviews: (ChannelEntity) -> Boolean = { ch ->
        okAction(previewOnOk, effectivePreview, paneChannel?.id?.takeIf { previewArmed }, ch.id) == OkAction.PREVIEW
    }
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val rowListState = rememberLazyListState()
    val ppm = with(density) { GuideGridDefaults.PxPerMin.toPx() }
    var timelinePx by remember { mutableIntStateOf(0) }
    var scrollPx by remember { mutableIntStateOf(0) }
    val readScrollPx = remember { { scrollPx } }
    fun pxAt(t: Long): Float = (t - state.windowStart) / 60_000f * ppm
    fun maxScroll(): Int = (pxAt(state.windowEnd) - timelinePx).toInt().coerceAtLeast(0)
    fun timeAt(px: Float): Long = state.windowStart + (px / ppm * 60_000f).toLong()
    fun showTime(t: Long) { scrollPx = (pxAt(t) - timelinePx * 3f / 8f).toInt().coerceIn(0, maxScroll()) }
    LaunchedEffect(state.windowStart, timelinePx, state.channels.isNotEmpty()) {
        if (timelinePx > 0 && state.channels.isNotEmpty()) showTime(System.currentTimeMillis())
    }

    val rowRequesters = remember { HashMap<Int, FocusRequester>() }
    fun rowFocus(i: Int): FocusRequester = rowRequesters.getOrPut(i) { FocusRequester() }
    var focusedRow by remember { mutableIntStateOf(0) }
    var gridHasFocus by remember { mutableStateOf(false) }
    var cursorTime by remember { mutableLongStateOf(0L) }
    var inCellMode by remember { mutableStateOf(false) }
    BackHandler(enabled = inCellMode && gridHasFocus) { inCellMode = false }
    var selected by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity?>?>(null) }
    var debouncedSelected by remember { mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity?>?>(null) }
    LaunchedEffect(selected) {
        if (debouncedSelected == null || selected == null) debouncedSelected = selected
        else { delay(HEADER_DEBOUNCE_MS); debouncedSelected = selected }
    }

    var stepTarget by remember { mutableStateOf<Int?>(null) }
    var stepJob by remember { mutableStateOf<Job?>(null) }
    fun stepTo(i: Int) {
        stepTarget = i
        stepJob?.cancel()
        stepJob = scope.launch { stepGuideRow(rowListState, i, ::rowFocus); stepTarget = null }
    }
    fun focusGrid(row: Int = focusedRow) {
        val i = row.coerceIn(0, (state.channels.size - 1).coerceAtLeast(0))
        scope.launch { focusGuideRow(rowListState, i, ::rowFocus) }
    }
    LaunchedEffect(cursorTime, timelinePx) {
        if (!gridHasFocus || timelinePx <= 0 || cursorTime <= 0L) return@LaunchedEffect
        val x = pxAt(cursorTime)
        val margin = GuideGridDefaults.SlotMin * ppm
        when {
            x < scrollPx + margin -> scrollPx = (x - margin).toInt().coerceIn(0, maxScroll())
            x > scrollPx + timelinePx - margin -> scrollPx = (x - timelinePx + margin).toInt().coerceIn(0, maxScroll())
        }
    }

    EpgRestoreFocusEffect(vm, liveVm, restoreFocus, state, previewChannel, previewEnabled, liveMode, categoryKey, { focusedRow = it }, ::focusGrid, onRestored)
    val overlay = remember { EpgOverlayState() }
    EpgOverlayFocusEffect(overlay.hasAnyModal(review.isNotEmpty()), gridHasFocus, overlay, ::focusGrid) { inCellMode = false }
    LaunchedEffect(matchSummary, review.isEmpty()) { if (matchSummary != null && review.isEmpty()) { delay(8_000); vm.clearSummary() } }

    val watch: (ChannelEntity) -> Unit = { ch -> vm.noteChannelTuned(ch); onPlayChannel(ch, state.channels, categoryKey ?: LiveKey.All) }
    val playFromStart: (ChannelEntity, EpgProgrammeEntity) -> Unit = { ch, p ->
        when (catchupPlayer) {
            SettingsRepository.CatchupPlayer.ASK -> overlay.askPlayerFor = ch to p
            SettingsRepository.CatchupPlayer.INTERNAL -> { vm.noteChannelTuned(ch); onPlayCatchup(ch, p) }
            SettingsRepository.CatchupPlayer.EXTERNAL -> { vm.noteChannelTuned(ch); vm.playCatchupExternal(ch, p) }
        }
    }
    val onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit = { ch, p ->
        val now = System.currentTimeMillis()
        if (p != null && p.stopMs <= now && vm.canCatchup(ch, p, now)) playFromStart(ch, p) else watch(ch)
    }

    val (entries, groupsHeading) = liveCategoryEntries(railItems, emptyMap())
    val categoryLabel = entries.firstOrNull { it.item.key == (categoryKey ?: LiveKey.All) }?.label
        ?: stringResource(R.string.content_category_all_channels)
    val prefix = categoryLabel.takeIf { categoryKey is LiveKey.Folder || categoryKey is LiveKey.Custom }
    fun rowName(ch: ChannelEntity): String {
        val name = ProviderTags.parse(ch.name).name
        val rest = prefix?.let { p -> name.takeIf { it.startsWith("$p ", ignoreCase = true) }?.substring(p.length)?.trim() }
        return rest?.takeIf { it.isNotEmpty() } ?: name
    }
    val remindersByChannel = remember(reminderRows) { reminderRows.groupBy({ it.channelId }, { it.startMs }).mapValues { it.value.toSet() } }
    val recordingsByChannel = remember(recordingRows) {
        recordingRows.filter { it.status != RecordingStatus.CANCELLED }.groupBy({ it.channelId }, { it.programmeStartMs }).mapValues { it.value.toSet() }
    }

    val dayTool = remember { FocusRequester() }
    val categoryTool = remember { FocusRequester() }
    val orderTool = remember { FocusRequester() }
    val searchFocus = remember { FocusRequester() }
    val sheetFocus = remember { FocusRequester() }
    val catListState = rememberLazyListState()

    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke {
            state.channels.isNotEmpty() && runCatching { rowFocus(focusedRow.coerceIn(0, state.channels.size - 1)).requestFocus() }.getOrDefault(false)
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    BackHandler(enabled = overlay.sheetOpen) { overlay.sheetOpen = false; runCatching { categoryTool.requestFocus() } }
    LaunchedEffect(overlay.sheetOpen) { if (overlay.sheetOpen) { withFrameNanos { }; runCatching { sheetFocus.requestFocus() } } else overlay.sheetHadFocus = false }
    LaunchedEffect(overlay.searchOpen) { if (overlay.searchOpen) { withFrameNanos { }; runCatching { searchFocus.requestFocus() } } }

    val spacing = MonoThemeTokens.spacing
    val safeH = spacing.tvSafeHorizontal
    BoxWithConstraints(
        modifier.fillMaxSize().focusProperties {
            onEnter = {
                if (state.channels.isNotEmpty() && !(overlay.searchOpen && !overlay.searchHadFocus)) {
                    runCatching { rowFocus(focusedRow.coerceIn(0, state.channels.size - 1)).requestFocus() }
                }
            }
        }.focusGroup(),
    ) {
        val labelW = guideWidthShares?.let { (maxWidth - safeH * 2) * (it.channels / 100f) } ?: (maxWidth * GuideGridDefaults.ChannelColShare).coerceIn(190.dp, 260.dp)
        val timelineW = (maxWidth - safeH * 2 - labelW).coerceAtLeast(240.dp)
        LaunchedEffect(timelineW) { timelinePx = with(density) { timelineW.roundToPx() } }

        val top = debouncedSelected ?: state.channels.getOrNull(focusedRow)?.let { ch -> ch to programmeAt(vm.cachedProgrammes(ch), liveNow) }
        val full by produceState<EpgProgrammeEntity?>(null, top?.second?.id) {
            value = top?.second?.id?.takeIf { it > 0 }?.let { vm.programmeFull(it) }
        }
        val viewDay by remember { derivedStateOf { localMidnight(timeAt(scrollPx + timelinePx * 3f / 8f)) } }

        Column(Modifier.fillMaxSize().padding(start = safeH, end = safeH, top = belowShellTop(spacing.tvSafeVertical, spacing.tvSafeVertical))) {
            val videoChannel = if (effectivePreview) previewChannel ?: top?.first else top?.first
            GuideTopPreview(
                videoChannel, top?.first, full ?: top?.second,
                videoChannel?.let { ch -> programmeAt(vm.cachedProgrammes(ch), liveNow)?.takeIf { liveNow < it.stopMs }?.title },
                showChannelNumbers, liveVm.previewEngine, effectivePreview && previewArmed, liveNow, inCellMode && gridHasFocus,
            )
            GuideToolbar(
                liveMode, viewDay, categoryLabel, sortGuide, query, overlay.searchOpen, searchFocus, dayTool, categoryTool, orderTool,
                matching, matchSummary, review.isEmpty(),
                onOpenDay = { overlay.returnTo = { runCatching { dayTool.requestFocus() } }; overlay.dayOpen = true },
                onJumpNow = { showTime(System.currentTimeMillis()); cursorTime = System.currentTimeMillis() },
                onOpenCategories = { overlay.sheetOpen = true },
                onOpenOrder = { overlay.returnTo = { runCatching { orderTool.requestFocus() } }; overlay.orderOpen = true },
                onQueryChange = vm::setQuery,
                onOpenSearch = { overlay.searchOpen = true },
                onSearchFocusChange = { hasFocus ->
                    if (hasFocus) overlay.searchHadFocus = true
                    else if (overlay.searchHadFocus && query.isEmpty()) { overlay.searchHadFocus = false; overlay.searchOpen = false }
                },
                onListView = onListView,
                onAutoMatch = vm::autoMatchEpg,
                modifier = Modifier.padding(top = spacing.md),
            )
            EpgGridBody(
                vm, liveVm, state, rowListState, labelW, timelineW, showChannelNumbers, liveNow, readScrollPx, ::pxAt, scrollPx,
                focusedRow, cursorTime, inCellMode, gridHasFocus, effectivePreview, previewOnOk, okPreviews, ::rowName,
                playlistMarks, recordingsByChannel, remindersByChannel, ::rowFocus, { stepTarget },
                { gridHasFocus = it }, { focusedRow = it }, { cursorTime = it }, { inCellMode = true },
                { selected = it }, ::stepTo, onOk,
                { ch, p -> overlay.returnTo = null; if (p != null) overlay.menuFor = ch to p else overlay.channelMenuFor = ch },
                { ch, p -> if (p != null) { overlay.returnTo = null; overlay.detailsFor = ch to p } },
                onAddEpg, Modifier.fillMaxWidth().weight(1f).padding(top = spacing.sm),
            )
        }
        if (overlay.sheetOpen) {
            EpgCategorySheet(
                vm, liveVm, railItems, groupsHeading, categoryKey, liveMode, followsLive, catListState, sheetFocus, overlay,
                onSelected = { overlay.sheetOpen = false; focusedRow = 0; scope.launch { runCatching { rowListState.scrollToItem(0) } }; focusGrid(0) },
                onNavigateRight = { overlay.sheetOpen = false; focusGrid() },
            )
        }
    }

    EpgScreenOverlays(
        vm, state, overlay, liveNow, showChannelNumbers, leadMinutes, sortGuide, guidePreview,
        review, matchSummary, watch, playFromStart, onPlayCatchup, ::timeAt, scrollPx, timelinePx, ::showTime,
    )
}

@Composable
private fun EpgScreenLifecycleEffects(
    vm: EpgViewModel, liveVm: LiveViewModel, liveMode: Boolean, liveSelected: LiveKey, restoreFocus: Boolean,
    guidePreview: Boolean, previewEnabled: Boolean, previewChannel: ChannelEntity?, effectivePreview: Boolean, previewArmed: Boolean, previewOnOk: Boolean,
) {
    LaunchedEffect(liveMode, liveSelected) { if (liveMode) vm.placeCategoryFilter(liveSelected) }
    LaunchedEffect(Unit) {
        if (!liveMode && !restoreFocus) vm.placeOpeningCategory({ liveVm.guideOpeningKey() }, { liveVm.completeRail() })
        vm.load()
    }
    LaunchedEffect(guidePreview) { if (!guidePreview && previewEnabled) liveVm.stopPreview() }
    LaunchedEffect(previewChannel?.id, effectivePreview, previewArmed) {
        if (!effectivePreview || !previewArmed) return@LaunchedEffect
        val ch = previewChannel ?: return@LaunchedEffect
        if (!previewOnOk) delay(700)
        liveVm.playPreview(ch)
    }
}

@Composable
private fun EpgRestoreFocusEffect(
    vm: EpgViewModel, liveVm: LiveViewModel, restoreFocus: Boolean, state: EpgViewModel.EpgState,
    previewChannel: ChannelEntity?, previewEnabled: Boolean, liveMode: Boolean, categoryKey: LiveKey?,
    onFocusedRow: (Int) -> Unit, onFocusGrid: (Int) -> Unit, onRestored: () -> Unit,
) {
    var categoryOpenedFor by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(restoreFocus, state.loading, state.channels) {
        if (!restoreFocus || state.loading) return@LaunchedEffect
        if (state.channels.isEmpty()) { vm.focusPlayingOnLoad = false; return@LaunchedEffect }
        val playing = previewChannel.takeIf { vm.focusPlayingOnLoad && previewEnabled }
        val playingIdx = playing?.let { ch -> state.channels.indexOfFirst { it.id == ch.id } } ?: -1
        if (playing != null && playingIdx < 0 && categoryOpenedFor != playing.id) {
            categoryOpenedFor = playing.id
            val key = liveVm.railKeyOf(playing)
            if (key != (categoryKey ?: LiveKey.All)) { if (liveMode) liveVm.show(key) else vm.placeCategoryFilter(key); return@LaunchedEffect }
        }
        vm.focusPlayingOnLoad = false; categoryOpenedFor = null
        val idx = if (playing != null && playingIdx >= 0) { vm.noteChannelTuned(playing); liveVm.onChannelFocused(playing); playingIdx }
        else vm.lastTunedChannelId?.let { id -> state.channels.indexOfFirst { it.id == id } }?.takeIf { it >= 0 } ?: 0
        onFocusedRow(idx); delay(80); onFocusGrid(idx); onRestored()
    }
}

@Composable
private fun EpgOverlayFocusEffect(
    anyOverlay: Boolean, gridHasFocus: Boolean, overlay: EpgOverlayState, focusGrid: () -> Unit, onExitCellMode: () -> Unit,
) {
    var hadOverlay by remember { mutableStateOf(false) }
    LaunchedEffect(anyOverlay) {
        if (anyOverlay) { hadOverlay = true; return@LaunchedEffect }
        if (!hadOverlay) return@LaunchedEffect
        hadOverlay = false; delay(60); (overlay.returnTo ?: { focusGrid() }).invoke()
    }
    LaunchedEffect(gridHasFocus, anyOverlay) { if (!gridHasFocus && !anyOverlay) onExitCellMode() }
}
