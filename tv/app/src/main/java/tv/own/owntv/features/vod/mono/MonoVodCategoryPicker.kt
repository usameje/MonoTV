package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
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
import androidx.compose.foundation.lazy.LazyListScope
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.CategoryLabel
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.mono.LiveGuideMetrics
import tv.own.owntv.features.search.SearchKeyboardFocus
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.MonoPanelList
import tv.own.owntv.ui.components.mono.MonoSearchEntry
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSideListItem
import tv.own.owntv.ui.components.mono.OpenAtSelection
import tv.own.owntv.ui.components.mono.SideListFocus
import tv.own.owntv.ui.components.mono.SideListRow
import tv.own.owntv.ui.components.mono.pageListAlpha
import tv.own.owntv.ui.components.mono.SearchEntry
import tv.own.owntv.ui.components.mono.SearchEntryWidth
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.components.mono.showCentred
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import kotlin.math.abs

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
    title: String = stringResource(R.string.browse_all_categories),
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
    val focus = remember { PickerFocus() }
    // Typing ends at the selection or the field, not at the row that had focus.
    val stopTyping = { keep: String -> query = keep; backToField = keep.isEmpty() || matching(entries, keep).isEmpty(); focus.forget(); typing = null }
    PickerFollowEffect(focus, filtered, listState, still = menuOpen || typing != null)
    val list: @Composable (Modifier, Modifier) -> Unit = { place, row ->
        MonoCategoryRows(filtered, selectedKey, listState, hasMenu, onSelect, onLongPress, place) { at ->
            val key = filtered[at].item.key
            row.then(if (at == selectedIndex) Modifier.focusRequester(firstFocus) else Modifier)
                .focusRequester(focus.row(key))
                .onFocusChanged { if (it.hasFocus) focus.focused(key, at) }
        }
    }

    MonoSidePanelHost(
        title = if (typing == null) title else stringResource(R.string.browse_filter_categories_hint).trimEnd('…'),
        count = filtered.size,
        scrollable = false,
        edge = MonoPanelEdge.START,
        onBack = { if (typing == null) onDismiss() else { backToField = true; focus.forget(); typing = null } },
        hints = hints,
        hintHidden = menuOpen || typing != null,
        width = if (typing == null) MonoSidePanelDefaults.Width else FILTER_WIDTH,
    ) {
        val entry = typing
        if (entry == null) {
            val fieldFocus = remember { FocusRequester() }
            OpenAtSelection(listState, selectedIndex, if (backToField || filtered.isEmpty()) fieldFocus else firstFocus)
            PickerSearchRow(query, onClick = { typing = SearchEntry(query) }, modifier = Modifier.focusRequester(fieldFocus).onFocusChanged { if (it.hasFocus) focus.forget() })
            MonoSidePanelDivider()
            list(Modifier.fillMaxWidth().weight(1f, fill = false), Modifier)
        } else {
            FilterWindow(entry, listState, filtered.isEmpty(), { stopTyping(entry.result) }, { backToField = true; focus.forget(); typing = null }, list, Modifier.weight(1f))
        }
    }
}

/** The category the picker's focus is on, and its place. */
private class PickerFocus {
    private val rows = HashMap<LiveKey, FocusRequester>()
    private var key: LiveKey? = null
    private var at = 0

    /** Moved or gone with the focus on it; once. */
    private var displaced: LiveKey? = null

    fun row(key: LiveKey): FocusRequester = rows.getOrPut(key) { FocusRequester() }

    fun focused(key: LiveKey, at: Int) {
        this.key = key
        this.at = at
    }

    fun forget() { key = null; displaced = null }

    /** The category under the focus when it stands elsewhere in [keys] than before, or left. */
    fun displacedIn(keys: List<LiveKey>): LiveKey? = key?.takeIf { keys.getOrNull(at) != it }

    fun changed(displaced: LiveKey?) { this.displaced = displaced }

    /** Where focus belongs in [keys] now; null when it stands right. */
    fun takePlace(keys: List<LiveKey>): Int? = displaced?.takeIf { keys.isNotEmpty() }?.let { keys.placeAfterChange(it, at) }.also { displaced = null }
}

/** A category that was moved keeps the focus, and one that was hidden leaves it to its neighbour. */
@Composable
private fun PickerFollowEffect(focus: PickerFocus, entries: List<MonoPickerEntry>, listState: LazyListState, still: Boolean) {
    // Asked before the new rows are drawn: one that is gone takes the focus with it.
    val displaced = remember(entries) { focus.displacedIn(entries.map { it.item.key }) }
    LaunchedEffect(entries) { focus.changed(displaced) }
    LaunchedEffect(entries, still) {
        if (still) return@LaunchedEffect
        val keys = entries.map { it.item.key }
        val to = focus.takePlace(keys) ?: return@LaunchedEffect
        listState.showCentred(to)
        if (runCatching { focus.row(keys[to]).requestFocus() }.getOrDefault(false)) focus.focused(keys[to], to)
    }
}

/** Where [key] stands in a list that changed; what is now in its place [at] when it left. */
internal fun <K> List<K>.placeAfterChange(key: K, at: Int): Int = indexOf(key).takeIf { it >= 0 } ?: at.coerceIn(0, lastIndex.coerceAtLeast(0))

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

/** The picker's categories between two small arrows. [rowModifier] is given the row's place. */
@Composable
internal fun MonoCategoryRows(
    filtered: List<MonoPickerEntry>,
    selectedKey: LiveKey?,
    listState: LazyListState,
    hasMenu: (LiveRailItem) -> Boolean,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    modifier: Modifier,
    rowModifier: (Int) -> Modifier,
) {
    val rowHeight = LiveGuideMetrics.rowHeight()
    val listFocus = remember { SideListFocus() }
    MonoPanelList(listState, rowCount = filtered.size, modifier, rowHeight, LiveGuideMetrics.RowGap) {
        categoryRows(filtered, selectedKey, hasMenu, onSelect, onLongPress, wrapText = true, listFocus) { at -> rowModifier(at).heightIn(min = rowHeight) }
    }
}

/**
 * One low row for each category, in the picker and beside the timetable, in the look of the player's list: a white
 * card has the focus, the others fade a little with their distance from it, the chosen one is lit.
 * [wrapText] gives a long name a second line.
 */
internal fun LazyListScope.categoryRows(
    entries: List<MonoPickerEntry>,
    selectedKey: LiveKey?,
    hasMenu: (LiveRailItem) -> Boolean,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    wrapText: Boolean,
    listFocus: SideListFocus = SideListFocus(),
    rowModifier: (Int) -> Modifier,
) {
    val places: Map<Any, Int> = entries.withIndex().associate { (at, entry) -> entry.item.key to at }
    itemsIndexed(
        items = entries,
        key = { _, entry -> entry.item.key.toString() },
        contentType = { _, _ -> "mono_vod_picker_cat" },
    ) { idx, entry ->
        val item = entry.item
        val chosen = item.key == selectedKey
        MonoSideListItem(
            row = SideListRow(
                name = CategoryLabel(entry.name, entry.detail),
                icon = item.icon,
                // How many titles a closed category holds is the lock's business.
                count = entry.count.takeUnless { item.sealed },
                locked = item.locked,
                favourite = item.favourite,
                chosen = chosen,
            ),
            onClick = { onSelect(item) },
            onLongClick = { onLongPress(item) },
            twoLines = wrapText,
            alpha = { pageListAlpha(listFocus.key?.let(places::get)?.let { abs(idx - it) }, chosen) },
            modifier = rowModifier(idx).keyHint(categoryHint(hasMenu(item))).onFocusChanged { listFocus.changed(item.key, it.isFocused) },
        )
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
