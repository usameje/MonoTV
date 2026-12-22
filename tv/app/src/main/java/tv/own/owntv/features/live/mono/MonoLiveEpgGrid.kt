package tv.own.owntv.features.live.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.format.rememberSystemTimeFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import kotlin.math.abs
import kotlin.math.roundToInt
import tv.own.owntv.features.live.LivePerf
import tv.own.owntv.features.live.LocalChannelNames

private val NO_STARTS = emptySet<Long>()

/** What the grid's rows do when a key is pressed; the page decides. */
@Immutable
internal class MonoGridActions(
    val onFocusedRow: (Int, ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onRequestTopBar: () -> Unit,
    val onBackToRail: () -> Unit,
    val onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    val onDetails: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
)

/** What a row shows besides its channel and guide, by channel id. */
@Immutable
internal class MonoRowMarks(val favorites: Set<Long>, val recordings: Map<Long, Set<Long>>, val reminders: Map<Long, Set<Long>>)

/** CH+/- in the grid and in the list, as set by the user. */
@Immutable
internal class MonoChPaging(val enabled: Boolean, val upSkip: Int, val downSkip: Int)

/** Moves focus from row to row; a held key continues from the row it is on its way to. */
@Stable
private class MonoGridStepper(private val rows: MonoLiveRows, private val focus: MonoGridFocus, private val scope: CoroutineScope) {
    private var target: Int? = null

    /** The next channel from [index] in [delta]'s direction; false past the end. */
    fun step(index: Int, delta: Int): Boolean {
        stepTo(rows.from((target ?: index) + delta, delta) ?: return false)
        return true
    }

    fun stepTo(index: Int) {
        val row = rows.nearest(index) ?: return
        val pressedAt = LivePerf.pressed()
        focus.step?.cancel()
        target = row
        focus.step = scope.launch {
            // The heading right above a channel comes into view with it.
            if (rows.headingAt(row - 1) != null && focus.list.firstVisibleItemIndex >= row) runCatching { focus.list.scrollToItem(row - 1) }
            scrollAndFocusRow(focus, row)
            target = null
            withFrameNanos { }
            LivePerf.focusStep(row, pressedAt)
        }.also { step -> step.invokeOnCompletion { if (it != null && focus.step === step) target = null } }
    }
}

/**
 * Compact unified Prime Video EPG grid (~84–85% width): slim 26dp category + time-axis header,
 * crisp 2dp now-line, immediate Paging-backed channel rows (5–6 visible), and discrete focused-row expansion.
 * [sealed]: the category is closed behind the PIN, so there is a lock instead of rows.
 */
@Composable
internal fun MonoLiveEpgGrid(
    epgVm: EpgViewModel,
    rows: MonoLiveRows,
    categoryTitle: CategoryLabel,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    focus: MonoGridFocus,
    sealed: Boolean,
    marks: MonoRowMarks,
    paging: MonoChPaging,
    actions: MonoGridActions,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val readScrollPx = remember(timeline) { { timeline.scrollPx } }
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val timelineW = (maxWidth - MonoLiveMetrics.LogoColumnWidth - 4.dp).coerceAtLeast(200.dp)
        val timelinePx = with(density) { timelineW.roundToPx() }
        val ppm = monoPxPerMin(timelinePx.toFloat())
        LaunchedEffect(timelinePx) { timeline.timelinePx = timelinePx }

        Column(Modifier.fillMaxSize()) {
            MonoEpgHeaderStrip(categoryTitle, timeline.windowStart, timeline.windowEnd, nowMs, ppm, readScrollPx, rtl)
            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (rows.count == 0 && rows.channels.loadState.refresh !is LoadState.Loading) {
                    MonoGridEmpty(sealed)
                } else {
                    MonoGridList(epgVm, rows, timeline, nowMs, ppm, readScrollPx, focus, marks, paging, actions)
                    MonoNowLineOverlay(timeline.windowStart, timeline.windowEnd, nowMs, readScrollPx, ppm, timelinePx, rtl)
                }
            }
        }
    }
}

@Composable
private fun MonoGridEmpty(sealed: Boolean) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(
            title = stringResource(if (sealed) R.string.content_category_locked_placeholder else R.string.content_no_channels_here),
            message = "",
            icon = if (sealed) OwnTVIcon.LOCK else OwnTVIcon.LIVE_TV,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonoGridList(
    epgVm: EpgViewModel,
    rows: MonoLiveRows,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    ppm: Float,
    scrollPx: () -> Int,
    focus: MonoGridFocus,
    marks: MonoRowMarks,
    paging: MonoChPaging,
    actions: MonoGridActions,
) {
    val channels = rows.channels
    val scope = rememberCoroutineScope()
    val stepper = remember(rows, focus) { MonoGridStepper(rows, focus, scope) }
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        LazyColumn(
            state = focus.list,
            verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.RowGap),
            contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
            modifier = Modifier
                .fillMaxSize()
                .onFocusChanged { focus.active = it.hasFocus }
                .focusProperties {
                    onEnter = { rows.nearest(focus.row)?.let { runCatching { focus.requester(it).requestFocus() } } }
                }
                .chNavPaging(
                    enabled = paging.enabled,
                    upSkip = paging.upSkip,
                    downSkip = paging.downSkip,
                    isFocused = { focus.active },
                    lastIndex = { channels.itemCount - 1 },
                    currentTargetIndex = { focus.row },
                    onJumpToIndex = { idx -> stepper.stepTo(idx) },
                )
                .focusGroup(),
        ) {
            items(
                count = channels.itemCount,
                key = channels.itemKey { it.id },
                contentType = channels.itemContentType { if (it.id in rows.headings) "mono_heading" else "mono_epg_row" },
            ) { index ->
                val channel = channels[index] ?: return@items
                val heading = rows.headings[channel.id]
                if (heading != null) MonoLiveHeadingRow(heading.title)
                else MonoGridItem(epgVm, index, channel, timeline, nowMs, ppm, scrollPx, focus, stepper, marks, actions)
            }
        }
    }
}

/** One channel's row. Only the row focus leaves and the one it reaches read a change of focus. */
@Composable
private fun MonoGridItem(
    epgVm: EpgViewModel,
    index: Int,
    channel: ChannelEntity,
    timeline: MonoLiveTimelineState,
    nowMs: Long,
    ppm: Float,
    scrollPx: () -> Int,
    focus: MonoGridFocus,
    stepper: MonoGridStepper,
    marks: MonoRowMarks,
    actions: MonoGridActions,
) {
    val names = LocalChannelNames.current
    val shown = remember(channel, names) { names.of(channel) }
    val isFocusedRow by remember(index, focus) { derivedStateOf { focus.isOn(index) } }
    MonoLiveEpgRow(
        epgVm = epgVm,
        channel = channel,
        cleanName = shown.name,
        quality = shown.quality,
        isFavorite = channel.id in marks.favorites,
        windowStart = timeline.windowStart,
        windowEnd = timeline.windowEnd,
        nowMs = nowMs,
        ppm = ppm,
        scrollPx = scrollPx,
        focusRequester = focus.requester(index),
        isFocusedRow = isFocusedRow,
        cursorMs = if (isFocusedRow) timeline.cursorMs else nowMs,
        recordingStarts = marks.recordings[channel.id] ?: NO_STARTS,
        reminderStarts = marks.reminders[channel.id] ?: NO_STARTS,
        onFocused = { prog -> actions.onFocusedRow(index, channel, prog) },
        onStepRow = { delta ->
            if (!stepper.step(index, delta) && delta < 0) actions.onRequestTopBar()
            true
        },
        onStepTime = { progs, dir -> timeline.step(progs, dir, System.currentTimeMillis()) },
        onBackToRail = actions.onBackToRail,
        onOk = { prog -> actions.onOk(channel, prog) },
        onMenu = { prog -> actions.onMenu(channel, prog) },
        onDetails = { prog -> actions.onDetails(channel, prog) },
    )
}

@Composable
private fun MonoEpgHeaderStrip(
    categoryTitle: CategoryLabel,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    ppm: Float,
    scrollPx: () -> Int,
    rtl: Boolean,
) {
    val colors = MonoThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(MonoLiveMetrics.HeaderHeight),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoCategoryName(
            label = categoryTitle,
            style = MonoThemeTokens.typography.meta.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.onBackground,
            detailColor = colors.onSurfaceMuted,
            modifier = Modifier.width(MonoLiveMetrics.LogoColumnWidth).padding(horizontal = 4.dp),
        )
        MonoTimeRuler(
            windowStart = windowStart,
            windowEnd = windowEnd,
            nowMs = nowMs,
            ppm = ppm,
            scrollPx = scrollPx,
            rtl = rtl,
            modifier = Modifier.weight(1f).fillMaxHeight(),
        )
    }
}

@Composable
private fun MonoTimeRuler(
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    ppm: Float,
    scrollPx: () -> Int,
    rtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val formatTime = rememberSystemTimeFormatter()
    val colors = MonoThemeTokens.colors
    val slotMs = MonoLiveMetrics.SlotMinutes * 60_000L
    val first = windowStart + (slotMs - windowStart % slotMs) % slotMs
    val ticks = remember(windowStart, windowEnd, nowMs) {
        generateSequence(first) { it + slotMs }
            .takeWhile { it < windowEnd }
            .filter { abs(it - nowMs) > 12 * 60_000L }
            .toList()
    }
    val nowIn = nowMs in windowStart..windowEnd
    val tickStyle = MonoThemeTokens.typography.meta.copy(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
    )
    Layout(
        modifier = modifier,
        content = {
            ticks.forEach { t ->
                MonoText(
                    text = formatTime(t).westernDigits(),
                    style = tickStyle,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
            if (nowIn) {
                MonoText(
                    text = formatTime(nowMs).westernDigits(),
                    style = tickStyle.copy(fontWeight = FontWeight.SemiBold),
                    color = colors.accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Ltr,
                )
            }
        },
    ) { measurables, constraints ->
        val scroll = scrollPx()
        val placeables = measurables.map { it.measure(Constraints()) }
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeables.forEachIndexed { i, pl ->
                val isNow = nowIn && i == placeables.lastIndex
                val t = if (isNow) nowMs else ticks[i]
                val rawX = ((t - windowStart) / 60_000f * ppm - scroll)
                val x = if (rtl) {
                    (constraints.maxWidth - rawX - if (isNow) pl.width / 2f else pl.width.toFloat()).roundToInt()
                } else {
                    (rawX - if (isNow) pl.width / 2f else 0f).roundToInt()
                }
                if (x + pl.width < 0 || x > constraints.maxWidth) return@forEachIndexed
                val y = ((constraints.maxHeight - pl.height) / 2).coerceAtLeast(0)
                pl.place(IntOffset(x, y))
            }
        }
    }
}

@Composable
private fun MonoNowLineOverlay(
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    scrollPx: () -> Int,
    ppm: Float,
    timelinePx: Int,
    rtl: Boolean,
) {
    if (nowMs !in windowStart..windowEnd || timelinePx <= 0) return
    val accent = MonoThemeTokens.colors.accent
    // Read where it is placed and drawn, so scrolling the time redraws the line alone.
    val rawOffset = { (nowMs - windowStart) / 60_000f * ppm - scrollPx() }
    Box(
        Modifier
            .padding(start = MonoLiveMetrics.LogoColumnWidth + 3.dp)
            // Moves along the layout's Start→End axis, mirroring RTL automatically.
            .offset { IntOffset(rawOffset().roundToInt(), 0) }
            .graphicsLayer { alpha = if (rawOffset() in 0f..timelinePx.toFloat()) 1f else 0f }
            .width(2.dp)
            .fillMaxHeight()
            .drawBehind {
                val w = 1.8.dp.toPx()
                drawRoundRect(accent, cornerRadius = CornerRadius(w / 2f))
            },
    )
}

/** Brings row [index] into view and focuses it; false when it did not take focus. */
internal suspend fun scrollAndFocusRow(grid: MonoGridFocus, index: Int): Boolean {
    fun ask() = runCatching { grid.requester(index).requestFocus() }.getOrDefault(false)
    val visible = grid.list.layoutInfo.visibleItemsInfo.any { it.index == index }
    if (!visible) grid.list.scrollToItem(index)
    withFrameNanos { }
    if (ask()) return true
    grid.list.scrollToItem(index)
    withFrameNanos { }
    return ask()
}
