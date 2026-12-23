package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark

private const val FIRST_SCREEN_ROWS = 10
private val BrowserScrimColor = Color(0xFF050709)

/**
 * Compact Prime TV two-pane in-player channel browser: compact Mono categories on the start edge +
 * 50dp channel rows beside it over a clean directional video scrim (zero blur, zero Stage reuse).
 */
@Composable
fun ChannelBrowserOverlay(
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
    shownKey: LiveKey?,
    channels: List<ChannelEntity>,
    channelsTitle: CategoryLabel,
    playingId: Long?,
    entryChannelId: () -> Long?,
    onPickCategory: (LiveKey) -> Unit,
    onFocusChannel: (ChannelEntity) -> Unit,
    onWatch: (ChannelEntity) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    nowProgrammes: Map<Long, XtEpgEntry> = emptyMap(),
    nowPlaying: Map<Long, String> = emptyMap(),
    favoriteIds: Set<Long> = emptySet(),
    playlistMarks: Map<Long, PlaylistMark> = emptyMap(),
    showNumbers: Boolean = true,
    onMinute: (List<ChannelEntity>) -> Unit = {},
) {
    val layoutDirection = LocalLayoutDirection.current
    val selectedIndex = remember(railItems, shownKey) {
        railItems.indexOfFirst { it.key == shownKey }.coerceAtLeast(0)
    }
    val categoryListState = rememberLazyListState()
    val categoryFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    val entryIndex = remember(channels) {
        val id = entryChannelId()
        channels.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }

    LaunchedEffect(Unit) {
        runCatching { categoryFocus.requestFocus() }
        withFrameNanos { }
        if (selectedIndex < FIRST_SCREEN_ROWS) runCatching { categoryListState.scrollToItem(0) }
    }
    BackHandler { onDismiss() }

    val rtl = layoutDirection == LayoutDirection.Rtl
    val scrimStops = if (rtl) {
        arrayOf(0.24f to Color.Transparent, 0.50f to BrowserScrimColor.copy(alpha = 0.54f), 1f to BrowserScrimColor.copy(alpha = 0.84f))
    } else {
        arrayOf(0f to BrowserScrimColor.copy(alpha = 0.84f), 0.50f to BrowserScrimColor.copy(alpha = 0.54f), 0.76f to Color.Transparent)
    }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(*scrimStops))) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(spacing.lg)) {
            MonoOverlayCategoryPanel(
                railItems = railItems,
                railCounts = railCounts,
                selectedIndex = selectedIndex,
                listState = categoryListState,
                focusRequester = categoryFocus,
                onSelect = { onPickCategory(it.key) },
                onStartEdge = null,
                onEndEdge = { runCatching { channelFocus.requestFocus() } },
                modifier = Modifier.width(216.dp).fillMaxHeight(),
            )
            Spacer(Modifier.width(spacing.sm))
            ChannelListPanel(
                channels = channels,
                currentId = playingId,
                entryIndex = entryIndex,
                onSelect = onWatch,
                outward = HorizontalDirection.START,
                onOutward = { runCatching { categoryFocus.requestFocus() } },
                nowProgrammes = nowProgrammes,
                nowPlaying = nowPlaying,
                favoriteIds = favoriteIds,
                title = channelsTitle,
                showNumbers = showNumbers,
                focusTarget = channelFocus,
                autoFocus = false,
                onFocusChannel = onFocusChannel,
                onMinute = onMinute,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 300.dp, max = 352.dp)
                    .fillMaxHeight()
                    .onPreviewKeyEvent { e ->
                        e.type == KeyEventType.KeyDown && e.key.horizontalDirection(layoutDirection) == HorizontalDirection.END
                    },
            )
        }
    }
}
