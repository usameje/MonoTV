package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.format.rememberMinuteClock
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal enum class LiveShelfTab {
    ON_NOW,
    INFO,
    SCHEDULE,
}

/** Lightweight schedule slot for the Live TV `Schedule` bottom-shelf tab. */
data class HudScheduleItem(
    val id: Long,
    val title: String,
    val description: String?,
    val startMs: Long,
    val stopMs: Long,
    val canCatchup: Boolean,
)

/** Live EPG data and callbacks for the Apple TV+ bottom shelf (`On now` · `Info` · `Schedule`). */
data class HudLiveEpgShelfData(
    val channelName: String,
    val channelLogoUrl: String?,
    val nowNext: EpgNowNext?,
    val channelId: Long = 0L,
    val schedule: List<HudScheduleItem> = emptyList(),
    val scheduleLoading: Boolean = false,
    val onLoadSchedule: () -> Unit = {},
    val onFocusChannel: (Long) -> Unit = {},
    val onPickScheduleCatchup: ((Long) -> Unit)? = null,
    val onGoToLive: (() -> Unit)? = null,
)

private val LIVE_CARD_WIDTH = 188.dp
private val LIVE_CARD_HEIGHT = 104.dp
private val LIVE_CARD_GAP = 14.dp
private val LIVE_CARD_PROGRESS_BOTTOM_INSET = 10.dp
private val SHELF_BODY_MIN_HEIGHT = 160.dp

/**
 * Apple TV+ style Live TV bottom shelf with 3 borderless tab pills (`On now` · `Info` · `Schedule`),
 * zero sidebars, and clean D-pad focus:
 * - Default tab is `On now` with initial focus on the currently playing channel card.
 * - Pressing `Up` from cards moves focus to the active tab pill; pressing `Up` from any tab pill
 *   or pressing `Back` closes the shelf cleanly back to the Live HUD.
 */
@Composable
internal fun LiveEpgExpandedShelf(
    liveChannels: List<HudLiveChannelItem>,
    epgData: HudLiveEpgShelfData?,
    onPickChannel: (Long) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val defaultTab = if (liveChannels.isNotEmpty()) LiveShelfTab.ON_NOW else LiveShelfTab.INFO
    var selectedTab by remember { mutableStateOf(defaultTab) }
    val onNowTabFocus = remember { FocusRequester() }
    val infoTabFocus = remember { FocusRequester() }
    val scheduleTabFocus = remember { FocusRequester() }
    val onNowItemFocus = remember { FocusRequester() }
    val scheduleItemFocus = remember { FocusRequester() }

    fun tabFocusOf(tab: LiveShelfTab): FocusRequester = when (tab) {
        LiveShelfTab.ON_NOW -> onNowTabFocus
        LiveShelfTab.INFO -> infoTabFocus
        LiveShelfTab.SCHEDULE -> scheduleTabFocus
    }

    val activeChannelIdx = remember(liveChannels) {
        liveChannels.indexOfFirst { it.playing }.coerceAtLeast(0)
    }
    val channelIds = remember(liveChannels) { liveChannels.map { it.id } }
    var focusedChannelIdx by remember(channelIds) { mutableIntStateOf(activeChannelIdx) }
    val onNowListState = rememberLazyListState(initialFirstVisibleItemIndex = activeChannelIdx)
    val nowMs = rememberMinuteClock()
    val schedule = epgData?.schedule.orEmpty()
    val activeScheduleIdx = remember(schedule, nowMs) {
        activeScheduleIndex(schedule, nowMs)
    }
    val scheduleIds = remember(schedule) { schedule.map { it.id } }
    var focusedScheduleIdx by remember(scheduleIds) { mutableIntStateOf(activeScheduleIdx) }
    val scheduleListState = rememberLazyListState(initialFirstVisibleItemIndex = activeScheduleIdx)
    val scope = rememberCoroutineScope()

    BackHandler { onClose() }

    LaunchedEffect(Unit) {
        if (defaultTab == LiveShelfTab.ON_NOW && liveChannels.isNotEmpty()) {
            onNowListState.scrollToItem(activeChannelIdx.coerceIn(0, liveChannels.lastIndex))
            repeat(6) {
                withFrameNanos { }
                if (runCatching { onNowItemFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                delay(30)
            }
        } else {
            repeat(6) {
                withFrameNanos { }
                if (runCatching { tabFocusOf(defaultTab).requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                delay(30)
            }
        }
    }

    LaunchedEffect(epgData?.channelId) {
        epgData?.onLoadSchedule?.invoke()
    }

    LaunchedEffect(selectedTab, schedule.size) {
        if (selectedTab == LiveShelfTab.SCHEDULE && schedule.isNotEmpty()) {
            scheduleListState.scrollToItem(activeScheduleIdx.coerceIn(0, schedule.lastIndex))
        }
    }

    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(shelfBottomScrimBrush(palette))
            .padding(top = 40.dp, bottom = spacing.tvSafeVertical)
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        LiveShelfTabBar(
            selectedTab = selectedTab,
            tabFocusOf = ::tabFocusOf,
            onFocusTab = { selectedTab = it },
            onUpClose = onClose,
            onDownIntoTab = { tab ->
                when (tab) {
                    LiveShelfTab.ON_NOW -> if (liveChannels.isNotEmpty()) scope.launch {
                        onNowListState.focusItem(focusedChannelIdx.coerceIn(0, liveChannels.lastIndex), onNowItemFocus)
                    }
                    LiveShelfTab.SCHEDULE -> if (schedule.isNotEmpty()) scope.launch {
                        scheduleListState.focusItem(focusedScheduleIdx.coerceIn(0, schedule.lastIndex), scheduleItemFocus)
                    }
                    LiveShelfTab.INFO -> Unit
                }
            },
            modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
        )

        Box(Modifier.fillMaxWidth().heightIn(min = SHELF_BODY_MIN_HEIGHT)) {
            when (selectedTab) {
                LiveShelfTab.ON_NOW -> LiveOnNowTabContent(
                    liveChannels = liveChannels,
                    focusIdx = focusedChannelIdx.coerceIn(0, (liveChannels.size - 1).coerceAtLeast(0)),
                    listState = onNowListState,
                    initialFocus = onNowItemFocus,
                    onFocusedIndex = { focusedChannelIdx = it },
                    onFocusChannel = { epgData?.onFocusChannel?.invoke(it) },
                    onPickChannel = { id -> onPickChannel(id); onClose() },
                    onUpToTabs = { runCatching { onNowTabFocus.requestFocus() } },
                )
                LiveShelfTab.INFO -> LiveInfoTabContent(
                    epgData = epgData,
                    nowMs = nowMs,
                    modifier = Modifier.padding(horizontal = spacing.tvSafeHorizontal),
                )
                LiveShelfTab.SCHEDULE -> LiveScheduleTabContent(
                    schedule = schedule,
                    loading = epgData?.scheduleLoading == true,
                    focusIdx = focusedScheduleIdx.coerceIn(0, (schedule.size - 1).coerceAtLeast(0)),
                    nowMs = nowMs,
                    listState = scheduleListState,
                    initialFocus = scheduleItemFocus,
                    onFocusedIndex = { focusedScheduleIdx = it },
                    onPickCatchup = epgData?.onPickScheduleCatchup?.let { pick -> { id -> pick(id); onClose() } },
                    onPickLive = { epgData?.onGoToLive?.invoke(); onClose() },
                    onUpToTabs = { runCatching { scheduleTabFocus.requestFocus() } },
                )
            }
        }
    }
}

@Composable
private fun LiveShelfTabBar(
    selectedTab: LiveShelfTab,
    tabFocusOf: (LiveShelfTab) -> FocusRequester,
    onFocusTab: (LiveShelfTab) -> Unit,
    onUpClose: () -> Unit,
    onDownIntoTab: (LiveShelfTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LiveShelfTab.entries.forEach { tab ->
            LiveShelfTabPill(
                label = stringResource(tabLabelRes(tab)),
                selected = tab == selectedTab,
                onFocused = { onFocusTab(tab) },
                onClick = { onFocusTab(tab); onDownIntoTab(tab) },
                onUpClose = onUpClose,
                onDown = { onDownIntoTab(tab) },
                modifier = Modifier.focusRequester(tabFocusOf(tab)),
            )
        }
    }
}

private fun tabLabelRes(tab: LiveShelfTab): Int = when (tab) {
    LiveShelfTab.ON_NOW -> R.string.home_row_on_now
    LiveShelfTab.INFO -> R.string.player_tool_info
    LiveShelfTab.SCHEDULE -> R.string.player_live_tab_schedule
}

@Composable
private fun LiveShelfTabPill(
    label: String,
    selected: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onUpClose: () -> Unit,
    onDown: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> palette.focusFill
        selected -> palette.hudControlSurfaceActive
        else -> palette.hudControlSurface
    }
    val ink = when {
        focused -> palette.onFocus
        selected -> palette.ink
        else -> palette.inkSubtle
    }
    Box(
        modifier = modifier
            .heightIn(min = 34.dp)
            .clip(MonoThemeTokens.shapes.medium)
            .background(bg)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionUp -> { onUpClose(); true }
                    Key.DirectionDown -> { onDown(); true }
                    else -> false
                }
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = when {
                    focused -> FontWeight.Bold
                    selected -> FontWeight.SemiBold
                    else -> FontWeight.Medium
                },
            ),
            color = ink,
            maxLines = 1,
            textDirection = TextDirection.Content,
        )
    }
}

@Composable
private fun LiveOnNowTabContent(
    liveChannels: List<HudLiveChannelItem>,
    focusIdx: Int,
    listState: LazyListState,
    initialFocus: FocusRequester,
    onFocusedIndex: (Int) -> Unit,
    onFocusChannel: (Long) -> Unit,
    onPickChannel: (Long) -> Unit,
    onUpToTabs: () -> Unit,
) {
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    if (liveChannels.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = spacing.tvSafeHorizontal, vertical = 12.dp),
        ) {
            MonoText(
                text = stringResource(R.string.content_epg_no_guide),
                style = MonoThemeTokens.typography.body,
                color = palette.inkMuted,
                maxLines = 1,
                textDirection = TextDirection.Content,
            )
        }
        return
    }
    LazyRow(
        state = listState,
        contentPadding = PaddingValues(horizontal = spacing.tvSafeHorizontal),
        horizontalArrangement = Arrangement.spacedBy(LIVE_CARD_GAP),
        verticalAlignment = Alignment.Top,
        modifier = Modifier.onPreviewKeyEvent { e ->
            if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                onUpToTabs()
                true
            } else false
        },
    ) {
        itemsIndexed(liveChannels, key = { _, ch -> ch.id }) { idx, ch ->
            LiveChannelShelfCard(
                item = ch,
                onFocusedMissingEpg = { onFocusChannel(ch.id) },
                onClick = { onPickChannel(ch.id) },
                modifier = Modifier
                    .onFocusChanged { if (it.isFocused) onFocusedIndex(idx) }
                    .then(if (idx == focusIdx) Modifier.focusRequester(initialFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun LiveChannelShelfCard(
    item: HudLiveChannelItem,
    onFocusedMissingEpg: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val channelName = cleanLiveChannelTitle(item.name)
    val programme = item.programmeTitle
        ?.let(::cleanEpgProgrammeTitle)
        ?.takeIf { it.isNotBlank() && !it.equals(channelName, ignoreCase = true) }
    val typography = MonoThemeTokens.typography
    val metaHeight = with(LocalDensity.current) {
        typography.label.lineHeight.toDp() + typography.meta.lineHeight.toDp() + 4.dp
    }

    LaunchedEffect(focused, item.id, programme == null) {
        if (focused && programme == null) {
            delay(250)
            onFocusedMissingEpg()
        }
    }

    Column(
        modifier = modifier
            .width(LIVE_CARD_WIDTH)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        LiveChannelCardArt(
            item = item,
            focused = focused,
            modifier = Modifier.size(LIVE_CARD_WIDTH, LIVE_CARD_HEIGHT),
        )
        Column(
            modifier = Modifier.fillMaxWidth().height(metaHeight),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (item.playing) {
                    LivePulseDot(size = 10.dp)
                }
                MonoText(
                    text = channelName,
                    style = typography.label.copy(
                        fontWeight = if (focused || item.playing) FontWeight.Bold else FontWeight.Medium,
                    ),
                    color = if (focused || item.playing) palette.ink else palette.inkSubtle,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
            if (!programme.isNullOrBlank()) {
                MonoText(
                    text = programme,
                    style = typography.meta,
                    color = palette.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                )
            }
        }
    }
}

@Composable
private fun LiveChannelCardArt(
    item: HudLiveChannelItem,
    focused: Boolean,
    modifier: Modifier = Modifier,
) {
    val palette = PlayerHudTheme.palette
    val shape = MonoThemeTokens.shapes.medium
    val progress = item.progressFraction?.takeIf { it > 0f }
    Box(
        modifier = modifier
            .clip(shape)
            .background(palette.hudControlSurface)
            .then(if (focused) Modifier.border(2.5.dp, palette.focusFill, shape) else Modifier),
    ) {
        if (!item.logoUrl.isNullOrBlank()) {
            AsyncImage(
                model = item.logoUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 24.dp, end = 24.dp, top = 16.dp, bottom = 22.dp),
            )
        } else {
            val initials = cleanLiveChannelTitle(item.name).take(4).uppercase()
            MonoText(
                text = initials,
                style = MonoThemeTokens.typography.title.copy(fontWeight = FontWeight.Bold),
                color = palette.inkSubtle,
                maxLines = 1,
                textDirection = TextDirection.Content,
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 6.dp),
            )
        }
        if (progress != null) {
            MonoProgressBar(
                progress = progress,
                height = 3.dp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(
                        start = CardSizes.liveCardSidePadding,
                        end = CardSizes.liveCardSidePadding,
                        bottom = LIVE_CARD_PROGRESS_BOTTOM_INSET,
                    ),
            )
        }
    }
}
