package tv.own.owntv.features.settings.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import tv.own.owntv.R
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.settings.LocalSettingsPanel
import tv.own.owntv.features.settings.SettingsPanelState
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.MonoSettingsPaneFocus
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.LocalPopupEyebrow

internal data class MonoSettingsSectionItem(
    val index: Int,
    val key: String,
    val title: String,
    val icon: OwnTVIcon,
    val count: Int,
)

private val TWO_PANE_RAIL_WIDTH = 232.dp
private val WIDE_PANEL_BREAKPOINT = 560.dp

@Composable
internal fun MonoSettingsPageScaffold(
    group: String,
    count: String,
    searchQuery: String,
    onSearchQuery: (String) -> Unit,
    scroll: ScrollState,
    modifier: Modifier = Modifier,
    searchFocus: FocusRequester = remember { FocusRequester() },
    rowsFocus: FocusRequester = remember { FocusRequester() },
    panel: SettingsPanelState = remember { SettingsPanelState() },
    crumb: Boolean = true,
    panelTop: (@Composable ColumnScope.() -> Unit)? = null,
    parents: List<String> = emptyList(),
    tools: (@Composable RowScope.() -> Unit)? = null,
    searchAutoEdit: Boolean = false,
    onSearchActivate: (() -> Unit)? = null,
    toolbar: (@Composable RowScope.() -> Unit)? = null,
    list: (@Composable (Modifier) -> Unit)? = null,
    settingsRoot: Boolean = true,
    showSearch: Boolean = true,
    rows: @Composable ColumnScope.() -> Unit = {},
) {
    LaunchedEffect(searchQuery.isNotBlank()) { if (searchQuery.isNotBlank()) panel.help = null }
    val locale = LocalConfiguration.current.locales[0]
    val from = ((if (settingsRoot) listOf(stringResource(R.string.common_nav_settings)) else emptyList()) + parents).lastOrNull()
    val eyebrow = (if (from != null) stringResource(R.string.settings_breadcrumb_eyebrow, from, group) else group).uppercase(locale)

    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        CompositionLocalProvider(LocalSettingsPanel provides panel, LocalPopupEyebrow provides eyebrow) {
            Column(
                modifier
                    .fillMaxSize()
                    .background(MonoThemeTokens.colors.background)
                    .padding(
                        start = spacing.tvSafeHorizontal,
                        end = spacing.tvSafeHorizontal,
                        top = belowShellTop(72.dp, 72.dp),
                        bottom = spacing.tvSafeVertical,
                    ),
                verticalArrangement = Arrangement.spacedBy(spacing.md),
            ) {
                MonoPageHeaderBand(group, count, crumb, parents, settingsRoot, tools, showSearch, searchQuery, onSearchQuery, searchFocus, searchAutoEdit, onSearchActivate)
                if (toolbar != null) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically, content = toolbar)
                }
                MonoOptionsAndPanelArea(scroll, rowsFocus, panel, panelTop, list, rows, Modifier.weight(1f).fillMaxWidth())
            }
        }
    }
}

@Composable
private fun MonoPageHeaderBand(
    group: String,
    count: String,
    crumb: Boolean,
    parents: List<String>,
    settingsRoot: Boolean,
    tools: (@Composable RowScope.() -> Unit)?,
    showSearch: Boolean,
    searchQuery: String,
    onSearchQuery: (String) -> Unit,
    searchFocus: FocusRequester,
    searchAutoEdit: Boolean,
    onSearchActivate: (() -> Unit)?,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val type = MonoThemeTokens.typography
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            if (crumb) {
                ((if (settingsRoot) listOf(stringResource(R.string.common_nav_settings)) else emptyList()) + parents).takeLast(1).forEach { p ->
                    MonoText(p, style = type.title, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    OwnTVIcon(OwnTVIcon.CHEVRON, colors.onSurfaceMuted, Modifier.size(18.dp))
                }
            }
            MonoText(group, style = type.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (count.isNotBlank()) {
                MonoText(count.westernDigits(), style = type.label, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (tools != null) Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically, content = tools)
        if (showSearch) {
            MonoSettingsSearchField(
                query = searchQuery,
                onQueryChange = onSearchQuery,
                placeholder = stringResource(R.string.more_settings_search),
                modifier = Modifier.widthIn(max = if (tools != null) 220.dp else 300.dp).focusRequester(searchFocus),
                autoEdit = searchAutoEdit,
                onActivate = onSearchActivate,
            )
        }
    }
}

@Composable
internal fun MonoTwoPaneSettingsScaffold(
    sections: List<MonoSettingsSectionItem>,
    selectedGroup: Int,
    onSelectGroup: (Int) -> Unit,
    headerTitle: String,
    headerCount: String,
    searching: Boolean,
    searchQuery: String,
    onSearchQuery: (String) -> Unit,
    onActivateSearch: () -> Unit,
    scroll: ScrollState,
    panel: SettingsPanelState,
    searchFocus: FocusRequester,
    rowsFocus: FocusRequester,
    searchAutoEdit: Boolean,
    panelTop: (@Composable ColumnScope.() -> Unit)?,
    paneFocus: MonoSettingsPaneFocus,
    onPaneFocusChange: (MonoSettingsPaneFocus) -> Unit,
    allowBackToRail: Boolean,
    modifier: Modifier = Modifier,
    rows: @Composable ColumnScope.() -> Unit,
) {
    LaunchedEffect(searchQuery.isNotBlank()) { if (searchQuery.isNotBlank()) panel.help = null }
    val locale = LocalConfiguration.current.locales[0]
    val eyebrow = stringResource(R.string.settings_breadcrumb_eyebrow, stringResource(R.string.common_nav_settings), headerTitle).uppercase(locale)
    val railItemFocus = remember(sections.size) { List(sections.size) { FocusRequester() } }
    val scope = rememberCoroutineScope()
    val enterContent: () -> Unit = {
        scope.launch {
            withFrameNanos { }
            runCatching { rowsFocus.requestFocus() }
        }
    }
    BackHandler(enabled = allowBackToRail && paneFocus == MonoSettingsPaneFocus.CONTENT && !searching && panel.editor == null) {
        runCatching { railItemFocus.getOrNull(selectedGroup)?.requestFocus() }
    }
    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        CompositionLocalProvider(LocalSettingsPanel provides panel, LocalPopupEyebrow provides eyebrow) {
            Row(
                modifier.fillMaxSize().background(MonoThemeTokens.colors.background)
                    .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = belowShellTop(72.dp, 72.dp), bottom = spacing.tvSafeVertical),
                horizontalArrangement = Arrangement.spacedBy(spacing.xl),
            ) {
                MonoSettingsSectionRail(sections, selectedGroup, railItemFocus, onSelectGroup, enterContent, {
                    onActivateSearch(); scope.launch { withFrameNanos { }; runCatching { searchFocus.requestFocus() } }
                }) { if (it) onPaneFocusChange(MonoSettingsPaneFocus.RAIL) }
                MonoSettingsRightPane(
                    headerTitle, headerCount, searchQuery, onSearchQuery, searchFocus, searchAutoEdit, scroll, rowsFocus, panel, panelTop, rows,
                    Modifier.weight(1f).fillMaxHeight().onFocusChanged { if (it.hasFocus) onPaneFocusChange(MonoSettingsPaneFocus.CONTENT) },
                )
            }
        }
    }
}

@Composable
private fun MonoSettingsRightPane(
    headerTitle: String,
    headerCount: String,
    searchQuery: String,
    onSearchQuery: (String) -> Unit,
    searchFocus: FocusRequester,
    searchAutoEdit: Boolean,
    scroll: ScrollState,
    rowsFocus: FocusRequester,
    panel: SettingsPanelState,
    panelTop: (@Composable ColumnScope.() -> Unit)?,
    rows: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        MonoPageHeaderBand(headerTitle, headerCount, false, emptyList(), true, null, true, searchQuery, onSearchQuery, searchFocus, searchAutoEdit, null)
        MonoOptionsAndPanelArea(scroll, rowsFocus, panel, panelTop, null, rows, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun MonoSettingsSectionRail(
    sections: List<MonoSettingsSectionItem>,
    selectedGroup: Int,
    railItemFocus: List<FocusRequester>,
    onSelectGroup: (Int) -> Unit,
    onEnterContent: () -> Unit,
    onActivateSearch: () -> Unit,
    onFocusChanged: (Boolean) -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val listState = rememberLazyListState()
    var focusedIndex by remember { mutableIntStateOf(selectedGroup) }
    var railFocused by remember { mutableIntStateOf(0) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val enterKey = if (rtl) Key.DirectionLeft else Key.DirectionRight

    LaunchedEffect(focusedIndex, railFocused) {
        if (railFocused > 0 && focusedIndex in sections.indices && focusedIndex != selectedGroup) {
            delay(120)
            onSelectGroup(focusedIndex)
        }
    }
    LaunchedEffect(selectedGroup) {
        if (selectedGroup in sections.indices) listState.animateScrollToItem(selectedGroup)
    }

    Column(
        Modifier
            .width(TWO_PANE_RAIL_WIDTH)
            .fillMaxHeight()
            .background(colors.surface, shapes.sheet)
            .padding(spacing.md)
            .onFocusChanged {
                railFocused = if (it.hasFocus) 1 else 0
                onFocusChanged(it.hasFocus)
            }
            .focusProperties { onEnter = { runCatching { railItemFocus.getOrNull(selectedGroup)?.requestFocus() } } }
            .focusGroup(),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        MonoText(stringResource(R.string.common_nav_settings), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoRailSearchButton(onClick = onActivateSearch)
        MonoRailGroupList(sections, selectedGroup, listState, railItemFocus, enterKey, onSelectGroup, onEnterContent, { focusedIndex = it }, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun MonoRailGroupList(
    sections: List<MonoSettingsSectionItem>,
    selectedGroup: Int,
    listState: androidx.compose.foundation.lazy.LazyListState,
    railItemFocus: List<FocusRequester>,
    enterKey: Key,
    onSelectGroup: (Int) -> Unit,
    onEnterContent: () -> Unit,
    onFocusedIndex: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = listState,
        modifier = modifier,
        contentPadding = PaddingValues(vertical = MonoThemeTokens.spacing.xs),
        verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        itemsIndexed(sections, key = { _, s -> s.key }, contentType = { _, _ -> "settings_group" }) { i, item ->
            MonoRailGroupRow(
                item = item,
                selected = i == selectedGroup,
                modifier = Modifier
                    .focusRequester(railItemFocus[i])
                    .onFocusChanged { if (it.isFocused) onFocusedIndex(i) }
                    .onPreviewKeyEvent { e ->
                        if (e.key == enterKey && e.type == KeyEventType.KeyDown) {
                            onSelectGroup(i); onEnterContent(); true
                        } else false
                    },
                onClick = { onSelectGroup(i); onEnterContent() },
            )
        }
    }
}

@Composable
private fun MonoRailSearchButton(onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.background else colors.onSurfaceMuted
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (focused) colors.onBackground else colors.surfaceVariant, shapes.pill)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, fg, Modifier.size(16.dp))
        MonoText(stringResource(R.string.common_search_hint), style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun MonoRailGroupRow(
    item: MonoSettingsSectionItem,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.onBackground
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = if (focused) colors.background else colors.onBackground
    val iconColor = when {
        focused -> colors.background
        selected -> colors.accent
        else -> colors.onSurfaceMuted
    }
    val countColor = if (focused) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .background(bg, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(item.icon, iconColor, Modifier.size(18.dp))
        MonoText(item.title, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (item.count > 0 || item.index == 0) {
            MonoText(formatSettingsCount(item.count), style = MonoThemeTokens.typography.meta, color = countColor, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MonoOptionsAndPanelArea(
    scroll: ScrollState,
    rowsFocus: FocusRequester,
    panel: SettingsPanelState,
    panelTop: (@Composable ColumnScope.() -> Unit)?,
    list: (@Composable (Modifier) -> Unit)?,
    rows: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val help = panel.help
    val editor = panel.editor
    val hasPanel = help != null || panelTop != null || editor != null
    BoxWithConstraints(modifier) {
        val wide = maxWidth >= WIDE_PANEL_BREAKPOINT
        if (!wide && editor != null) {
            MonoRightPanelCard(panel, help, panelTop, Modifier.fillMaxSize())
        } else {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(spacing.lg)) {
                val optionsModifier = Modifier.weight(if (wide && hasPanel) 0.58f else 1f).fillMaxHeight()
                if (list != null) {
                    list(optionsModifier)
                } else {
                    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
                        Column(
                            optionsModifier
                                .focusRequester(rowsFocus)
                                .focusGroup()
                                .verticalScroll(scroll)
                                .padding(bottom = spacing.xl),
                            verticalArrangement = Arrangement.spacedBy(spacing.xs),
                            content = rows,
                        )
                    }
                }
                if (wide && hasPanel) {
                    MonoRightPanelCard(panel, help, panelTop, Modifier.weight(0.42f).fillMaxHeight())
                }
            }
        }
    }
}

@Composable
private fun MonoRightPanelCard(
    panel: SettingsPanelState,
    help: tv.own.owntv.features.settings.SettingHelp?,
    panelTop: (@Composable ColumnScope.() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val editor = panel.editor
    Column(
        modifier
            .background(colors.surface, MonoThemeTokens.shapes.sheet)
            .padding(spacing.lg),
    ) {
        if (editor != null) {
            MonoSettingPanelEditor(editor, help, onClosed = { panel.opener?.let { r -> runCatching { r.requestFocus() } } })
        } else {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())) {
                if (panelTop != null && help?.extra == null) panelTop()
                if (help != null) MonoSettingPanelBody(help)
                Spacer(Modifier.height(spacing.xs))
            }
        }
    }
}
