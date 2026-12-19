package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Compact 216dp start-side category rail (RTL-aware) for Movies & Series browse,
 * matching `MonoLiveCategoryRail`: search/filter trigger at the top + 33dp category pills.
 */
@Composable
internal fun MonoVodCategoryRail(
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    allLabelRes: Int,
    searchQuery: String,
    listState: LazyListState,
    railFocus: FocusRequester,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    onOpenSearch: () -> Unit,
    onSelectCategory: (LiveRailItem) -> Unit,
    onLongPressCategory: (LiveRailItem) -> Unit,
    onNavigateToGrid: () -> Unit,
    onRequestTopBar: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val scope = rememberCoroutineScope()
    val selectedIndex = remember(railItems, selectedKey) {
        railItems.indexOfFirst { it.key == selectedKey }.coerceAtLeast(0)
    }
    var focusedIndex by remember(selectedIndex) { mutableIntStateOf(selectedIndex) }
    var railFocused by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val itemRequesters = remember { HashMap<Int, FocusRequester>() }
    fun itemRequester(index: Int): FocusRequester = itemRequesters.getOrPut(index) { FocusRequester() }

    LaunchedEffect(selectedIndex) {
        if (railItems.isNotEmpty() && !railFocused) {
            val visible = listState.layoutInfo.visibleItemsInfo.any { it.index == selectedIndex }
            if (!visible) runCatching { listState.scrollToItem(selectedIndex) }
        }
    }

    Column(
        modifier
            .width(MonoBrowseMetrics.CategoryRailWidth)
            .fillMaxHeight()
            .onFocusChanged { railFocused = it.hasFocus }
            .focusProperties {
                onEnter = {
                    val target = focusedIndex.coerceIn(0, (railItems.size - 1).coerceAtLeast(0))
                    if (railItems.isNotEmpty()) runCatching { itemRequester(target).requestFocus() }
                    else runCatching { searchFocus.requestFocus() }
                }
            }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.horizontalDirection(layoutDirection)) {
                    HorizontalDirection.END -> { onNavigateToGrid(); true }
                    HorizontalDirection.START -> true
                    else -> false
                }
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.CategoryItemGap),
    ) {
        MonoVodRailSearchTrigger(
            query = searchQuery,
            onClick = onOpenSearch,
            onUp = onRequestTopBar,
            modifier = Modifier.focusRequester(searchFocus),
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(MonoBrowseMetrics.CategoryItemGap),
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .chNavPaging(
                    enabled = chNavEnabled,
                    upSkip = chNavUpSkip,
                    downSkip = chNavDownSkip,
                    isFocused = { railFocused },
                    lastIndex = { railItems.lastIndex },
                    currentTargetIndex = { focusedIndex },
                    onJumpToIndex = { idx ->
                        focusedIndex = idx
                        scope.jumpLazyListTo(listState, idx) { itemRequester(idx).requestFocus() }
                    },
                ),
        ) {
            itemsIndexed(
                items = railItems,
                key = { _, item -> item.key.toString() },
                contentType = { _, _ -> "mono_vod_cat" },
            ) { index, item ->
                val label = monoVodCategoryLabel(item, allLabelRes)
                MonoVodRailCategoryItem(
                    label = label,
                    icon = item.icon,
                    locked = item.locked,
                    active = item.key == selectedKey,
                    onFocused = { focusedIndex = index },
                    onClick = { onSelectCategory(item) },
                    onLongClick = { onLongPressCategory(item) },
                    onUpAtFirst = if (index == 0) ({ runCatching { searchFocus.requestFocus() }.let {} }) else null,
                    modifier = Modifier
                        .then(if (index == selectedIndex) Modifier.focusRequester(railFocus) else Modifier)
                        .focusRequester(itemRequester(index)),
                )
            }
        }
    }
}

@Composable
private fun MonoVodRailSearchTrigger(
    query: String,
    onClick: () -> Unit,
    onUp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hasQuery = query.isNotBlank()
    val bg = when {
        focused -> colors.focusFill
        hasQuery -> colors.surfaceVariant
        else -> colors.surface.copy(alpha = 0.72f)
    }
    val fg = when {
        focused -> colors.onFocus
        hasQuery -> colors.accent
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(MonoBrowseMetrics.CategoryItemHeight)
            .background(bg, MonoThemeTokens.shapes.small)
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionUp) {
                    if (e.type == KeyEventType.KeyDown) onUp()
                    true
                } else {
                    false
                }
            }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, fg, Modifier.size(14.dp))
        MonoText(
            text = if (hasQuery) query.westernDigits() else stringResource(R.string.common_search),
            style = MonoThemeTokens.typography.meta.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (focused || hasQuery) FontWeight.Medium else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun MonoVodRailCategoryItem(
    label: String,
    icon: OwnTVIcon?,
    locked: Boolean,
    active: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onUpAtFirst: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        active -> colors.surfaceVariant.copy(alpha = 0.90f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> colors.onFocus
        active -> colors.onBackground
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(MonoBrowseMetrics.CategoryItemHeight)
            .background(bg, MonoThemeTokens.shapes.small)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    e.key == Key.DirectionUp && onUpAtFirst != null -> { onUpAtFirst(); true }
                    e.key == Key.Menu -> { onLongClick(); true }
                    else -> false
                }
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            OwnTVIcon(icon, fg, Modifier.size(14.dp))
        } else if (active && !focused) {
            Box(Modifier.size(width = 3.dp, height = 14.dp).background(colors.accent, MonoThemeTokens.shapes.pill))
        }
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta.copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (focused || active) FontWeight.Medium else FontWeight.Normal,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        if (locked) {
            OwnTVIcon(OwnTVIcon.LOCK, if (focused) colors.onFocusMuted else colors.onSurfaceMuted, Modifier.size(12.dp))
        }
    }
}

@Composable
internal fun monoVodCategoryLabel(item: LiveRailItem, allLabelRes: Int): String {
    val raw = item.displayLabel(allLabelRes)
    return remember(raw) { ProviderTags.parse(raw).name.ifBlank { raw } }
}
