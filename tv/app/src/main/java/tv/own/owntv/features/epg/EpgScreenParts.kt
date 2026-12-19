package tv.own.owntv.features.epg

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.EpgMatchDialog
import tv.own.owntv.features.live.EpgOffsetDialog
import tv.own.owntv.features.live.LiveCategories
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.live.liveCategoryEntries
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.epg.formatChannelLabel
import tv.own.owntv.ui.shared.epg.formatTimeRangeLtr
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.shownColor
import kotlin.math.roundToInt

private const val ARCHIVE_ROW_VISIBLE_MS = 600L

internal class EpgOverlayState {
    var menuFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var detailsFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var channelMenuFor by mutableStateOf<ChannelEntity?>(null)
    var recordMenuFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var askPlayerFor by mutableStateOf<Pair<ChannelEntity, EpgProgrammeEntity>?>(null)
    var matchingChannel by mutableStateOf<ChannelEntity?>(null)
    var offsetChannel by mutableStateOf<ChannelEntity?>(null)
    var orderOpen by mutableStateOf(false)
    var dayOpen by mutableStateOf(false)
    var sheetOpen by mutableStateOf(false)
    var sheetHadFocus by mutableStateOf(false)
    var searchOpen by mutableStateOf(false)
    var searchHadFocus by mutableStateOf(false)
    var returnTo by mutableStateOf<(() -> Unit)?>(null)

    fun hasAnyModal(hasReview: Boolean): Boolean =
        menuFor != null || detailsFor != null || channelMenuFor != null || recordMenuFor != null ||
            askPlayerFor != null || matchingChannel != null || offsetChannel != null ||
            orderOpen || dayOpen || hasReview
}

internal suspend fun stepGuideRow(rowListState: LazyListState, i: Int, rowFocus: (Int) -> FocusRequester) {
    val info = rowListState.layoutInfo
    val row = info.visibleItemsInfo.firstOrNull { it.index == i }
    val step = ((info.visibleItemsInfo.firstOrNull()?.size ?: 0) + info.mainAxisItemSpacing).toFloat()
    val delta = when {
        row == null -> if (i > (info.visibleItemsInfo.lastOrNull()?.index ?: 0)) step else -step
        row.offset - step < info.viewportStartOffset -> row.offset - step - info.viewportStartOffset
        row.offset + row.size + step > info.viewportEndOffset -> row.offset + row.size + step - info.viewportEndOffset
        else -> 0f
    }
    if (delta != 0f) runCatching { rowListState.scrollBy(delta) }
    if (rowListState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { rowListState.scrollToItem(i) }
    withFrameNanos { }
    runCatching { rowFocus(i).requestFocus() }
}

internal suspend fun focusGuideRow(rowListState: LazyListState, i: Int, rowFocus: (Int) -> FocusRequester) {
    if (rowListState.layoutInfo.visibleItemsInfo.none { it.index == i }) runCatching { rowListState.scrollToItem(i) }
    withFrameNanos { }
    if (!runCatching { rowFocus(i).requestFocus() }.getOrDefault(false)) {
        withFrameNanos { }
        runCatching { rowFocus(i).requestFocus() }
    }
}

@Composable
internal fun EpgGridBody(
    vm: EpgViewModel,
    liveVm: LiveViewModel,
    state: EpgViewModel.EpgState,
    rowListState: LazyListState,
    labelW: Dp,
    timelineW: Dp,
    showChannelNumbers: Boolean,
    liveNow: Long,
    readScrollPx: () -> Int,
    pxAt: (Long) -> Float,
    scrollPx: Int,
    focusedRow: Int,
    cursorTime: Long,
    inCellMode: Boolean,
    gridHasFocus: Boolean,
    effectivePreview: Boolean,
    previewOnOk: Boolean,
    okPreviews: (ChannelEntity) -> Boolean,
    rowName: (ChannelEntity) -> String,
    playlistMarks: Map<Long, PlaylistMark>,
    recordingsByChannel: Map<Long, Set<Long>>,
    remindersByChannel: Map<Long, Set<Long>>,
    rowFocus: (Int) -> FocusRequester,
    stepTarget: () -> Int?,
    onGridFocusChanged: (Boolean) -> Unit,
    onFocusedRow: (Int) -> Unit,
    onCursor: (Long) -> Unit,
    onEnterCell: () -> Unit,
    onShow: (Pair<ChannelEntity, EpgProgrammeEntity?>) -> Unit,
    onStep: (Int) -> Unit,
    onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onDetails: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onAddEpg: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier) {
        when {
            state.loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { OwnTVSpinner(sizeDp = 36) }
            !state.hasEpgSources && state.channels.isEmpty() -> GuideEmpty(
                title = stringResource(R.string.content_epg_empty),
                body = stringResource(R.string.content_epg_add_description),
                action = stringResource(R.string.content_epg_add),
                icon = OwnTVIcon.ADD,
                onAction = onAddEpg,
            )
            state.channels.isEmpty() && state.message == EpgMessage.MismatchedIds -> GuideEmpty(
                title = stringResource(R.string.content_epg_no_guide),
                body = epgMessageText(EpgMessage.MismatchedIds),
                action = stringResource(R.string.content_epg_match_button),
                icon = OwnTVIcon.SPARKLE,
                onAction = vm::autoMatchEpg,
            )
            state.channels.isEmpty() -> GuideEmpty(title = state.message?.let { epgMessageText(it) } ?: stringResource(R.string.content_epg_no_guide))
            else -> EpgGridRows(
                vm, liveVm, state, rowListState, labelW, timelineW, showChannelNumbers, liveNow,
                readScrollPx, pxAt, scrollPx, focusedRow, cursorTime, inCellMode, gridHasFocus,
                effectivePreview, previewOnOk, okPreviews, rowName, playlistMarks,
                recordingsByChannel, remindersByChannel, rowFocus, stepTarget,
                onGridFocusChanged, onFocusedRow, onCursor, onEnterCell, onShow, onStep, onOk, onMenu, onDetails,
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun EpgGridRows(
    vm: EpgViewModel,
    liveVm: LiveViewModel,
    state: EpgViewModel.EpgState,
    rowListState: LazyListState,
    labelW: Dp,
    timelineW: Dp,
    showChannelNumbers: Boolean,
    liveNow: Long,
    readScrollPx: () -> Int,
    pxAt: (Long) -> Float,
    scrollPx: Int,
    focusedRow: Int,
    cursorTime: Long,
    inCellMode: Boolean,
    gridHasFocus: Boolean,
    effectivePreview: Boolean,
    previewOnOk: Boolean,
    okPreviews: (ChannelEntity) -> Boolean,
    rowName: (ChannelEntity) -> String,
    playlistMarks: Map<Long, PlaylistMark>,
    recordingsByChannel: Map<Long, Set<Long>>,
    remindersByChannel: Map<Long, Set<Long>>,
    rowFocus: (Int) -> FocusRequester,
    stepTarget: () -> Int?,
    onGridFocusChanged: (Boolean) -> Unit,
    onFocusedRow: (Int) -> Unit,
    onCursor: (Long) -> Unit,
    onEnterCell: () -> Unit,
    onShow: (Pair<ChannelEntity, EpgProgrammeEntity?>) -> Unit,
    onStep: (Int) -> Unit,
    onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onDetails: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
) {
    val density = LocalDensity.current
    val accent = MonoThemeTokens.colors.accent
    val numberWidth = if (!showChannelNumbers) 0.dp
    else maxOf(26f, (state.channels.maxOfOrNull { it.number?.toString()?.length ?: 0 } ?: 0) * 8.5f).dp
    GuideRuler(
        windowStart = state.windowStart, windowEnd = state.windowEnd, now = liveNow, scrollPx = readScrollPx,
        modifier = Modifier.padding(start = labelW).width(timelineW).height(26.dp),
    )
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        LazyColumn(
            state = rowListState,
            modifier = Modifier
                .padding(top = 30.dp)
                .fillMaxSize()
                .onFocusChanged { onGridFocusChanged(it.hasFocus) }
                .focusProperties { onEnter = { runCatching { rowFocus(focusedRow.coerceIn(0, state.channels.size - 1)).requestFocus() } } }
                .focusGroup(),
            verticalArrangement = Arrangement.spacedBy(GuideGridDefaults.RowGap),
            contentPadding = PaddingValues(bottom = 20.dp),
        ) {
            itemsIndexed(state.channels, key = { _, ch -> ch.id }, contentType = { _, _ -> "epg_row" }) { index, channel ->
                val focus = guideRowFocusArgs(index, focusedRow, cursorTime, inCellMode, gridHasFocus)
                if (channel.catchup) LaunchedEffect(channel.id) { delay(ARCHIVE_ROW_VISIBLE_MS); vm.requestArchiveGuide(channel) }
                GuideRow(
                    vm = vm, channel = channel, name = rowName(channel), dot = playlistMarks[channel.sourceId]?.shownColor,
                    labelWidth = labelW, numberWidth = numberWidth, showNumber = showChannelNumbers,
                    windowStart = state.windowStart, windowEnd = state.windowEnd, now = liveNow, scrollPx = readScrollPx,
                    focusRequester = rowFocus(index), selectedRow = focus.selectedRow, cursorTime = focus.cursorTime, cellMode = focus.cellMode,
                    onEnterCell = { onCursor(System.currentTimeMillis()); onEnterCell(); if (okPreviews(channel)) liveVm.onChannelFocused(channel) },
                    recordingStarts = recordingsByChannel[channel.id].orEmpty(),
                    reminderStarts = remindersByChannel[channel.id].orEmpty(),
                    onFocused = {
                        onFocusedRow(index)
                        if (cursorTime !in state.windowStart until state.windowEnd) onCursor(System.currentTimeMillis())
                        if (!effectivePreview || !previewOnOk) liveVm.onChannelFocused(channel)
                    },
                    onCursor = onCursor,
                    onShow = { p -> onShow(channel to p) },
                    onStep = { delta ->
                        val to = (stepTarget() ?: index) + delta
                        when { to < 0 -> false; to >= state.channels.size -> true; else -> { onStep(to); true } }
                    },
                    onOk = { p -> if (okPreviews(channel)) liveVm.onChannelFocused(channel) else onOk(channel, p) },
                    onMenu = { p -> onMenu(channel, p) },
                    onDetails = { p -> onDetails(channel, p) },
                )
            }
        }
    }
    if (liveNow in state.windowStart..state.windowEnd) {
        val timelinePxWidth = with(density) { timelineW.toPx() }
        Box(
            Modifier
                .padding(start = labelW - 1.dp, top = 26.dp)
                .offset { IntOffset((pxAt(liveNow) - scrollPx).roundToInt(), 0) }
                .graphicsLayer { val x = pxAt(liveNow) - scrollPx; alpha = if (x in 0f..timelinePxWidth) 1f else 0f }
                .width(2.dp)
                .fillMaxHeight()
                .guideNowLine(accent),
        )
    }
}

@Composable
internal fun EpgCategorySheet(
    vm: EpgViewModel,
    liveVm: LiveViewModel,
    railItems: List<LiveRailItem>,
    groupsHeading: String,
    categoryKey: LiveKey?,
    liveMode: Boolean,
    followsLive: Boolean,
    catListState: LazyListState,
    sheetFocus: FocusRequester,
    overlay: EpgOverlayState,
    onSelected: () -> Unit,
    onNavigateRight: () -> Unit,
) {
    val railCounts by liveVm.railCounts.collectAsStateWithLifecycle()
    val (sheetEntries, _) = liveCategoryEntries(railItems, railCounts)
    val spacing = MonoThemeTokens.spacing
    LiveCategories(
        searchQuery = vm.categoryQuery.collectAsStateWithLifecycle().value,
        onSearchQueryChange = vm::setCategoryQuery,
        entries = sheetEntries,
        selectedIndex = railItems.indexOfFirst { it.key == (categoryKey ?: LiveKey.All) }.coerceAtLeast(0),
        groupsHeading = groupsHeading,
        sheet = true,
        listState = catListState,
        onSelect = { idx ->
            railItems.getOrNull(idx)?.key?.let { key ->
                if (liveMode) liveVm.select(key)
                else { vm.selectCategoryFilter(key); if (followsLive) liveVm.select(key) }
            }
            onSelected()
        },
        onLongSelect = {},
        onNavigateRight = onNavigateRight,
        focusRequester = sheetFocus,
        sheetTitle = stringResource(R.string.content_epg_guide_category),
        sheetHint = stringResource(R.string.content_epg_category_hint),
        modifier = Modifier
            .padding(start = spacing.lg, top = spacing.lg, bottom = spacing.lg)
            .width(260.dp)
            .fillMaxHeight()
            .onFocusChanged {
                if (it.hasFocus) overlay.sheetHadFocus = true
                else if (overlay.sheetHadFocus && overlay.sheetOpen) overlay.sheetOpen = false
            },
    )
}

@Composable
internal fun EpgScreenOverlays(
    vm: EpgViewModel,
    state: EpgViewModel.EpgState,
    overlay: EpgOverlayState,
    liveNow: Long,
    showChannelNumbers: Boolean,
    leadMinutes: Int,
    sortGuide: SettingsRepository.GuideSort,
    guidePreview: Boolean,
    review: List<EpgViewModel.EpgMatchSuggestion>,
    matchSummary: EpgMatchSummary?,
    watch: (ChannelEntity) -> Unit,
    playFromStart: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    onPlayCatchup: (ChannelEntity, EpgProgrammeEntity) -> Unit,
    timeAt: (Float) -> Long,
    scrollPx: Int,
    timelinePx: Int,
    showTime: (Long) -> Unit,
) {
    val formatTime = rememberSystemTimeFormatter()
    overlay.menuFor?.let { (ch, p) ->
        val actions = guideProgrammeActions(vm, ch, p, liveNow, { watch(ch) }, { playFromStart(ch, p) }, { overlay.matchingChannel = ch }, { overlay.offsetChannel = ch })
        val subtitle = listOf(
            formatTimeRangeLtr(formatTime(p.startMs), formatTime(p.stopMs)),
            formatChannelLabel(ch.number, showChannelNumbers, ProviderTags.parse(ch.name).name, separator = " "),
        ).joinToString(" · ")
        GuideProgrammeMenu(p.title, subtitle, actions, leadMinutes, onDetails = { overlay.detailsFor = ch to p }, onDismiss = { overlay.menuFor = null })
    }
    overlay.detailsFor?.let { (ch, p) ->
        ProgrammeDayPage(vm, ch, showChannelNumbers, p.startMs, onWatch = { watch(ch) }, onPlayFromStart = { playFromStart(ch, it) }, onDismiss = { overlay.detailsFor = null })
    }
    overlay.recordMenuFor?.let { (ch, p) ->
        val actions = guideProgrammeActions(vm, ch, p, liveNow, { watch(ch) }, { playFromStart(ch, p) }, { overlay.matchingChannel = ch }, { overlay.offsetChannel = ch })
        GuideRecordMenu(p.title, actions) { overlay.recordMenuFor = null }
    }
    overlay.askPlayerFor?.let { (ch, p) ->
        GuideCatchupChooser(
            onInternal = { vm.noteChannelTuned(ch); onPlayCatchup(ch, p) },
            onExternal = { vm.noteChannelTuned(ch); vm.playCatchupExternal(ch, p) },
            onDismiss = { overlay.askPlayerFor = null },
        )
    }
    EpgSecondaryOverlays(vm, state, overlay, showChannelNumbers, sortGuide, guidePreview, review, matchSummary, watch, timeAt, scrollPx, timelinePx, showTime)
}

@Composable
private fun EpgSecondaryOverlays(
    vm: EpgViewModel,
    state: EpgViewModel.EpgState,
    overlay: EpgOverlayState,
    showChannelNumbers: Boolean,
    sortGuide: SettingsRepository.GuideSort,
    guidePreview: Boolean,
    review: List<EpgViewModel.EpgMatchSuggestion>,
    matchSummary: EpgMatchSummary?,
    watch: (ChannelEntity) -> Unit,
    timeAt: (Float) -> Long,
    scrollPx: Int,
    timelinePx: Int,
    showTime: (Long) -> Unit,
) {
    if (overlay.orderOpen) {
        val showEmpty by vm.showEmpty.collectAsStateWithLifecycle()
        GuideOrderMenu(sortGuide, vm::setGuideSort, showEmpty, vm::setShowEmpty, guidePreview, vm::setGuidePreview) { overlay.orderOpen = false }
    }
    overlay.channelMenuFor?.let { ch ->
        GuideChannelMenu(
            channel = ch,
            isFavorite = ch.id in vm.favoriteChannelIds.collectAsStateWithLifecycle().value,
            epgOffsetValue = vm.currentEpgShift(ch)?.let { liveEpgShiftLabel(it) } ?: stringResource(R.string.content_epg_offset_global_short),
            showNumber = showChannelNumbers,
            onWatch = { watch(ch) },
            onFavorite = { vm.toggleFavoriteChannel(ch) },
            onAutoMatch = { vm.autoMatchOne(ch) },
            onPickEpg = { overlay.matchingChannel = ch },
            onEpgOffset = { overlay.offsetChannel = ch },
            onDismiss = { overlay.channelMenuFor = null },
        )
    }
    if (overlay.dayOpen) {
        val days = remember(state.windowStart, state.windowEnd) {
            generateSequence(localMidnight(state.windowStart)) { localMidnight(it + 36L * 60 * 60 * 1000) }.takeWhile { it < state.windowEnd }.toList()
        }
        val currentDay by remember { derivedStateOf { localMidnight(timeAt(scrollPx + timelinePx * 3f / 8f)) } }
        GuideDayMenu(days, currentDay, { day -> val now = System.currentTimeMillis(); showTime(day + (now - localMidnight(now))) }) { overlay.dayOpen = false }
    }
    overlay.offsetChannel?.let { ch ->
        EpgOffsetDialog(ch.name, vm.currentEpgShift(ch), vm.globalEpgShift(), { vm.setEpgShift(ch, it) }) { overlay.offsetChannel = null }
    }
    overlay.matchingChannel?.let { ch ->
        EpgMatchDialog(ch.name, vm.currentEpgMatch(ch), { vm.availableEpgChannels(ch.name, it) }, { vm.setEpgMatch(ch, it); overlay.matchingChannel = null }, { vm.setEpgMatch(ch, null); overlay.matchingChannel = null }) { overlay.matchingChannel = null }
    }
    if (review.isNotEmpty()) {
        val includeLogos by vm.includeGuideLogos.collectAsStateWithLifecycle()
        val settingsVm: SettingsViewModel = koinViewModel()
        val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
        val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
        val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
        GuideReviewPopup(
            review, (matchSummary as? EpgMatchSummary.AutoMatched)?.applied, includeLogos, vm::setIncludeGuideLogos,
            vm::acceptSuggestion, vm::dismissSuggestion, vm::acceptAllSuggestions, vm::clearReview, vm::clearReview,
            chNavEnabled, chNavUpSkip, chNavDownSkip,
        )
    }
}
