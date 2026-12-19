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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LiveCategories
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.liveCategoryEntries
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark

private const val FIRST_SCREEN_ROWS = 10
private val BrowserScrimColor = Color(0xFF050709)

/**
 * Two-pane in-player channel browser in Mono design: categories on the start edge + channels beside
 * it over a clean directional video scrim (zero blur).
 */
@Composable
fun ChannelBrowserOverlay(
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
    shownKey: LiveKey?,
    channels: List<ChannelEntity>,
    channelsTitle: String,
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
    val (entries, groupsHeading) = liveCategoryEntries(railItems, railCounts)
    val selectedIndex = remember(entries, shownKey) { entries.indexOfFirst { it.item.key == shownKey }.coerceAtLeast(0) }
    val categoryListState = rememberLazyListState()
    val categoryFocus = remember { FocusRequester() }
    val channelFocus = remember { FocusRequester() }
    var focusRow by remember { mutableStateOf<Int?>(null) }
    var focusedCategory by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }
    var categoriesFocused by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val entryIndex = remember(channels) {
        val id = entryChannelId()
        channels.indexOfFirst { it.id == id }.coerceAtLeast(0)
    }
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        runCatching { categoryFocus.requestFocus() }
        withFrameNanos { }
        if (selectedIndex < FIRST_SCREEN_ROWS) runCatching { categoryListState.scrollToItem(0) }
    }
    BackHandler { onDismiss() }

    val rtl = layoutDirection == LayoutDirection.Rtl
    val scrimStops = if (rtl) {
        arrayOf(0.20f to Color.Transparent, 0.45f to BrowserScrimColor.copy(alpha = 0.55f), 1f to BrowserScrimColor.copy(alpha = 0.84f))
    } else {
        arrayOf(0f to BrowserScrimColor.copy(alpha = 0.84f), 0.55f to BrowserScrimColor.copy(alpha = 0.55f), 0.80f to Color.Transparent)
    }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(*scrimStops))) {
        Row(Modifier.align(Alignment.CenterStart).fillMaxHeight().padding(spacing.lg)) {
            LiveCategories(
                entries = entries,
                selectedIndex = selectedIndex,
                groupsHeading = groupsHeading,
                sheet = true,
                listState = categoryListState,
                onSelect = { onPickCategory(entries[it].item.key) },
                onLongSelect = {},
                onNavigateRight = { runCatching { channelFocus.requestFocus() } },
                focusRequester = categoryFocus,
                focusRowIndex = focusRow,
                onRowFocused = { focusRow = null },
                onRowFocus = { focusedCategory = it },
                onSearchEditingChange = { typing = it },
                modifier = Modifier
                    .width(260.dp)
                    .fillMaxHeight()
                    .onFocusChanged { categoriesFocused = it.hasFocus }
                    .onPreviewKeyEvent { e ->
                        if (typing || e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (e.key.horizontalDirection(layoutDirection)) {
                            HorizontalDirection.START -> true
                            HorizontalDirection.END -> { runCatching { channelFocus.requestFocus() }; true }
                            else -> false
                        }
                    }
                    .chNavPaging(
                        enabled = chNavEnabled,
                        upSkip = chNavUpSkip,
                        downSkip = chNavDownSkip,
                        isFocused = { categoriesFocused },
                        lastIndex = { entries.lastIndex },
                        currentTargetIndex = { focusedCategory },
                        onJumpToIndex = { focusRow = it },
                    ),
            )
            Spacer(Modifier.width(spacing.md))
            ChannelListPanel(
                channels = channels,
                currentId = playingId,
                entryIndex = entryIndex,
                onSelect = onWatch,
                outward = HorizontalDirection.START,
                onOutward = { runCatching { categoryFocus.requestFocus() } },
                outwardHint = "◀" to stringResource(R.string.content_category_browser_title),
                nowProgrammes = nowProgrammes,
                nowPlaying = nowPlaying,
                favoriteIds = favoriteIds,
                playlistMarks = playlistMarks,
                title = channelsTitle,
                showNumbers = showNumbers,
                focusTarget = channelFocus,
                autoFocus = false,
                onFocusChannel = onFocusChannel,
                onMinute = onMinute,
                modifier = Modifier
                    .weight(1f, fill = false)
                    .widthIn(min = 320.dp, max = 400.dp)
                    .fillMaxHeight()
                    .onPreviewKeyEvent { e ->
                        e.type == KeyEventType.KeyDown && e.key.horizontalDirection(layoutDirection) == HorizontalDirection.END
                    },
            )
        }
    }
}
