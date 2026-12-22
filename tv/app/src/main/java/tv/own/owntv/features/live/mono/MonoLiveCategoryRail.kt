package tv.own.owntv.features.live.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import kotlinx.coroutines.flow.first
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.focusCategory
import tv.own.owntv.features.vod.mono.categoryHint
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** What the category list does when a key is pressed; the page decides. */
@Immutable
internal class MonoRailActions(
    val onOpenFilter: () -> Unit,
    val onSelect: (LiveRailItem) -> Unit,
    val onLongPress: (LiveRailItem) -> Unit,
    val onNavigateToGrid: () -> Unit,
    val onRequestTopBar: () -> Unit,
    /** The user moved to another entry than the chosen one. */
    val onWalked: () -> Unit,
)

/**
 * Compact start-side category rail (~148dp, RTL-aware) paired directly beside the EPG grid:
 * compact top search/filter trigger (`🔍`) + 33dp vertical category items fitting ~9–10 rows.
 */
@Composable
internal fun MonoLiveCategoryRail(
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    searchQuery: String,
    rail: LiveListFocus,
    paging: MonoChPaging,
    actions: MonoRailActions,
    modifier: Modifier = Modifier,
) {
    val layoutDirection = LocalLayoutDirection.current
    val selectedIndex = remember(railItems, selectedKey) { railItems.indexOfFirst { it.key == selectedKey } }
    var railFocused by remember { mutableStateOf(false) }

    SideEffect { rail.selectedRow = selectedIndex.takeIf { it >= 0 } }
    LaunchedEffect(rail.asked) { if (rail.asked > 0) focusCategory(rail) }
    LaunchedEffect(selectedIndex) {
        rail.focusedRow = selectedIndex.coerceAtLeast(0)
        if (selectedIndex >= 0 && !railFocused && !rail.onScreen(selectedIndex)) runCatching { rail.list.scrollToItem(selectedIndex) }
    }

    Column(
        modifier
            .width(MonoLiveMetrics.CategoryRailWidth)
            .fillMaxHeight()
            .onFocusChanged { railFocused = it.hasFocus }
            .focusProperties {
                onEnter = {
                    val target = rail.focusedRow.coerceIn(0, (railItems.size - 1).coerceAtLeast(0))
                    // A row scrolled away cannot take focus: the rail brings it back first.
                    if (!rail.onScreen(target) || !rail.focusRow(target)) { rail.focusSearch(); rail.request() }
                }
            }
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key.horizontalDirection(layoutDirection)) {
                    HorizontalDirection.END -> { actions.onNavigateToGrid(); true }
                    HorizontalDirection.START -> true
                    else -> false
                }
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
    ) {
        MonoRailFilterTrigger(searchQuery, actions.onOpenFilter, actions.onRequestTopBar, Modifier.focusRequester(rail.search))
        MonoRailList(railItems, selectedKey, rail, { railFocused }, paging, actions, Modifier.weight(1f))
    }
}

@Composable
private fun MonoRailList(
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    rail: LiveListFocus,
    focused: () -> Boolean,
    paging: MonoChPaging,
    actions: MonoRailActions,
    modifier: Modifier,
) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        state = rail.list,
        contentPadding = PaddingValues(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
        modifier = modifier
            .fillMaxWidth()
            .chNavPaging(
                enabled = paging.enabled,
                upSkip = paging.upSkip,
                downSkip = paging.downSkip,
                isFocused = focused,
                lastIndex = { railItems.lastIndex },
                currentTargetIndex = { rail.focusedRow },
                onJumpToIndex = { idx ->
                    rail.focusedRow = idx
                    scope.jumpLazyListTo(rail.list, idx) { rail.row(idx).requestFocus() }
                },
            ),
    ) {
        itemsIndexed(
            items = railItems,
            key = { _, item -> item.key.toString() },
            contentType = { _, _ -> "mono_live_cat" },
        ) { index, item ->
            val active = item.key == selectedKey
            MonoRailCategoryItem(
                label = monoCategoryLabel(item),
                icon = item.icon,
                locked = item.locked,
                active = active,
                onFocused = {
                    rail.focusedRow = index
                    if (!active) actions.onWalked()
                },
                onClick = { actions.onSelect(item) },
                onLongClick = { actions.onLongPress(item) },
                onUpAtFirst = if (index == 0) ({ rail.focusSearch() }) else null,
                modifier = Modifier.keyHint(categoryHint(item.hasLiveMenu)).focusRequester(rail.row(index)),
            )
        }
    }
}

@Composable
private fun MonoRailFilterTrigger(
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
            .height(MonoLiveMetrics.CategoryItemHeight)
            .background(bg, MonoThemeTokens.shapes.medium)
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
private fun MonoRailCategoryItem(
    label: CategoryLabel,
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
        active -> colors.surfaceVariant.copy(alpha = 0.85f)
        else -> Color.Transparent
    }
    val fg = when {
        focused -> colors.onFocus
        active -> colors.onBackground
        else -> colors.onSurfaceMuted
    }
    val iconTint = when {
        focused -> colors.onFocus
        active -> colors.accent
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(MonoLiveMetrics.CategoryItemHeight)
            .background(bg, MonoThemeTokens.shapes.medium)
            .onFocusChanged { if (it.isFocused) onFocused() }
            .onPreviewKeyEvent { e ->
                when {
                    e.key == Key.DirectionUp && onUpAtFirst != null -> {
                        if (e.type == KeyEventType.KeyDown) onUpAtFirst()
                        true
                    }
                    e.key == Key.Menu -> {
                        if (e.type == KeyEventType.KeyDown) onLongClick()
                        true
                    }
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
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            OwnTVIcon(icon, iconTint, Modifier.size(13.dp))
        }
        MonoCategoryName(
            label = label,
            style = MonoThemeTokens.typography.meta.control().copy(
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = if (focused || active) FontWeight.SemiBold else FontWeight.Normal,
            ),
            color = fg,
            detailColor = if (focused) colors.onFocusMuted else colors.onSurfaceMuted,
            modifier = Modifier.weight(1f),
        )
        if (locked) {
            OwnTVIcon(OwnTVIcon.LOCK, iconTint, Modifier.size(12.dp))
        }
    }
}
