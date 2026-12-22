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
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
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
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.mono.monoCategoryLabel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.features.live.mono.MonoCategoryDetail

private const val FIRST_SCREEN_ROWS = 10
private val CategoryScrimColor = Color(0xFF050709)

/** Compact Prime TV single-pane category browser overlay over video (zero blur, zero Stage reuse). */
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
    val selectedIndex = remember(railItems, currentKey) {
        railItems.indexOfFirst { it.key == currentKey }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState()
    val listFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { listFocus.requestFocus() }
        withFrameNanos { }
        if (selectedIndex < FIRST_SCREEN_ROWS) runCatching { listState.scrollToItem(0) }
    }
    BackHandler { onDismiss() }

    val rtl = layoutDirection == LayoutDirection.Rtl
    val scrimStops = if (rtl) {
        arrayOf(0.40f to Color.Transparent, 0.66f to CategoryScrimColor.copy(alpha = 0.50f), 1f to CategoryScrimColor.copy(alpha = 0.82f))
    } else {
        arrayOf(0f to CategoryScrimColor.copy(alpha = 0.82f), 0.34f to CategoryScrimColor.copy(alpha = 0.50f), 0.60f to Color.Transparent)
    }
    val spacing = MonoThemeTokens.spacing
    Box(modifier.fillMaxSize().background(Brush.horizontalGradient(*scrimStops))) {
        MonoOverlayCategoryPanel(
            railItems = railItems,
            railCounts = railCounts,
            selectedIndex = selectedIndex,
            listState = listState,
            focusRequester = listFocus,
            onSelect = { onSelect(it.key) },
            onStartEdge = onDismiss,
            onEndEdge = null,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(spacing.lg)
                .width(224.dp)
                .fillMaxHeight(),
        )
    }
}

/** Shared compact Mono category panel used by [CategoryBrowserOverlay] and [ChannelBrowserOverlay]. */
@Composable
internal fun MonoOverlayCategoryPanel(
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
    selectedIndex: Int,
    listState: LazyListState,
    focusRequester: FocusRequester,
    onSelect: (LiveRailItem) -> Unit,
    onStartEdge: (() -> Unit)?,
    onEndEdge: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()
    var focusedIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }
    var hasFocus by remember { mutableStateOf(false) }
    val itemRequesters = remember { HashMap<Int, FocusRequester>() }
    fun itemReq(i: Int): FocusRequester = itemRequesters.getOrPut(i) { FocusRequester() }

    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    Column(
        modifier
            .background(colors.popupSurface, shapes.large)
            .border(1.dp, colors.popupBorder, shapes.large)
            .onFocusChanged { hasFocus = it.hasFocus }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.horizontalDirection(layoutDirection)) {
                    HorizontalDirection.START -> { onStartEdge?.invoke(); true }
                    HorizontalDirection.END -> if (onEndEdge != null) { onEndEdge(); true } else false
                    else -> false
                }
            }
            .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        MonoText(
            text = stringResource(R.string.content_category_browser_title),
            style = MonoThemeTokens.typography.label.copy(fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold),
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(vertical = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .chNavPaging(
                    enabled = chNavEnabled,
                    upSkip = chNavUpSkip,
                    downSkip = chNavDownSkip,
                    isFocused = { hasFocus },
                    lastIndex = { railItems.lastIndex },
                    currentTargetIndex = { focusedIndex },
                    onJumpToIndex = { idx ->
                        focusedIndex = idx
                        scope.jumpLazyListTo(listState, idx) { itemReq(idx).requestFocus() }
                    },
                ),
        ) {
            itemsIndexed(railItems, key = { _, item -> item.key.toString() }, contentType = { _, _ -> "mono_overlay_cat" }) { index, item ->
                val active = index == selectedIndex
                MonoOverlayCategoryRow(
                    label = monoCategoryLabel(item),
                    detail = item.label?.detail,
                    icon = item.icon,
                    count = railCounts[item.key],
                    locked = item.locked,
                    active = active,
                    onFocused = { focusedIndex = index },
                    onClick = { onSelect(item) },
                    modifier = Modifier
                        .then(if (index == selectedIndex) Modifier.focusRequester(focusRequester) else Modifier)
                        .focusRequester(itemReq(index)),
                )
            }
        }
    }
}

@Composable
private fun MonoOverlayCategoryRow(
    label: String,
    detail: String?,
    icon: OwnTVIcon?,
    count: Int?,
    locked: Boolean,
    active: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        active -> colors.surfaceVariant.copy(alpha = 0.80f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> colors.onFocus
        active -> colors.onBackground
        else -> colors.onSurfaceMuted
    }
    val sub = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .height(34.dp)
            .background(bg, MonoThemeTokens.shapes.small)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, if (focused) colors.onFocus else colors.accent, Modifier.size(13.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (focused || active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = if (detail == null) Modifier.weight(1f) else Modifier.weight(1f, fill = false),
        )
        if (detail != null) MonoCategoryDetail(detail, sub, Modifier.weight(0.6f))
        if (locked) {
            OwnTVIcon(OwnTVIcon.LOCK, sub, Modifier.size(11.dp))
        } else if (count != null) {
            MonoText(
                text = count.toString().westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontSize = 11.sp, lineHeight = 14.sp, fontFeatureSettings = "tnum"),
                color = sub,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
