package tv.own.owntv.features.live.mono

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
import androidx.compose.runtime.withFrameNanos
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
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.i18n.HorizontalDirection
import tv.own.owntv.core.i18n.horizontalDirection
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.jumpLazyListTo
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import tv.own.owntv.ui.shared.epg.isolated

/**
 * Compact start-side category rail (~148dp, RTL-aware) paired directly beside the EPG grid:
 * compact top search/filter trigger (`🔍`) + 33dp vertical category items fitting ~9–10 rows.
 */
@Composable
internal fun MonoLiveCategoryRail(
    railItems: List<LiveRailItem>,
    selectedKey: LiveKey,
    searchQuery: String,
    listState: LazyListState,
    railFocus: FocusRequester,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    onOpenFilter: () -> Unit,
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
            .width(MonoLiveMetrics.CategoryRailWidth)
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
        verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
    ) {
        MonoRailFilterTrigger(
            query = searchQuery,
            onClick = onOpenFilter,
            onUp = onRequestTopBar,
            modifier = Modifier.focusRequester(searchFocus),
        )
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(MonoLiveMetrics.CategoryItemGap),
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
                contentType = { _, _ -> "mono_live_cat" },
            ) { index, item ->
                val active = item.key == selectedKey
                val label = monoCategoryLabel(item)
                MonoRailCategoryItem(
                    label = label,
                    detail = item.label?.detail,
                    icon = item.icon,
                    locked = item.locked,
                    active = active,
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
    label: String,
    detail: String?,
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
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.meta.control().copy(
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
        if (detail != null) MonoCategoryDetail(detail, if (focused) colors.onFocusMuted else colors.onSurfaceMuted, Modifier.weight(0.6f))
        if (locked) {
            OwnTVIcon(OwnTVIcon.LOCK, iconTint, Modifier.size(12.dp))
        }
    }
}

/** What tells a category apart from another of the same name, after that name. */
@Composable
internal fun MonoCategoryDetail(detail: String, color: Color, modifier: Modifier = Modifier) {
    MonoText(
        text = detail.westernDigits(),
        style = MonoThemeTokens.typography.meta.copy(fontSize = 13.sp, lineHeight = 18.sp),
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDirection = TextDirection.Content,
        textAlign = TextAlign.Start,
        modifier = modifier,
    )
}

/** A category's name alone; a row shows its detail beside it ([MonoCategoryDetail]). */
@Composable
internal fun monoCategoryLabel(item: LiveRailItem): String = (item.label?.name ?: item.displayLabel()).westernDigits()

/** Name and detail in one line, for a title. */
@Composable
internal fun monoCategoryTitle(item: LiveRailItem): String =
    listOfNotNull(monoCategoryLabel(item), item.label?.detail?.westernDigits()).joinToString(" ") { isolated(it) }

/** A playlist's divider as a section title across the list; a plain line when it has no text. */
@Composable
internal fun MonoLiveHeadingRow(title: String) {
    val colors = MonoThemeTokens.colors
    Row(
        Modifier.fillMaxWidth().height(MonoLiveMetrics.HeadingHeight).padding(horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (title.isNotEmpty()) {
            MonoText(
                text = title.westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f, fill = false).semantics { heading() },
            )
        }
        Box(Modifier.weight(1f).height(1.dp).background(colors.onBackground.copy(alpha = 0.18f)))
    }
}
