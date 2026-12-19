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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.paging.LoadState
import androidx.paging.compose.LazyPagingItems
import androidx.paging.compose.itemContentType
import androidx.paging.compose.itemKey
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.live.ProviderTags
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

/**
 * Compact unified Prime Video EPG grid (~84–85% width): slim 26dp category + time-axis header,
 * crisp 2dp now-line, immediate Paging-backed channel rows (5–6 visible), and discrete focused-row expansion.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MonoLiveEpgGrid(
    epgVm: EpgViewModel,
    channels: LazyPagingItems<ChannelEntity>,
    categoryTitle: String,
    windowStart: Long,
    windowEnd: Long,
    nowMs: Long,
    cursorMs: Long,
    scrollPx: Int,
    onTimelineWidthPx: (Int) -> Unit,
    listState: LazyListState,
    focusedRow: Int,
    gridHasFocus: Boolean,
    favoriteIds: Set<Long>,
    recordingStarts: Map<Long, Set<Long>>,
    reminderStarts: Map<Long, Set<Long>>,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    rowFocus: (Int) -> FocusRequester,
    onGridFocusChanged: (Boolean) -> Unit,
    onFocusedRowChanged: (Int, ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onCursorChange: (Long) -> Unit,
    onRequestTopBar: () -> Unit,
    onBackToRail: () -> Unit,
    onOk: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onMenu: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    onDetails: (ChannelEntity, EpgProgrammeEntity?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scope = rememberCoroutineScope()
    val readScrollPx = remember(scrollPx) { { scrollPx } }
    var stepTarget by remember { mutableStateOf<Int?>(null) }
    var stepJob by remember { mutableStateOf<Job?>(null) }

    fun stepTo(index: Int) {
        val count = channels.itemCount
        if (count == 0) return
        val clamped = index.coerceIn(0, count - 1)
        stepTarget = clamped
        stepJob?.cancel()
        stepJob = scope.launch {
            scrollAndFocusRow(listState, clamped, rowFocus)
            stepTarget = null
        }
    }

    BoxWithConstraints(modifier.fillMaxHeight()) {
        val timelineW = (maxWidth - MonoLiveMetrics.LogoColumnWidth - 4.dp).coerceAtLeast(200.dp)
        val timelinePx = with(density) { timelineW.roundToPx() }
        val ppm = monoPxPerMin(timelinePx.toFloat())
        LaunchedEffect(timelinePx) { onTimelineWidthPx(timelinePx) }

        Column(Modifier.fillMaxSize()) {
            MonoEpgHeaderStrip(
                categoryTitle = categoryTitle,
                windowStart = windowStart,
                windowEnd = windowEnd,
                nowMs = nowMs,
                ppm = ppm,
                scrollPx = readScrollPx,
                rtl = rtl,
            )
            Box(Modifier.fillMaxWidth().weight(1f)) {
                val empty = channels.itemCount == 0 && channels.loadState.refresh !is LoadState.Loading
                if (empty) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            title = stringResource(R.string.content_no_channels_here),
                            message = "",
                            icon = OwnTVIcon.LIVE_TV,
                        )
                    }
                } else {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
                        LazyColumn(
                            state = listState,
                            verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.RowGap),
                            contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .onFocusChanged { onGridFocusChanged(it.hasFocus) }
                                .focusProperties {
                                    onEnter = {
                                        if (channels.itemCount > 0) {
                                            val idx = focusedRow.coerceIn(0, channels.itemCount - 1)
                                            runCatching { rowFocus(idx).requestFocus() }
                                        }
                                    }
                                }
                                .chNavPaging(
                                    enabled = chNavEnabled,
                                    upSkip = chNavUpSkip,
                                    downSkip = chNavDownSkip,
                                    isFocused = { gridHasFocus },
                                    lastIndex = { channels.itemCount - 1 },
                                    currentTargetIndex = { focusedRow },
                                    onJumpToIndex = { idx -> stepTo(idx) },
                                )
                                .focusGroup(),
                        ) {
                            items(
                                count = channels.itemCount,
                                key = channels.itemKey { it.id },
                                contentType = channels.itemContentType { "mono_epg_row" },
                            ) { index ->
                                val channel = channels[index] ?: return@items
                                val cleanName = remember(channel.name) {
                                    ProviderTags.parse(channel.name).name.ifBlank { channel.name }
                                }
                                MonoLiveEpgRow(
                                    epgVm = epgVm,
                                    channel = channel,
                                    cleanName = cleanName,
                                    isFavorite = channel.id in favoriteIds,
                                    windowStart = windowStart,
                                    windowEnd = windowEnd,
                                    nowMs = nowMs,
                                    ppm = ppm,
                                    scrollPx = readScrollPx,
                                    focusRequester = rowFocus(index),
                                    isFocusedRow = gridHasFocus && index == focusedRow,
                                    cursorMs = if (index == focusedRow) cursorMs else nowMs,
                                    recordingStarts = recordingStarts[channel.id].orEmpty(),
                                    reminderStarts = reminderStarts[channel.id].orEmpty(),
                                    onFocused = { prog -> onFocusedRowChanged(index, channel, prog) },
                                    onStepRow = { delta ->
                                        val next = (stepTarget ?: index) + delta
                                        when {
                                            next < 0 -> { onRequestTopBar(); true }
                                            next >= channels.itemCount -> true
                                            else -> { stepTo(next); true }
                                        }
                                    },
                                    onStepTime = { progs, dir ->
                                        onCursorChange(monoCursorStep(progs, cursorMs, dir, windowStart, windowEnd))
                                    },
                                    onBackToRail = onBackToRail,
                                    onOk = { prog -> onOk(channel, prog) },
                                    onMenu = { prog -> onMenu(channel, prog) },
                                    onDetails = { prog -> onDetails(channel, prog) },
                                )
                            }
                        }
                    }
                    MonoNowLineOverlay(
                        windowStart = windowStart,
                        windowEnd = windowEnd,
                        nowMs = nowMs,
                        scrollPx = scrollPx,
                        ppm = ppm,
                        timelinePx = timelinePx,
                        rtl = rtl,
                    )
                }
            }
        }
    }
}

@Composable
private fun MonoEpgHeaderStrip(
    categoryTitle: String,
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
        MonoText(
            text = categoryTitle,
            style = MonoThemeTokens.typography.meta.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.Medium,
            ),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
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
    scrollPx: Int,
    ppm: Float,
    timelinePx: Int,
    rtl: Boolean,
) {
    if (nowMs !in windowStart..windowEnd || timelinePx <= 0) return
    val accent = MonoThemeTokens.colors.accent
    val rawOffset = ((nowMs - windowStart) / 60_000f * ppm - scrollPx)
    val visible = rawOffset in 0f..timelinePx.toFloat()
    // Modifier.offset moves along the layout's Start→End axis, mirroring RTL automatically.
    val xPx = rawOffset.roundToInt()
    Box(
        Modifier
            .padding(start = MonoLiveMetrics.LogoColumnWidth + 3.dp)
            .offset { IntOffset(xPx, 0) }
            .graphicsLayer { alpha = if (visible) 1f else 0f }
            .width(2.dp)
            .fillMaxHeight()
            .drawBehind {
                val w = 1.8.dp.toPx()
                drawRoundRect(accent, cornerRadius = CornerRadius(w / 2f))
            },
    )
}

internal suspend fun scrollAndFocusRow(
    listState: LazyListState,
    index: Int,
    rowFocus: (Int) -> FocusRequester,
) {
    val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == index }
    if (!visible) runCatching { listState.scrollToItem(index) }
    withFrameNanos { }
    if (!runCatching { rowFocus(index).requestFocus() }.getOrDefault(false)) {
        runCatching { listState.scrollToItem(index) }
        withFrameNanos { }
        runCatching { rowFocus(index).requestFocus() }
    }
}
