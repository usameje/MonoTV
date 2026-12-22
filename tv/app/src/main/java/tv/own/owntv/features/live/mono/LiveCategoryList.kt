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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.focusCategory
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** How long focus rests on an entry before its channels are shown. */
private const val LIST_REST_MS = 300L
private val ENTRY_HEIGHT = 36.dp

/** What the category list does; the page decides. */
internal class LiveListActions(
    val onSearch: () -> Unit,
    /** OK on an entry. */
    val onOpen: (LiveRailItem) -> Unit,
    /** Focus rested on another entry than the chosen one. */
    val onRest: (LiveRailItem) -> Unit,
    /** Towards the cards. */
    val onEnter: (LiveRailItem?) -> Unit,
    val onMenu: (LiveRailItem) -> Unit,
    /** Focus moved to another entry: nothing may pull it into the cards any more. */
    val onWalk: () -> Unit,
    val onUp: () -> Unit,
)

/** Search, the built-in lists and the categories. Focus shows by the outline alone, the chosen entry by its fill. */
@Composable
internal fun LiveCategoryList(
    items: List<LiveRailItem>,
    selectedKey: LiveKey,
    query: String,
    focus: LiveListFocus,
    paging: MonoChPaging,
    actions: LiveListActions,
    modifier: Modifier = Modifier,
) {
    val selected = remember(items, selectedKey) { items.indexOfFirst { it.key == selectedKey } }
    var onEntry by remember { mutableStateOf<LiveRailItem?>(null) }
    val layoutDirection = LocalLayoutDirection.current
    val latest by rememberUpdatedState(actions)
    val chosen by rememberUpdatedState(selectedKey)

    SideEffect { focus.selectedRow = selected.takeIf { it >= 0 } }
    LaunchedEffect(focus.asked) { if (focus.asked > 0) focusCategory(focus) }
    LaunchedEffect(selected) {
        if (focus.hasFocus) return@LaunchedEffect
        focus.focusedRow = selected.coerceAtLeast(0)
        if (selected >= 0 && !focus.onScreen(selected)) runCatching { focus.list.scrollToItem(selected) }
    }
    // Walking past hundreds of categories reads none of them.
    LaunchedEffect(Unit) {
        snapshotFlow { onEntry }.collectLatest { item ->
            if (item == null) return@collectLatest
            delay(LIST_REST_MS)
            if (item.key != chosen) latest.onRest(item)
        }
    }

    Column(
        modifier
            .width(MonoLiveMetrics.CategoryRailWidth)
            .onFocusChanged { focus.hasFocus = it.hasFocus; if (!it.hasFocus) onEntry = null }
            .focusProperties {
                onEnter = {
                    val row = focus.focusedRow.coerceIn(0, (items.size - 1).coerceAtLeast(0))
                    // An entry scrolled away cannot take focus: the list brings it back first.
                    if (!focus.onScreen(row) || !focus.focusRow(row)) { focus.focusSearch(); focus.request() }
                }
            }
            .onPreviewKeyEvent { e ->
                val way = e.key.horizontalDirection(layoutDirection) ?: return@onPreviewKeyEvent false
                if (e.type == KeyEventType.KeyDown && way == HorizontalDirection.END) latest.onEnter(onEntry)
                true
            }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
    ) {
        SearchEntry(query, { latest.onSearch() }, { latest.onUp() }, Modifier.focusRequester(focus.search)) { onEntry = null }
        EntryList(items, selectedKey, focus, { focus.hasFocus }, paging, { latest }, Modifier.weight(1f)) { onEntry = it }
    }
}

@Composable
private fun EntryList(
    items: List<LiveRailItem>,
    selectedKey: LiveKey,
    focus: LiveListFocus,
    hasFocus: () -> Boolean,
    paging: MonoChPaging,
    actions: () -> LiveListActions,
    modifier: Modifier,
    onFocused: (LiveRailItem) -> Unit,
) {
    val scope = rememberCoroutineScope()
    LazyColumn(
        state = focus.list,
        contentPadding = PaddingValues(bottom = MonoThemeTokens.spacing.sm),
        verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
        modifier = modifier.fillMaxWidth().chNavPaging(
            enabled = paging.enabled,
            upSkip = paging.upSkip,
            downSkip = paging.downSkip,
            isFocused = hasFocus,
            lastIndex = { items.lastIndex },
            currentTargetIndex = { focus.focusedRow },
            onJumpToIndex = { row ->
                focus.focusedRow = row
                scope.jumpLazyListTo(focus.list, row) { focus.focusRow(row) }
            },
        ),
    ) {
        itemsIndexed(items, key = { _, item -> item.key.toString() }, contentType = { _, _ -> "live_entry" }) { index, item ->
            CategoryEntry(
                item = item,
                active = item.key == selectedKey,
                onFocused = {
                    focus.focusedRow = index
                    actions().onWalk()
                    onFocused(item)
                },
                onClick = { actions().onOpen(item) },
                onMenu = { actions().onMenu(item) },
                onUp = if (index == 0) fun() { focus.focusSearch() } else null,
                modifier = Modifier.focusRequester(focus.row(index)),
            )
        }
    }
}

@Composable
private fun CategoryEntry(
    item: LiveRailItem,
    active: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onUp: (() -> Unit)?,
    modifier: Modifier,
) {
    val colors = MonoThemeTokens.colors
    ListRow(onClick, onMenu, onUp, active, modifier.onFocusChanged { if (it.isFocused) onFocused() }) { focused ->
        val ink = if (focused || active) colors.onBackground else colors.onSurfaceMuted
        val iconInk = if (active) colors.accent else ink
        item.icon?.let { OwnTVIcon(it, iconInk, Modifier.size(14.dp)) }
        MonoCategoryName(
            label = monoCategoryLabel(item),
            style = MonoThemeTokens.typography.meta.control().copy(fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal),
            color = ink,
            detailColor = colors.onSurfaceMuted,
            modifier = Modifier.weight(1f),
        )
        if (item.locked) OwnTVIcon(OwnTVIcon.LOCK, iconInk, Modifier.size(13.dp))
    }
}

@Composable
private fun SearchEntry(query: String, onClick: () -> Unit, onUp: () -> Unit, modifier: Modifier, onFocused: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val searching = query.isNotBlank()
    ListRow(onClick, onClick, onUp, searching, modifier.onFocusChanged { if (it.isFocused) onFocused() }) { focused ->
        val ink = if (focused || searching) colors.onBackground else colors.onSurfaceMuted
        OwnTVIcon(OwnTVIcon.SEARCH, if (searching) colors.accent else ink, Modifier.size(15.dp))
        MonoText(
            text = if (searching) query.westernDigits() else stringResource(R.string.common_search),
            style = MonoThemeTokens.typography.meta.control(),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
    }
}

/** One line of the list: OK, hold OK or Menu, and Up out of the first one. */
@Composable
private fun ListRow(
    onClick: () -> Unit,
    onMenu: () -> Unit,
    onUp: (() -> Unit)?,
    active: Boolean,
    modifier: Modifier,
    content: @Composable RowScope.(focused: Boolean) -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .fillMaxWidth()
            .height(ENTRY_HEIGHT)
            .monoFocusBorder(focused, shape, colors.accent)
            .background(if (active) colors.surfaceVariant else Color.Transparent, shape)
            .onPreviewKeyEvent { e ->
                val action = when {
                    e.key == Key.DirectionUp && onUp != null -> onUp
                    e.key == Key.Menu -> onMenu
                    else -> return@onPreviewKeyEvent false
                }
                if (e.type == KeyEventType.KeyDown) action()
                true
            }
            .combinedClickable(interactionSource = interaction, indication = null, onLongClick = onMenu, onClick = onClick)
            .semantics { selected = active }
            .padding(horizontal = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) { content(focused) }
}
