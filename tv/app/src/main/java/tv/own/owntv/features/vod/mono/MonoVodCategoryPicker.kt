package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.search.SearchKeyboardFocus
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.MonoPanelList
import tv.own.owntv.ui.components.mono.MonoSearchEntry
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.SearchEntry
import tv.own.owntv.ui.components.mono.SearchEntryWidth
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.components.mono.toCentre
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The keyboard, the list beside it, the gap between them and the panel's own margins. */
private val FILTER_WIDTH = 840.dp

/** A category as the picker shows it; [detail], a badge after the name, tells it apart from another of the same name. */
internal data class MonoPickerEntry(val item: LiveRailItem, val name: String, val detail: String? = null, val count: Int? = null)

/**
 * Category picker, in the shared side panel at the start edge beside its pill, of Live, Movies and Series, with a filter across 150+ provider
 * categories. It opens on the shown category in the middle of the list, which stays the place of focus until
 * the list ends. Nothing opens or loads before OK ([onSelect]).
 */
@Composable
internal fun MonoVodCategoryPicker(
    entries: List<MonoPickerEntry>,
    selectedKey: LiveKey?,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    onDismiss: () -> Unit,
    /** A category's menu is open over the picker. */
    menuOpen: Boolean = false,
    /** Which categories have a menu to hold OK for. */
    hasMenu: (LiveRailItem) -> Boolean = { it.canBeManaged },
) {
    val hints = remember { MonoHintState() }
    var query by remember { mutableStateOf("") }
    // The filter being typed. The list narrows with it; only Search keeps it.
    var typing by remember { mutableStateOf<SearchEntry?>(null) }
    var backToField by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    val shownQuery = typing?.text ?: query
    val filtered = remember(entries, shownQuery) { matching(entries, shownQuery) }
    val selectedIndex = remember(filtered, selectedKey) {
        if (selectedKey == null) 0 else filtered.indexOfFirst { it.item.key == selectedKey }.coerceAtLeast(0)
    }

    val listState = rememberLazyListState(selectedIndex)
    val stopTyping = { keep: String -> query = keep; backToField = keep.isEmpty() || matching(entries, keep).isEmpty(); typing = null }
    val list: @Composable (Modifier, Modifier) -> Unit = { place, row ->
        PickerList(filtered, selectedKey, listState, selectedIndex, firstFocus, hasMenu, onSelect, onLongPress, place, row)
    }

    MonoSidePanelHost(
        title = stringResource(if (typing == null) R.string.browse_all_categories else R.string.browse_filter_categories_hint).trimEnd('…'),
        count = filtered.size,
        scrollable = false,
        edge = MonoPanelEdge.START,
        onBack = { if (typing == null) onDismiss() else { backToField = true; typing = null } },
        hints = hints,
        hintHidden = menuOpen || typing != null,
        width = if (typing == null) MonoSidePanelDefaults.Width else FILTER_WIDTH,
    ) {
        val entry = typing
        if (entry == null) {
            val fieldFocus = remember { FocusRequester() }
            OpenAtSelection(listState, selectedIndex, if (backToField || filtered.isEmpty()) fieldFocus else firstFocus)
            PickerSearchRow(query, onClick = { typing = SearchEntry(query) }, modifier = Modifier.focusRequester(fieldFocus))
            MonoSidePanelDivider()
            list(Modifier.fillMaxWidth().weight(1f, fill = false), Modifier)
        } else {
            FilterWindow(entry, listState, filtered.isEmpty(), { stopTyping(entry.result) }, { backToField = true; typing = null }, list, Modifier.weight(1f))
        }
    }
}

/**
 * The picker while its filter is typed: the keyboard at the start, the narrowing list beside it. The way from
 * the keyboard's last column to the list and back is one direction key.
 */
@Composable
private fun FilterWindow(
    entry: SearchEntry,
    listState: LazyListState,
    empty: Boolean,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    list: @Composable (Modifier, Modifier) -> Unit,
    modifier: Modifier,
) {
    val keys = remember { SearchKeyboardFocus() }
    val listFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { withFrameNanos { }; runCatching { keys.firstKeyFocus.requestFocus() } }
    LaunchedEffect(entry.text) { runCatching { listState.scrollToItem(0) } }
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.lg)) {
        MonoSearchEntry(
            entry, keys, "", stringResource(R.string.common_search), onConfirm, onCancel,
            Modifier.width(SearchEntryWidth), results = if (empty) FocusRequester.Cancel else listFocus,
        )
        // As tall as the panel at all times, so the keyboard stays in its place while the list gets shorter.
        Box(Modifier.weight(1f).fillMaxHeight()) {
            if (empty) {
                MonoText(
                    stringResource(R.string.search_nothing_found, entry.result),
                    style = MonoThemeTokens.typography.body, color = MonoThemeTokens.colors.onSurfaceMuted,
                    maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(MonoThemeTokens.spacing.md),
                )
            } else {
                list(
                    Modifier.fillMaxWidth().focusRequester(listFocus).focusGroup(),
                    Modifier.focusProperties { start = keys.keyboardGroupFocus },
                )
            }
        }
    }
}

/** Only the provider's and the custom categories can be hidden, moved and locked; the built-in lists cannot. */
internal val LiveRailItem.canBeManaged: Boolean get() = key is LiveKey.Folder || key is LiveKey.Custom

/** What the hint bar says on a category: nothing where holding OK does nothing. */
internal fun categoryHint(hasMenu: Boolean): MonoHint? = MonoHint.OPEN.takeIf { hasMenu }

/** What the picker lists: All, the provider's and the custom categories. Favorites are My List, History is in Library. */
internal fun monoPickerItems(railItems: List<LiveRailItem>): List<LiveRailItem> =
    railItems.filter { it.key != LiveKey.Favorites && it.key != LiveKey.History }

/** The categories whose name or detail holds [query]. */
internal fun matching(entries: List<MonoPickerEntry>, query: String): List<MonoPickerEntry> {
    val needle = query.trim()
    return if (needle.isEmpty()) entries
    else entries.filter { it.name.contains(needle, ignoreCase = true) || it.detail?.contains(needle, ignoreCase = true) == true }
}

/** The categories, between the panel's two arrows. */
@Composable
private fun PickerList(
    filtered: List<MonoPickerEntry>,
    selectedKey: LiveKey?,
    listState: LazyListState,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    hasMenu: (LiveRailItem) -> Boolean,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    modifier: Modifier,
    rowModifier: Modifier,
) {
    MonoPanelList(listState, modifier, rowCount = filtered.size) {
        itemsIndexed(
            items = filtered,
            key = { _, entry -> entry.item.key.toString() },
            contentType = { _, _ -> "mono_vod_picker_cat" },
        ) { idx, entry ->
            val item = entry.item
            MonoSidePanelItem(
                text = entry.name,
                label = entry.detail,
                icon = item.icon,
                // How many titles a closed category holds is the lock's business.
                count = entry.count.takeUnless { item.sealed },
                locked = item.locked,
                checked = item.key == selectedKey,
                onClick = { onSelect(item) },
                onLongClick = { onLongPress(item) },
                wrapText = true,
                modifier = rowModifier.keyHint(categoryHint(hasMenu(item))).then(if (idx == selectedIndex) Modifier.focusRequester(selectedFocus) else Modifier),
            )
        }
    }
}

@Composable
private fun OpenAtSelection(listState: LazyListState, selectedIndex: Int, focus: FocusRequester) {
    LaunchedEffect(Unit) {
        if (selectedIndex > 0) runCatching { listState.scrollToItem(selectedIndex) }
        withFrameNanos { }
        val shown = listState.layoutInfo
        shown.visibleItemsInfo.firstOrNull { it.index == selectedIndex }?.let { row ->
            val room = shown.viewportEndOffset - shown.viewportStartOffset
            // The list itself stops at its two ends, so there is no empty room near them.
            listState.scrollBy(toCentre((row.offset - shown.viewportStartOffset).toFloat(), row.size.toFloat(), room.toFloat()))
        }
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
