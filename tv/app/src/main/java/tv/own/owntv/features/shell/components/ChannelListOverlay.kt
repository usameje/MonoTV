package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.relativeLastWatchedLabel
import tv.own.owntv.features.live.rememberMinuteClock
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.shared.components.MonoProgressBar
import tv.own.owntv.ui.shared.epg.formatChannelNumber
import tv.own.owntv.ui.shared.epg.programmeProgress
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark

private val VideoScrimColor = Color(0xFF050709)

/**
 * Compact Prime TV in-player channel list overlay: directional dark scrim over video (zero blur) +
 * near-opaque Mono panel with 50dp rows, 13sp titles, and zero giant quality/badge pills.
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
        arrayOf(0.40f to Color.Transparent, 0.66f to VideoScrimColor.copy(alpha = 0.50f), 1f to VideoScrimColor.copy(alpha = 0.82f))
    } else {
        arrayOf(0f to VideoScrimColor.copy(alpha = 0.82f), 0.34f to VideoScrimColor.copy(alpha = 0.50f), 0.60f to Color.Transparent)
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
            title = title,
            showNumbers = showNumbers,
            watchedAt = watchedAt,
            onMinute = onMinute,
            outward = if (alignEnd) HorizontalDirection.END else HorizontalDirection.START,
            onOutward = if (!alignEnd && onOpenCategories != null) onOpenCategories else onDismiss,
            modifier = Modifier
                .align(if (alignEnd) Alignment.CenterEnd else Alignment.CenterStart)
                .padding(horizontal = spacing.lg, vertical = spacing.lg)
                .fillMaxHeight()
                .width(if (history) 360.dp else 336.dp),
        )
    }
}

/** Shared compact Mono channel list panel used by [ChannelListOverlay] and [ChannelBrowserOverlay]. */
@Composable
internal fun ChannelListPanel(
    channels: List<ChannelEntity>,
    currentId: Long?,
    entryIndex: Int,
    onSelect: (ChannelEntity) -> Unit,
    outward: HorizontalDirection,
    onOutward: () -> Unit,
    modifier: Modifier = Modifier,
    nowProgrammes: Map<Long, XtEpgEntry> = emptyMap(),
    nowPlaying: Map<Long, String> = emptyMap(),
    favoriteIds: Set<Long> = emptySet(),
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
            .background(colors.popupSurface, shapes.large)
            .border(1.dp, colors.popupBorder, shapes.large)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key.horizontalDirection(layoutDirection) == outward) {
                    onOutward(); true
                } else false
            }
            .padding(horizontal = spacing.sm, vertical = spacing.md),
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
                        targetIndex = idx
                        scope.jumpLazyListTo(listState, idx) { focusTarget.requestFocus() }
                    },
                ),
            contentPadding = PaddingValues(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            itemsIndexed(channels, key = { _, ch -> ch.id }, contentType = { _, _ -> "mono_overlay_ch" }) { index, ch ->
                val isPlaying = index == playingIndex
                val trailingLabel = watchedAt?.let { times ->
                    if (isPlaying) stringResource(R.string.shell_now_playing)
                    else times[ch.id]?.let { relativeLastWatchedLabel(it, nowMs).westernDigits() }
                }
                MonoOverlayChannelRow(
                    channel = ch,
                    nowEntry = nowProgrammes[ch.id],
                    nowTitle = nowPlaying[ch.id],
                    nowMs = nowMs,
                    isPlaying = isPlaying,
                    isFavorite = ch.id in favoriteIds,
                    trailingLabel = trailingLabel,
                    onFocused = { focusedIndex = index; onFocusChannel(ch) },
                    onClick = { onSelect(ch) },
                    modifier = Modifier
                        .then(if (isPlaying) Modifier.drawPlayingStartBar(colors.accent) else Modifier)
                        .then(if (index == targetIndex) Modifier.focusRequester(focusTarget) else Modifier),
                )
            }
        }
    }
}

@Composable
private fun MonoOverlayChannelRow(
    channel: ChannelEntity,
    nowEntry: XtEpgEntry?,
    nowTitle: String?,
    nowMs: Long,
    isPlaying: Boolean,
    isFavorite: Boolean,
    trailingLabel: String?,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val cleanName = remember(channel.name) { ProviderTags.parse(channel.name).name.ifBlank { channel.name } }
    val subTitle = nowEntry?.title ?: nowTitle
    val bg = when {
        focused -> colors.focusFill
        isPlaying -> colors.surfaceVariant.copy(alpha = 0.72f)
        else -> Color.Transparent
    }
    val titleColor = if (focused) colors.onFocus else colors.onBackground
    val mutedColor = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    val accentColor = if (focused) colors.onFocus else colors.accent

    Row(
        modifier
            .fillMaxWidth()
            .height(50.dp)
            .background(bg, MonoThemeTokens.shapes.small)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogoTile(
            logoUrl = channel.displayLogoUrl,
            modifier = Modifier.size(38.dp, 26.dp),
            fill = Color.Transparent,
            surface = if (focused) colors.focusFill else colors.surface,
        ) {
            OwnTVIcon(OwnTVIcon.LIVE_TV, tint = mutedColor, modifier = Modifier.size(16.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            MonoText(
                text = cleanName,
                style = MonoThemeTokens.typography.cardTitle.copy(
                    fontSize = 13.sp,
                    lineHeight = 17.sp,
                    fontWeight = if (focused || isPlaying) FontWeight.SemiBold else FontWeight.Medium,
                ),
                color = titleColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            if (!subTitle.isNullOrBlank()) {
                MonoText(
                    text = subTitle,
                    style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp),
                    color = mutedColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    textAlign = TextAlign.Start,
                )
            }
            if (nowEntry != null && nowEntry.stopMs > nowEntry.startMs) {
                MonoProgressBar(
                    progress = programmeProgress(nowEntry.startMs, nowEntry.stopMs, nowMs),
                    modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                    height = 2.dp,
                    // The focused row is drawn on the text colour itself.
                    track = if (focused) colors.onFocus.copy(alpha = 0.35f) else colors.progressTrack,
                )
            }
        }
        if (isFavorite) {
            OwnTVIcon(OwnTVIcon.FAVORITE, accentColor, Modifier.size(11.dp), filled = true)
        }
        if (!trailingLabel.isNullOrBlank()) {
            MonoText(
                text = trailingLabel,
                style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp),
                color = if (isPlaying && !focused) colors.accent else mutedColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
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
    val typography = MonoThemeTokens.typography
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(
            text = title ?: stringResource(R.string.content_channel_overlay_title),
            style = typography.label.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f, fill = false),
        )
        MonoText(
            text = "· " + pluralStringResource(R.plurals.content_live_channel_count, count, count).westernDigits(),
            style = typography.meta.copy(fontSize = 11.sp, lineHeight = 15.sp),
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
            style = typography.meta.copy(fontSize = 11.sp, lineHeight = 15.sp),
            color = colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 6.dp),
        )
    }
}

private fun Modifier.drawPlayingStartBar(accent: Color): Modifier = drawBehind {
    val w = 2.5.dp.toPx()
    val inset = 10.dp.toPx()
    val h = (size.height - inset * 2).coerceAtLeast(8.dp.toPx())
    val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w - 2.dp.toPx() else 2.dp.toPx()
    drawRoundRect(accent, topLeft = Offset(x, (size.height - h) / 2f), size = Size(w, h), cornerRadius = CornerRadius(w / 2f))
}
