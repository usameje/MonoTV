package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.relativeLastWatchedLabel
import tv.own.owntv.features.live.LiveStageRow
import tv.own.owntv.features.live.rememberMinuteClock
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.MonoKeyHints
import tv.own.owntv.ui.shared.epg.formatChannelNumber
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark

private val VideoScrimColor = Color(0xFF050709)

/**
 * In-player channel list overlay in Mono design: directional dark scrim over video (zero blur) +
 * near-opaque Mono panel on the start or end edge, preserving CH±, zapping, history, and categories.
 */
@Composable
fun ChannelListOverlay(
    channels: List<ChannelEntity>,
    currentId: Long?,
    onSelect: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    nowProgrammes: Map<Long, XtEpgEntry> = emptyMap(),
    nowPlaying: Map<Long, String> = emptyMap(),
    favoriteIds: Set<Long> = emptySet(),
    playlistMarks: Map<Long, PlaylistMark> = emptyMap(),
    title: String? = null,
    alignEnd: Boolean = false,
    showNumbers: Boolean = true,
    watchedAt: Map<Long, Long>? = null,
    onOpenCategories: (() -> Unit)? = null,
    onMinute: (List<ChannelEntity>) -> Unit = {},
) {
    val history = watchedAt != null
    val playingIndex = remember(channels, currentId) { channels.indexOfFirst { it.id == currentId } }
    val currentIndex = remember(channels, playingIndex, history) {
        if (history && playingIndex == 0 && channels.size > 1) 1 else playingIndex.coerceAtLeast(0)
    }
    BackHandler { onDismiss() }

    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val scrimOnRight = alignEnd xor rtl
    val scrimStops = if (scrimOnRight) {
        arrayOf(0.35f to Color.Transparent, 0.62f to VideoScrimColor.copy(alpha = 0.50f), 1f to VideoScrimColor.copy(alpha = 0.80f))
    } else {
        arrayOf(0f to VideoScrimColor.copy(alpha = 0.80f), 0.38f to VideoScrimColor.copy(alpha = 0.50f), 0.65f to Color.Transparent)
    }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(*scrimStops))) {
        ChannelListPanel(
            channels = channels,
            currentId = currentId,
            entryIndex = currentIndex,
            onSelect = onSelect,
            nowProgrammes = nowProgrammes,
            nowPlaying = nowPlaying,
            favoriteIds = favoriteIds,
            playlistMarks = playlistMarks,
            title = title,
            showNumbers = showNumbers,
            watchedAt = watchedAt,
            onMinute = onMinute,
            outward = if (alignEnd) HorizontalDirection.END else HorizontalDirection.START,
            onOutward = if (!alignEnd && onOpenCategories != null) onOpenCategories else onDismiss,
            outwardHint = when {
                onOpenCategories != null -> (if (alignEnd) "▶" else "◀") to stringResource(R.string.content_category_browser_title)
                alignEnd -> "▶" to stringResource(R.string.content_close)
                else -> null
            },
            modifier = Modifier
                .align(if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = spacing.lg, vertical = spacing.lg)
                .fillMaxHeight()
                .width(if (history) 430.dp else 400.dp),
        )
    }
}

/** Shared Mono channel list panel used by [ChannelListOverlay] and [ChannelBrowserOverlay]. */
@Composable
internal fun ChannelListPanel(
    channels: List<ChannelEntity>,
    currentId: Long?,
    entryIndex: Int,
    onSelect: (ChannelEntity) -> Unit,
    outward: HorizontalDirection,
    onOutward: () -> Unit,
    outwardHint: Pair<String, String>?,
    modifier: Modifier = Modifier,
    nowProgrammes: Map<Long, XtEpgEntry> = emptyMap(),
    nowPlaying: Map<Long, String> = emptyMap(),
    favoriteIds: Set<Long> = emptySet(),
    playlistMarks: Map<Long, PlaylistMark> = emptyMap(),
    title: String? = null,
    showNumbers: Boolean = true,
    watchedAt: Map<Long, Long>? = null,
    focusTarget: FocusRequester = remember { FocusRequester() },
    autoFocus: Boolean = true,
    onFocusChannel: (ChannelEntity) -> Unit = {},
    onMinute: (List<ChannelEntity>) -> Unit = {},
) {
    val layoutDirection = LocalLayoutDirection.current
    val history = watchedAt != null
    val playingIndex = remember(channels, currentId) { channels.indexOfFirst { it.id == currentId } }
    val listState = rememberLazyListState()
    var targetIndex by remember(channels, entryIndex) { mutableIntStateOf(entryIndex) }
    var focusedIndex by remember(channels, entryIndex) { mutableIntStateOf(entryIndex) }
    var listFocused by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val nowMs = rememberMinuteClock()
    val openedAt = remember { nowMs }
    LaunchedEffect(nowMs) {
        if (nowMs == openedAt) return@LaunchedEffect
        val onScreen = listState.layoutInfo.visibleItemsInfo.mapNotNull { channels.getOrNull(it.index) }
        if (onScreen.isNotEmpty()) onMinute(onScreen)
    }
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    LaunchedEffect(if (autoFocus) Unit else channels) {
        runCatching { listState.scrollToItem(entryIndex) }
        if (autoFocus) runCatching { focusTarget.requestFocus() }
    }

    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Column(
        modifier = modifier
            .background(colors.popupSurface, shapes.sheet)
            .border(1.dp, colors.popupBorder, shapes.sheet)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key.horizontalDirection(layoutDirection) == outward) {
                    onOutward(); true
                } else false
            }
            .padding(horizontal = spacing.md, vertical = spacing.lg),
    ) {
        ChannelListHeader(title, channels.size, channels.getOrNull(playingIndex), history, showNumbers)
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .onFocusChanged { listFocused = it.hasFocus }
                .chNavPaging(
                    enabled = chNavEnabled,
                    upSkip = chNavUpSkip,
                    downSkip = chNavDownSkip,
                    isFocused = { listFocused },
                    lastIndex = { channels.lastIndex },
                    currentTargetIndex = { focusedIndex },
                    onJumpToIndex = { idx ->
                        targetIndex = idx; scope.jumpLazyListTo(listState, idx) { focusTarget.requestFocus() }
                    },
                ),
            contentPadding = PaddingValues(vertical = spacing.xs),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(channels, key = { _, ch -> ch.id }, contentType = { _, _ -> "channel_overlay_row" }) { index, ch ->
                val isPlaying = index == playingIndex
                LiveStageRow(
                    nowMs = nowMs,
                    channel = ch,
                    name = ProviderTags.parse(ch.name),
                    now = nowProgrammes[ch.id],
                    nowTitle = nowPlaying[ch.id],
                    isFavorite = ch.id in favoriteIds,
                    showNumber = showNumbers,
                    mark = playlistMarks[ch.sourceId],
                    onFocus = { focusedIndex = index; onFocusChannel(ch) },
                    onClick = { onSelect(ch) },
                    onLongClick = {},
                    trailing = watchedAt?.let { times ->
                        { focused ->
                            val label = if (isPlaying) stringResource(R.string.shell_now_playing)
                            else times[ch.id]?.let { relativeLastWatchedLabel(it, nowMs).westernDigits() }.orEmpty()
                            MonoText(
                                text = label,
                                style = MonoThemeTokens.typography.meta.copy(fontWeight = if (isPlaying) FontWeight.SemiBold else FontWeight.Normal),
                                color = when {
                                    focused -> colors.onFocus
                                    isPlaying -> colors.accent
                                    else -> colors.onSurfaceMuted
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    },
                    modifier = Modifier
                        .then(if (isPlaying) Modifier.drawPlayingStartBar(colors.accent) else Modifier)
                        .then(if (index == targetIndex) Modifier.focusRequester(focusTarget) else Modifier),
                )
            }
        }
        MonoKeyHints(
            listOfNotNull(
                stringResource(R.string.common_ok) to stringResource(R.string.content_key_watch),
                outwardHint,
                "CH±" to stringResource(R.string.content_key_page),
                stringResource(R.string.common_back) to stringResource(R.string.content_close),
            ),
            modifier = Modifier.padding(start = spacing.sm, top = spacing.sm),
        )
    }
}

@Composable
private fun ChannelListHeader(
    title: String?,
    count: Int,
    playing: ChannelEntity?,
    history: Boolean,
    showNumbers: Boolean,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Row(
        Modifier.fillMaxWidth().padding(horizontal = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(spacing.xs), verticalAlignment = Alignment.CenterVertically) {
            MonoText(
                text = title ?: stringResource(R.string.content_channel_overlay_title),
                style = typography.heading,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f, fill = false),
            )
            MonoText(
                text = "· " + pluralStringResource(R.plurals.content_live_channel_count, count, count).westernDigits(),
                style = typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        MonoText(stringResource(R.string.common_nav_live_tv), style = typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    val subLine = when {
        history -> stringResource(R.string.content_history_overlay_hint)
        playing != null -> listOfNotNull(
            stringResource(R.string.shell_now_playing),
            playing.number?.takeIf { showNumbers }?.let { formatChannelNumber(it) },
            ProviderTags.parse(playing.name).name,
        ).joinToString(" · ")
        else -> null
    }
    if (subLine != null) {
        MonoText(
            text = subLine,
            style = typography.meta,
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.padding(start = spacing.sm, end = spacing.sm, top = 2.dp, bottom = spacing.sm),
        )
    }
}

private fun Modifier.drawPlayingStartBar(accent: Color): Modifier = drawBehind {
    val w = 3.dp.toPx()
    val inset = 12.dp.toPx()
    val h = (size.height - inset * 2).coerceAtLeast(8.dp.toPx())
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w - 2.dp.toPx() else 2.dp.toPx()
    drawRoundRect(accent, topLeft = Offset(x, (size.height - h) / 2f), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
}
