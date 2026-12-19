package tv.own.owntv.features.epg

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.shell.LocalShellTop
import tv.own.owntv.player.LivePreviewEngine
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVSpinner
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.MonoInlineSearchField
import tv.own.owntv.ui.components.mono.MonoKeyHints
import tv.own.owntv.ui.components.mono.MonoToolPill
import tv.own.owntv.ui.shared.epg.formatChannelLabel
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoRadii
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Across a gap the cursor moves by half an hour, rather than leaping hours to the next programme. */
private const val GAP_STEP_MS = 30L * 60 * 1000

/** Cursor passed to rows that are not focused, so a cursor move does not recompose them. */
internal const val NO_CURSOR = -1L

internal data class GuideRowFocusArgs(val selectedRow: Boolean, val cursorTime: Long, val cellMode: Boolean)

internal fun guideRowFocusArgs(
    index: Int,
    focusedRow: Int,
    cursorTime: Long,
    inCellMode: Boolean,
    gridHasFocus: Boolean,
): GuideRowFocusArgs {
    val sel = index == focusedRow
    return GuideRowFocusArgs(
        selectedRow = gridHasFocus && sel,
        cursorTime = if (sel) cursorTime else NO_CURSOR,
        cellMode = sel && inCellMode,
    )
}

@Composable
internal fun epgMessageText(message: EpgMessage): String = when (message) {
    EpgMessage.CreateProfile -> stringResource(R.string.content_epg_create_profile)
    EpgMessage.AddPlaylist -> stringResource(R.string.content_epg_add_playlist)
    is EpgMessage.NoChannelsForQuery -> stringResource(R.string.content_epg_no_channels_query, message.query)
    EpgMessage.MismatchedIds -> stringResource(R.string.content_epg_mismatched_ids)
}

/** The one line an auto-match outcome reads as — beside the Guide's button, and in the shell's toast off it. */
@Composable
internal fun epgMatchSummaryText(summary: EpgMatchSummary): String = when (summary) {
    EpgMatchSummary.CatchupUnavailable -> stringResource(R.string.content_epg_catchup_unavailable)
    EpgMatchSummary.MatchedNoProgrammes -> stringResource(R.string.content_epg_matched_no_programmes)
    EpgMatchSummary.AddPlaylist -> stringResource(R.string.content_epg_add_playlist_first)
    EpgMatchSummary.NoData -> stringResource(R.string.content_epg_no_match_data)
    EpgMatchSummary.AllMatched -> stringResource(R.string.content_epg_all_matched)
    is EpgMatchSummary.NoMatch -> stringResource(R.string.content_epg_no_match, summary.channelName)
    is EpgMatchSummary.AutoMatched -> if (summary.review > 0) {
        stringResource(
            R.string.content_epg_auto_matched,
            pluralStringResource(R.plurals.content_epg_auto_matched_applied, summary.applied, summary.applied),
            pluralStringResource(R.plurals.content_epg_auto_matched_review, summary.review, summary.review),
        ).westernDigits()
    } else {
        pluralStringResource(R.plurals.content_epg_auto_matched_no_review, summary.applied, summary.applied).westernDigits()
    }
}

/** The programme on at [time] in a row, or null in a stretch with nothing on. */
internal fun programmeAt(progs: List<EpgProgrammeEntity>?, time: Long): EpgProgrammeEntity? =
    progs?.firstOrNull { time in it.startMs until it.stopMs }

/** Where ◀ ([dir] -1) or ▶ (+1) takes the cursor: programme by programme, half an hour across gaps. */
internal fun cursorStep(progs: List<EpgProgrammeEntity>, cursor: Long, dir: Int, windowStart: Long, windowEnd: Long): Long {
    val cur = programmeAt(progs, cursor)
    val target = if (dir > 0) {
        val from = cur?.stopMs ?: cursor
        val next = progs.firstOrNull { it.startMs >= from && it.startMs > cursor }
        when {
            cur != null && (next == null || next.startMs - cur.stopMs > GAP_STEP_MS) -> cur.stopMs
            cur != null -> next!!.startMs
            next != null && next.startMs - cursor <= GAP_STEP_MS -> next.startMs
            else -> cursor + GAP_STEP_MS
        }
    } else {
        val until = cur?.startMs ?: cursor
        val prev = progs.lastOrNull { it.stopMs <= until }
        when {
            cur != null && (prev == null || cur.startMs - prev.stopMs > GAP_STEP_MS) -> cur.startMs - GAP_STEP_MS
            cur != null -> prev!!.startMs
            prev != null && cursor - prev.stopMs <= GAP_STEP_MS -> prev.stopMs
            else -> cursor - GAP_STEP_MS
        }
    }
    return target.coerceIn(windowStart, windowEnd - 1)
}

/** Top header row: 16:9 live preview pane + debounced focused programme info + key hints. */
@Composable
internal fun GuideTopPreview(
    videoChannel: ChannelEntity?,
    topChannel: ChannelEntity?,
    shown: EpgProgrammeEntity?,
    nowTitle: String?,
    showChannelNumbers: Boolean,
    previewEngine: LivePreviewEngine,
    showVideo: Boolean,
    liveNow: Long,
    cellMode: Boolean,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier = modifier.fillMaxWidth().height(152.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.xl),
    ) {
        GuideVideo(
            channel = videoChannel,
            channelLine = videoChannel?.let { formatChannelLabel(it.number, showChannelNumbers, ProviderTags.parse(it.name).name) },
            nowTitle = nowTitle,
            previewEngine = previewEngine,
            showVideo = showVideo,
            modifier = Modifier.fillMaxHeight(),
        )
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (topChannel != null) {
                val chName = ProviderTags.parse(topChannel.name).name
                GuideProgrammeBlock(
                    eyebrow = shown?.let { programmeEyebrow(it, chName, liveNow) },
                    title = shown?.title ?: chName,
                    details = if (shown == null) stringResource(R.string.content_epg_no_programme) else programmeDetailsLine(shown),
                    synopsis = shown?.description,
                    modifier = Modifier.fillMaxWidth().padding(top = spacing.xs),
                )
            }
            Box(Modifier.align(Alignment.BottomEnd)) { GuideKeyHints(cellMode = cellMode) }
        }
    }
}

/** Single-line Guide toolbar: title, day picker, Now, Category, Order, Search, List view, Auto-match. */
@Composable
internal fun GuideToolbar(
    liveMode: Boolean,
    viewDay: Long,
    categoryLabel: String,
    sortGuide: SettingsRepository.GuideSort,
    query: String,
    searchOpen: Boolean,
    searchFocus: FocusRequester,
    dayTool: FocusRequester,
    categoryTool: FocusRequester,
    orderTool: FocusRequester,
    matching: Boolean,
    matchSummary: EpgMatchSummary?,
    reviewEmpty: Boolean,
    onOpenDay: () -> Unit,
    onJumpNow: () -> Unit,
    onOpenCategories: () -> Unit,
    onOpenOrder: () -> Unit,
    onQueryChange: (String) -> Unit,
    onOpenSearch: () -> Unit,
    onSearchFocusChange: (Boolean) -> Unit,
    onListView: () -> Unit,
    onAutoMatch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier = modifier.fillMaxWidth().height(40.dp),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = stringResource(if (liveMode) R.string.common_nav_live_tv else R.string.content_epg_title),
            style = MonoThemeTokens.typography.heading,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(end = spacing.xs),
        )
        MonoToolPill(
            icon = OwnTVIcon.CALENDAR,
            value = guideDayLabel(viewDay, dateToday = LocalShellTop.current != null),
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenDay,
            modifier = Modifier.focusRequester(dayTool),
        )
        MonoToolPill(text = stringResource(R.string.content_epg_now_short), icon = OwnTVIcon.NOW, onClick = onJumpNow)
        MonoToolPill(
            icon = OwnTVIcon.LIST,
            value = categoryLabel,
            valueAccent = true,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenCategories,
            modifier = Modifier.focusRequester(categoryTool).widthIn(max = 210.dp),
        )
        MonoToolPill(
            icon = OwnTVIcon.SORT,
            value = guideSortLabel(sortGuide),
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenOrder,
            modifier = Modifier.focusRequester(orderTool),
        )
        if (searchOpen || query.isNotEmpty()) {
            MonoInlineSearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.content_epg_search_hint).trimEnd('…'),
                height = 38.dp,
                modifier = Modifier.width(190.dp).focusRequester(searchFocus).onFocusChanged { onSearchFocusChange(it.hasFocus) },
            )
        } else {
            MonoToolPill(icon = OwnTVIcon.SEARCH, onClick = onOpenSearch)
        }
        if (liveMode) MonoToolPill(text = stringResource(R.string.content_live_list_view), icon = OwnTVIcon.LIST, onClick = onListView)
        Spacer(Modifier.weight(1f))
        matchSummary?.takeIf { reviewEmpty }?.let {
            MonoText(
                text = epgMatchSummaryText(it),
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(max = 280.dp),
            )
        }
        if (matching) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
                OwnTVSpinner(sizeDp = 16)
                MonoText(stringResource(R.string.content_epg_matching), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        } else {
            MonoToolPill(text = stringResource(R.string.content_epg_match_button), icon = OwnTVIcon.SPARKLE, onClick = onAutoMatch)
        }
    }
}

/** One guide row: channel label + fixed-geometry Canvas programme strip with 2D D-pad navigation. */
@Composable
internal fun GuideRow(
    vm: EpgViewModel,
    channel: ChannelEntity,
    name: String,
    dot: Color?,
    labelWidth: Dp,
    numberWidth: Dp,
    showNumber: Boolean,
    windowStart: Long,
    windowEnd: Long,
    now: Long,
    scrollPx: () -> Int,
    focusRequester: FocusRequester,
    selectedRow: Boolean,
    cursorTime: Long,
    cellMode: Boolean,
    onEnterCell: () -> Unit,
    recordingStarts: Set<Long>,
    reminderStarts: Set<Long>,
    onFocused: () -> Unit,
    onCursor: (Long) -> Unit,
    onShow: (EpgProgrammeEntity?) -> Unit,
    onStep: (Int) -> Boolean,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
) {
    val cacheRevision by vm.cacheRevision.collectAsStateWithLifecycle()
    val programmes by produceState(initialValue = vm.cachedProgrammes(channel), channel.id, windowStart, cacheRevision) {
        value = vm.cachedProgrammes(channel) ?: vm.programmesFor(channel)
        repeat(2) {
            if (value?.isNotEmpty() == true) return@produceState
            delay(3_000)
            value = vm.programmesFor(channel)
        }
    }
    var focused by remember { mutableStateOf(false) }
    var okDown by remember { mutableStateOf(false) }
    LaunchedEffect(focused, cursorTime, programmes) { if (focused) onShow(programmeAt(programmes, cursorTime)) }
    val rowSelected = focused && !cellMode
    val accent = MonoThemeTokens.colors.accent
    Row(Modifier.fillMaxWidth().height(GuideGridDefaults.RowHeight), verticalAlignment = Alignment.CenterVertically) {
        GuideChannelLabel(channel, name, dot, selected = selectedRow, numberWidth = numberWidth, showNumber = showNumber, modifier = Modifier.width(labelWidth))
        Box(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .focusRequester(focusRequester)
                .onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocused() }
                .guideRowKeys(
                    programmes = { programmes.orEmpty() },
                    cursorTime = cursorTime,
                    cellMode = cellMode,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    getOkDown = { okDown },
                    setOkDown = { okDown = it },
                    onEnterCell = onEnterCell,
                    onCursor = onCursor,
                    onStep = onStep,
                    onOk = onOk,
                    onMenu = onMenu,
                    onDetails = onDetails,
                )
                .focusable()
                .then(if (rowSelected) Modifier.drawRowFocusOutline(accent) else Modifier),
        ) {
            programmes?.let { progs ->
                val catchupIds = remember(progs, channel, now) {
                    progs.filter { vm.canCatchup(channel, it, now) }.mapTo(HashSet()) { it.id }
                }
                ProgrammeStripCanvas(
                    programmes = progs,
                    windowStart = windowStart,
                    windowEnd = windowEnd,
                    now = now,
                    focusTime = if (focused && cellMode) cursorTime else null,
                    catchupIds = catchupIds,
                    recordingStarts = recordingStarts,
                    reminderStarts = reminderStarts,
                    scrollPx = scrollPx,
                )
            }
        }
    }
}

private fun Modifier.drawRowFocusOutline(color: Color): Modifier = drawWithCache {
    val r = CornerRadius(MonoRadii.small.toPx())
    val stroke = Stroke(2.dp.toPx())
    onDrawWithContent {
        drawContent()
        drawRoundRect(color, cornerRadius = r, style = stroke)
    }
}

private fun Modifier.guideRowKeys(
    programmes: () -> List<EpgProgrammeEntity>,
    cursorTime: Long,
    cellMode: Boolean,
    windowStart: Long,
    windowEnd: Long,
    getOkDown: () -> Boolean,
    setOkDown: (Boolean) -> Unit,
    onEnterCell: () -> Unit,
    onCursor: (Long) -> Unit,
    onStep: (Int) -> Boolean,
    onOk: (EpgProgrammeEntity?) -> Unit,
    onMenu: (EpgProgrammeEntity?) -> Unit,
    onDetails: (EpgProgrammeEntity?) -> Unit,
): Modifier = onPreviewKeyEvent { e ->
    val progs = programmes()
    val down = e.type == KeyEventType.KeyDown
    when (e.key) {
        Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
            val repeat = e.nativeKeyEvent.repeatCount
            if (down && repeat == 0) setOkDown(true)
            else if (down && getOkDown()) { setOkDown(false); onMenu(programmeAt(progs, cursorTime)) }
            else if (!down && getOkDown()) { setOkDown(false); if (cellMode) onOk(programmeAt(progs, cursorTime)) else onEnterCell() }
            true
        }
        Key.Menu -> { if (down) onMenu(programmeAt(progs, cursorTime)); true }
        Key.Info -> { if (down) onDetails(programmeAt(progs, cursorTime)); true }
        Key.DirectionLeft -> if (!cellMode) false else {
            if (down) onCursor(cursorStep(progs, cursorTime, -1, windowStart, windowEnd))
            true
        }
        Key.DirectionRight -> {
            if (down && !cellMode) onEnterCell()
            else if (down) onCursor(cursorStep(progs, cursorTime, +1, windowStart, windowEnd))
            true
        }
        Key.DirectionUp -> if (down) onStep(-1) else true
        Key.DirectionDown -> if (down) onStep(+1) else true
        else -> false
    }
}

/** Empty EPG state using Mono [EmptyState] + primary [PillButton]. */
@Composable
internal fun GuideEmpty(
    title: String,
    body: String? = null,
    action: String? = null,
    icon: OwnTVIcon = OwnTVIcon.EPG,
    onAction: () -> Unit = {},
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            title = title,
            message = body.orEmpty(),
            icon = icon,
            actionLabel = action,
            onAction = onAction,
        )
    }
}

/** Contextual remote hints under the Guide programme header. */
@Composable
internal fun GuideKeyHints(cellMode: Boolean) {
    val hints = if (cellMode) {
        listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_watch),
            "◀ ▶" to stringResource(R.string.content_key_programmes),
            stringResource(R.string.common_back) to stringResource(R.string.content_key_channels),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
    } else {
        listOf(
            stringResource(R.string.common_ok) to stringResource(R.string.content_key_browse),
            "▲ ▼" to stringResource(R.string.content_key_channels),
            "◀" to stringResource(R.string.content_key_menu),
            stringResource(R.string.content_key_hold_ok) to stringResource(R.string.content_key_options),
        )
    }
    MonoKeyHints(hints)
}
