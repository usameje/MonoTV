package tv.own.owntv.features.live

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderName
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.formatCount
import tv.own.owntv.ui.components.mono.MonoInlineSearchField
import tv.own.owntv.ui.components.mono.MonoTagChip
import tv.own.owntv.ui.components.trapVerticalFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.shownColor

/** One category row rendered in the Mono categories sheet or separate column. */
internal data class LiveCategoryEntry(
    val item: LiveRailItem,
    val label: String,
    val name: ProviderName?,
    val icon: OwnTVIcon?,
    val count: Int?,
    val mark: PlaylistMark?,
)

/** Builds the display entries and shared-country heading for Live TV, EPG, Movies, and Series categories. */
@Composable
internal fun liveCategoryEntries(
    railItems: List<LiveRailItem>,
    railCounts: Map<LiveKey, Int>,
): Pair<List<LiveCategoryEntry>, String> {
    val recentLabel = stringResource(R.string.content_category_recently_watched)
    val entries = railItems.map { item ->
        val label = if (item.key == LiveKey.History) recentLabel else item.displayLabel()
        val parsed = if (item.key is LiveKey.Folder || item.key is LiveKey.Custom) ProviderTags.parse(label) else null
        LiveCategoryEntry(
            item = item,
            label = parsed?.name ?: label,
            name = parsed,
            icon = when (item.key) {
                LiveKey.Favorites -> OwnTVIcon.FAVORITE
                LiveKey.History -> OwnTVIcon.HISTORY
                LiveKey.Catchup -> OwnTVIcon.REWIND
                LiveKey.All -> OwnTVIcon.LIVE_TV
                else -> if (item.locked) OwnTVIcon.LOCK else null
            },
            count = if (item.sealed) null else railCounts[item.key],
            mark = null,
        )
    }
    val groupCountry = ProviderTags.sharedCountry(entries.mapNotNull { it.name })
    val labelled = entries.map { e -> e.name?.let { e.copy(label = ProviderTags.groupLabel(it, groupCountry)) } ?: e }
    val heading = (if (groupCountry != null) stringResource(R.string.content_live_groups_country, groupCountry) else stringResource(R.string.content_live_groups))
        .uppercase(Locale.current.platformLocale)
    return labelled to heading
}

/**
 * Mono category list rendered either as a near-opaque floating sheet (`sheet = true`) or a flat
 * side column (`sheet = false`). Shared by Live TV, EPG, Movies, Series, and in-player overlays.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun LiveCategories(
    entries: List<LiveCategoryEntry>,
    selectedIndex: Int,
    groupsHeading: String,
    sheet: Boolean,
    listState: LazyListState,
    onSelect: (Int) -> Unit,
    onLongSelect: (Int) -> Unit,
    onNavigateRight: () -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
    focusRowIndex: Int? = null,
    onRowFocused: () -> Unit = {},
    onRowFocus: (Int) -> Unit = {},
    sheetTitle: String = stringResource(R.string.content_category_browser_title),
    sheetHint: String = stringResource(R.string.common_nav_live_tv),
    searchQuery: String? = null,
    onSearchQueryChange: ((String) -> Unit)? = null,
    onSearchEditingChange: (Boolean) -> Unit = {},
) {
    var localQuery by remember { mutableStateOf("") }
    val query = searchQuery ?: localQuery
    val setQuery: (String) -> Unit = onSearchQueryChange ?: { localQuery = it }
    val visible = remember(entries, query) {
        val q = query.trim()
        if (q.isEmpty()) entries.indices.toList() else entries.indices.filter { entries[it].label.contains(q, ignoreCase = true) }
    }
    val rowFocusers = remember(visible.size) { List(visible.size) { FocusRequester() } }
    val searchFocus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    var hasFocus by remember { mutableStateOf(false) }

    LaunchedEffect(selectedIndex) {
        val pos = visible.indexOf(selectedIndex)
        if (!hasFocus || pos < 0) return@LaunchedEffect
        runCatching { listState.scrollToItem(pos + 1) }
        withFrameNanos { }
        runCatching { rowFocusers[pos].requestFocus() }
    }
    LaunchedEffect(focusRowIndex, visible) {
        val target = focusRowIndex ?: return@LaunchedEffect
        visible.indexOf(target).takeIf { it >= 0 }?.let { pos ->
            if (!runCatching { rowFocusers[pos].requestFocus() }.getOrDefault(false)) {
                runCatching { listState.scrollToItem(pos + 1) }
                withFrameNanos { }
                runCatching { rowFocusers[pos].requestFocus() }
            }
        }
        onRowFocused()
    }
    BackHandler(enabled = hasFocus && query.isNotEmpty()) {
        setQuery("")
        scope.launch {
            runCatching { listState.scrollToItem(0) }
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }

    val firstGroup = entries.indexOfFirst { it.item.key is LiveKey.Folder || it.item.key is LiveKey.Custom }
    val rightKey = Modifier.onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { onNavigateRight(); true } else false
    }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Column(
        modifier.then(
            if (sheet) {
                Modifier
                    .background(colors.popupSurface, shapes.sheet)
                    .border(1.dp, colors.popupBorder, shapes.sheet)
                    .padding(horizontal = spacing.md, vertical = spacing.lg)
            } else {
                Modifier
            },
        ),
    ) {
        if (sheet) {
            Row(
                Modifier.fillMaxWidth().padding(start = spacing.sm, end = spacing.sm, bottom = spacing.md),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoText(sheetTitle, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                MonoText(sheetHint, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = spacing.sm))
            }
        }
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .onFocusChanged { hasFocus = it.hasFocus }
                    .focusProperties {
                        onEnter = {
                            val pos = visible.indexOf(selectedIndex)
                            val target = if (pos in rowFocusers.indices) rowFocusers[pos] else searchFocus
                            if (!runCatching { target.requestFocus() }.getOrDefault(false)) {
                                scope.launch {
                                    runCatching { listState.scrollToItem(if (pos >= 0) pos + 1 else 0) }
                                    withFrameNanos { }
                                    runCatching { target.requestFocus() }
                                }
                            }
                        }
                    }
                    .trapVerticalFocusExit()
                    .focusGroup(),
                contentPadding = PaddingValues(vertical = spacing.xs),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                item(key = "__search__", contentType = "cat_search") {
                    MonoInlineSearchField(
                        query = query,
                        onQueryChange = setQuery,
                        placeholder = stringResource(R.string.content_search_categories).trimEnd('…'),
                        onEditingChange = onSearchEditingChange,
                        height = 38.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = spacing.sm)
                            .focusRequester(searchFocus)
                            .then(if (query.isEmpty()) rightKey else Modifier),
                    )
                }
                visible.forEachIndexed { pos, index ->
                    val entry = entries[index]
                    if (index == firstGroup && query.isBlank()) {
                        item(key = "__groups__", contentType = "cat_heading") {
                            MonoText(
                                text = groupsHeading,
                                style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                                color = colors.onSurfaceMuted,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(start = spacing.sm, top = spacing.sm, bottom = spacing.xs),
                            )
                        }
                    }
                    item(key = entry.item.key.toString(), contentType = "cat_row") {
                        MonoCategoryRow(
                            entry = entry,
                            selected = index == selectedIndex,
                            onClick = { onSelect(index) },
                            onLongClick = { onLongSelect(index) },
                            modifier = Modifier
                                .focusRequester(rowFocusers[pos])
                                .then(rightKey)
                                .onFocusChanged { if (it.hasFocus) onRowFocus(index) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun MonoCategoryRow(
    entry: LiveCategoryEntry,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = when {
        focused -> colors.onFocus
        selected -> colors.accent
        else -> colors.onBackground
    }
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = spacing.sm, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(3.dp)
                .height(18.dp)
                .background(
                    when {
                        selected && focused -> colors.onFocus
                        selected -> colors.accent
                        else -> Color.Transparent
                    },
                    MonoThemeTokens.shapes.pill,
                ),
        )
        entry.icon?.let { OwnTVIcon(it, if (focused) colors.onFocus else if (selected) colors.accent else colors.onSurfaceMuted, Modifier.size(16.dp)) }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            MonoText(
                text = entry.label,
                style = MonoThemeTokens.typography.label.copy(fontWeight = if (selected || focused) FontWeight.SemiBold else FontWeight.Medium),
                color = fg,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            val tags = entry.name?.tags.orEmpty()
            if (tags.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    tags.forEach { MonoTagChip(it, onFocusSurface = focused) }
                }
            }
        }
        entry.count?.let {
            MonoText(
                text = formatCount(it).westernDigits(),
                style = MonoThemeTokens.typography.meta.copy(fontFeatureSettings = "tnum"),
                color = muted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        entry.mark?.let { m ->
            Box(Modifier.size(6.dp).background(if (focused) colors.onFocus else m.shownColor, CircleShape))
        }
    }
}
