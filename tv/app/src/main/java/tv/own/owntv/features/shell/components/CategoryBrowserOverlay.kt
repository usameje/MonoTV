package tv.own.owntv.features.shell.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveCategories
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.liveCategoryEntries
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val FIRST_SCREEN_ROWS = 10
private val CategoryScrimColor = Color(0xFF050709)

/** Single-pane category browser overlay over video in Mono design (zero blur). */
@Composable
fun CategoryBrowserOverlay(
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
    currentKey: LiveKey?,
    onSelect: (LiveKey) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val (entries, groupsHeading) = liveCategoryEntries(railItems, railCounts)
    val selectedIndex = remember(entries, currentKey) { entries.indexOfFirst { it.item.key == currentKey }.coerceAtLeast(0) }
    val listState = rememberLazyListState()
    val listFocus = remember { FocusRequester() }
    var focusRow by remember { mutableStateOf<Int?>(null) }
    var focusedIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }
    var hasFocus by remember { mutableStateOf(false) }
    var typing by remember { mutableStateOf(false) }
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        runCatching { listFocus.requestFocus() }
        withFrameNanos { }
        if (selectedIndex < FIRST_SCREEN_ROWS) runCatching { listState.scrollToItem(0) }
    }
    BackHandler { onDismiss() }

    val rtl = layoutDirection == LayoutDirection.Rtl
    val scrimStops = if (rtl) {
        arrayOf(0.35f to Color.Transparent, 0.62f to CategoryScrimColor.copy(alpha = 0.50f), 1f to CategoryScrimColor.copy(alpha = 0.80f))
    } else {
        arrayOf(0f to CategoryScrimColor.copy(alpha = 0.80f), 0.38f to CategoryScrimColor.copy(alpha = 0.50f), 0.65f to Color.Transparent)
    }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(*scrimStops))) {
        LiveCategories(
            entries = entries,
            selectedIndex = selectedIndex,
            groupsHeading = groupsHeading,
            sheet = true,
            listState = listState,
            onSelect = { onSelect(entries[it].item.key) },
            onLongSelect = {},
            onNavigateRight = {},
            focusRequester = listFocus,
            focusRowIndex = focusRow,
            onRowFocused = { focusRow = null },
            onRowFocus = { focusedIndex = it },
            onSearchEditingChange = { typing = it },
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(spacing.lg)
                .width(260.dp)
                .fillMaxHeight()
                .onFocusChanged { hasFocus = it.hasFocus }
                .onPreviewKeyEvent { e ->
                    if (!typing && e.type == KeyEventType.KeyDown && e.key.horizontalDirection(layoutDirection) == HorizontalDirection.START) {
                        onDismiss(); true
                    } else false
                }
                .chNavPaging(
                    enabled = chNavEnabled,
                    upSkip = chNavUpSkip,
                    downSkip = chNavDownSkip,
                    isFocused = { hasFocus },
                    lastIndex = { entries.lastIndex },
                    currentTargetIndex = { focusedIndex },
                    onJumpToIndex = { focusRow = it },
                ),
        )
    }
}
