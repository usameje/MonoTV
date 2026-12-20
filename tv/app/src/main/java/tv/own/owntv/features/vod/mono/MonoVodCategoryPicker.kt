package tv.own.owntv.features.vod.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.mono.MonoMenuDivider
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuPanel
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Near-opaque `MonoMenuPanel` category picker shared by Level 1 (`All categories ☰`) and
 * Level 2 (`☰ [Current category] ⌄`), with instant filter across 150+ provider categories.
 */
@Composable
internal fun MonoVodCategoryPicker(
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey?,
    allLabelRes: Int,
    categoryCounts: Map<Long, Int>,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }
    val listState = rememberLazyListState()

    val filtered = filteredCategories(railItems, allLabelRes, query)
    val selectedIndex = remember(filtered, selectedKey) {
        if (selectedKey == null) 0 else filtered.indexOfFirst { it.first.key == selectedKey }.coerceAtLeast(0)
    }

    OpenAtSelection(listState, selectedIndex, firstFocus)

    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        PickerPanel(
            shownCount = filtered.size,
            query = query,
            onOpenFilter = { searchOpen = true },
            searchModifier = if (filtered.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
        ) {
            PickerList(
                filtered, selectedKey, categoryCounts, listState, selectedIndex, firstFocus, onSelect, onLongPress,
                Modifier.fillMaxWidth().weight(1f, fill = false),
            )
        }
    }

    if (searchOpen) {
        TextInputDialog(
            title = stringResource(R.string.browse_filter_categories_hint),
            initial = query,
            confirmLabel = stringResource(R.string.common_search),
            allowBlank = true,
            onConfirm = { query = it; searchOpen = false },
            onDismiss = { searchOpen = false },
        )
    }
}

/** Each category with its shown name, narrowed to [query]. */
@Composable
private fun filteredCategories(railItems: List<LiveRailItem>, allLabelRes: Int, query: String): List<Pair<LiveRailItem, String>> {
    val labeled = railItems.map { item -> item to monoVodCategoryLabel(item, allLabelRes) }
    return remember(labeled, query) {
        val needle = query.trim()
        if (needle.isEmpty()) labeled
        else labeled.filter { (_, label) -> label.contains(needle, ignoreCase = true) }
    }
}

@Composable
private fun PickerList(
    filtered: List<Pair<LiveRailItem, String>>,
    selectedKey: LiveKey?,
    categoryCounts: Map<Long, Int>,
    listState: LazyListState,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    modifier: Modifier,
) {
    LazyColumn(
        state = listState,
        contentPadding = PaddingValues(vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
        modifier = modifier,
    ) {
        itemsIndexed(
            items = filtered,
            key = { _, (item, _) -> item.key.toString() },
            contentType = { _, _ -> "mono_vod_picker_cat" },
        ) { idx, (item, label) ->
            PickerCategoryRow(
                label = label,
                icon = item.icon,
                count = (item.key as? LiveKey.Folder)?.let { categoryCounts[it.id] },
                locked = item.locked,
                selected = item.key == selectedKey,
                onClick = { onSelect(item) },
                onLongClick = { onLongPress(item) },
                modifier = if (idx == selectedIndex) Modifier.focusRequester(selectedFocus) else Modifier,
            )
        }
    }
}

@Composable
private fun OpenAtSelection(listState: LazyListState, selectedIndex: Int, focus: FocusRequester) {
    LaunchedEffect(Unit) {
        if (selectedIndex > 0) runCatching { listState.scrollToItem(selectedIndex) }
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
}

@Composable
private fun PickerPanel(
    shownCount: Int,
    query: String,
    onOpenFilter: () -> Unit,
    searchModifier: Modifier,
    list: @Composable ColumnScope.() -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Box(
        Modifier.fillMaxSize().background(MonoThemeTokens.colors.scrim),
        contentAlignment = Alignment.CenterStart,
    ) {
        MonoMenuPanel(
            Modifier
                .padding(start = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical, bottom = spacing.tvSafeVertical)
                .width(420.dp)
                .heightIn(max = 520.dp)
                .trapAllFocusExit()
                .focusGroup(),
        ) {
            MonoMenuHeader(
                title = stringResource(R.string.browse_all_categories),
                subtitle = shownCount.toString().westernDigits(),
            )
            PickerSearchRow(query = query, onClick = onOpenFilter, modifier = searchModifier)
            MonoMenuDivider()
            list()
        }
    }
}

@Composable
private fun PickerSearchRow(
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hasQuery = query.isNotBlank()
    val bg = when {
        focused -> colors.focusFill
        hasQuery -> colors.surfaceVariant
        else -> colors.surface
    }
    val fg = when {
        focused -> colors.onFocus
        hasQuery -> colors.accent
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(bg, MonoThemeTokens.shapes.small)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, fg, Modifier.size(16.dp))
        MonoText(
            text = if (hasQuery) query.westernDigits() else stringResource(R.string.browse_filter_categories_hint),
            style = MonoThemeTokens.typography.body,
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
private fun PickerCategoryRow(
    label: String,
    icon: OwnTVIcon?,
    count: Int?,
    locked: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = when {
        focused -> colors.onFocus
        selected -> colors.onBackground
        else -> colors.onBackground.copy(alpha = 0.88f)
    }
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(bg, MonoThemeTokens.shapes.small)
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.Menu) { onLongClick(); true } else false
            }
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, fg, Modifier.size(15.dp))
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.label.copy(
                fontWeight = if (focused || selected) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
            modifier = Modifier.weight(1f),
        )
        PickerRowTrailing(locked, count, muted)
    }
}

@Composable
private fun PickerRowTrailing(locked: Boolean, count: Int?, color: Color) {
    if (locked) OwnTVIcon(OwnTVIcon.LOCK, color, Modifier.size(14.dp))
    if (count != null && count > 0) {
        MonoText(
            text = count.toString().westernDigits(),
            style = MonoThemeTokens.typography.meta,
            color = color,
            maxLines = 1,
        )
    }
}
