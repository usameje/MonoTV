package tv.own.owntv.features.vod.mono

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.MonoHintState
import tv.own.owntv.ui.components.mono.MonoTextInputPanel
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
) {
    val hints = remember { MonoHintState() }
    var query by remember { mutableStateOf("") }
    var searchOpen by remember { mutableStateOf(false) }
    val firstFocus = remember { FocusRequester() }

    val filtered = remember(entries, query) { matching(entries, query) }
    val selectedIndex = remember(filtered, selectedKey) {
        if (selectedKey == null) 0 else filtered.indexOfFirst { it.item.key == selectedKey }.coerceAtLeast(0)
    }

    val listState = rememberLazyListState(selectedIndex)
    OpenAtSelection(listState, selectedIndex, firstFocus)

    MonoSidePanelHost(
        title = stringResource(R.string.browse_all_categories),
        count = filtered.size,
        scrollable = false,
        edge = MonoPanelEdge.START,
        onBack = onDismiss,
        hints = hints,
        hintHidden = menuOpen || searchOpen,
    ) {
        PickerSearchRow(
            query = query,
            onClick = { searchOpen = true },
            modifier = if (filtered.isEmpty()) Modifier.focusRequester(firstFocus) else Modifier,
        )
        MonoSidePanelDivider()
        PickerList(
            filtered, selectedKey, listState, selectedIndex, firstFocus, onSelect, onLongPress,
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

/** Only the provider's and the custom categories have a menu to hold OK for; the built-in lists have none. */
internal val LiveRailItem.canBeManaged: Boolean get() = key is LiveKey.Folder || key is LiveKey.Custom

/** What the hint bar says on a category: nothing where holding OK does nothing. */
internal val LiveRailItem.hint: MonoHint? get() = MonoHint.OPEN.takeIf { canBeManaged }

/** What the picker lists: All, the provider's and the custom categories. Favorites are My List, History is in Library. */
internal fun monoPickerItems(railItems: List<LiveRailItem>): List<LiveRailItem> =
    railItems.filter { it.key != LiveKey.Favorites && it.key != LiveKey.History }

/** The categories whose name or detail holds [query]. */
private fun matching(entries: List<MonoPickerEntry>, query: String): List<MonoPickerEntry> {
    val needle = query.trim()
    return if (needle.isEmpty()) entries
    else entries.filter { it.name.contains(needle, ignoreCase = true) || it.detail?.contains(needle, ignoreCase = true) == true }
}

/** The rows between the two arrows. The arrows have their room at all times, so nothing moves when one goes. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PickerList(
    filtered: List<MonoPickerEntry>,
    selectedKey: LiveKey?,
    listState: LazyListState,
    selectedIndex: Int,
    selectedFocus: FocusRequester,
    onSelect: (LiveRailItem) -> Unit,
    onLongPress: (LiveRailItem) -> Unit,
    modifier: Modifier,
) {
    val more by remember(listState) { derivedStateOf { listState.layoutInfo.pickerMore() } }
    Column(modifier) {
        MoreArrow(OwnTVIcon.CHEVRON_UP) { more.above }
        CompositionLocalProvider(LocalBringIntoViewSpec provides centreScrollSpec) {
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.weight(1f, fill = false),
            ) {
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
                        modifier = Modifier.keyHint(item.hint).then(if (idx == selectedIndex) Modifier.focusRequester(selectedFocus) else Modifier),
                    )
                }
            }
        }
        MoreArrow(OwnTVIcon.CHEVRON_DOWN) { more.below }
    }
}

/** More categories lie that way. Only a sign: it takes no focus. */
@Composable
private fun MoreArrow(icon: OwnTVIcon, shown: () -> Boolean) {
    Box(Modifier.fillMaxWidth().height(ARROW_ROOM), contentAlignment = Alignment.Center) {
        OwnTVIcon(icon, MonoThemeTokens.colors.onSurfaceMuted, Modifier.size(ARROW_ROOM).graphicsLayer { alpha = if (shown()) 1f else 0f })
    }
}

private val ARROW_ROOM = 14.dp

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
