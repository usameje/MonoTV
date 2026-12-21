package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoTextInputPanel
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Category picker, in the shared side panel, shared by Level 1 (`All categories ☰`) and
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
    allCount: Int = 0,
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

    MonoSidePanelHost(
        title = stringResource(R.string.browse_all_categories),
        count = filtered.size,
        scrollable = false,
        onBack = onDismiss,
    ) {
        PickerSearchRow(
            query = query,
            onClick = { searchOpen = true },
            modifier = if (filtered.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
        )
        MonoSidePanelDivider()
        PickerList(
            filtered, selectedKey, categoryCounts, allCount, listState, selectedIndex, firstFocus, onSelect, onLongPress,
            Modifier.fillMaxWidth().weight(1f, fill = false),
        )
    }

    if (searchOpen) {
        MonoTextInputPanel(
            title = stringResource(R.string.browse_filter_categories_hint),
            initial = query,
            confirmLabel = stringResource(R.string.common_search),
            onConfirm = { query = it; searchOpen = false },
            onDismiss = { searchOpen = false },
        )
    }
}

/** What the picker lists: All, the provider's and the custom categories. Favorites are My List, History is in Library. */
internal fun monoPickerItems(railItems: List<LiveRailItem>): List<LiveRailItem> =
    railItems.filter { it.key != LiveKey.Favorites && it.key != LiveKey.History }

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
    allCount: Int,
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
        verticalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier,
    ) {
        itemsIndexed(
            items = filtered,
            key = { _, (item, _) -> item.key.toString() },
            contentType = { _, _ -> "mono_vod_picker_cat" },
        ) { idx, (item, label) ->
            MonoSidePanelItem(
                text = label,
                icon = item.icon,
                count = when (val k = item.key) {
                    LiveKey.All -> allCount
                    is LiveKey.Folder -> categoryCounts[k.id]
                    else -> null
                },
                locked = item.locked,
                checked = item.key == selectedKey,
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

/** The filter field, dressed like the Search screen's: medium corners, `surfaceVariant`, `focusFill` on focus. */
@Composable
private fun PickerSearchRow(
    query: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val hasQuery = query.isNotBlank()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    val secondary = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, secondary, Modifier.size(20.dp))
        MonoText(
            text = if (hasQuery) query.westernDigits() else stringResource(R.string.browse_filter_categories_hint),
            style = MonoThemeTokens.typography.body,
            color = if (hasQuery) fg else secondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            modifier = Modifier.weight(1f),
        )
    }
}
