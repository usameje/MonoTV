package tv.own.owntv.features.settings.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.core.theme.PopupSizeScale
import tv.own.owntv.features.downloads.recordingWhen
import tv.own.owntv.features.settings.PanelEditor
import tv.own.owntv.features.settings.PanelPicker
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.stage.PlaylistMark
import tv.own.owntv.ui.stage.StagePlaylistMark
import tv.own.owntv.ui.theme.LocalPopupFontScaleFactor
import tv.own.owntv.ui.theme.LocalUiFontScaleFactor

@Composable
internal fun MonoSettingPanelHeading(text: String, modifier: Modifier = Modifier) {
    val locale = LocalConfiguration.current.locales[0]
    MonoText(
        text = text.uppercase(locale),
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier.padding(bottom = MonoThemeTokens.spacing.xs),
    )
}

@Composable
internal fun MonoSettingPanelLine(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
        MonoText(label, style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoText(value.westernDigits(), style = MonoThemeTokens.typography.label, color = MonoThemeTokens.colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MonoSettingPanelBody(help: SettingHelp) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    if (help.title.isNotEmpty()) MonoSettingPanelHeading(help.title)
    if (help.text.isNotEmpty()) {
        MonoText(help.text.westernDigits(), style = MonoThemeTokens.typography.body, color = colors.onBackground)
    }
    help.extra?.invoke()
    if (help.choices.isNotEmpty()) {
        MonoPanelDivider()
        MonoSettingPanelHeading(stringResource(R.string.settings_panel_choices))
        MonoHelpChoicesList(help.choices, help.chosen, help.recommended)
    }
    if (help.hints.isNotEmpty()) {
        MonoKeyHints(help.hints, Modifier.padding(top = spacing.lg))
    }
    help.footer?.invoke()
}

@Composable
private fun MonoHelpChoicesList(choices: List<String>, chosen: Int, recommended: Int) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        choices.forEachIndexed { i, label ->
            val on = i == chosen
            Row(Modifier.heightIn(min = 32.dp), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                MonoRadio(on)
                MonoText(
                    text = label.westernDigits(),
                    style = MonoThemeTokens.typography.label,
                    color = if (on) colors.onBackground else colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (i == recommended) MonoTag(stringResource(R.string.settings_panel_recommended), accentTint = true)
            }
        }
    }
}

@Composable
internal fun ColumnScope.MonoSettingPanelEditor(
    editor: PanelEditor,
    help: SettingHelp?,
    onClosed: () -> Unit,
) {
    val view = LocalView.current
    DisposableEffect(editor.owner) { onDispose { view.post { onClosed() } } }
    BackHandler { editor.onDismiss() }
    if (help != null && help.title.isNotEmpty()) MonoSettingPanelHeading(help.title)
    if (help != null && help.text.isNotEmpty()) {
        MonoText(
            help.text.westernDigits(),
            style = MonoThemeTokens.typography.body,
            color = MonoThemeTokens.colors.onSurfaceMuted,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
    MonoPanelDivider()
    editor.content(this, help)
}

@Composable
internal fun ColumnScope.MonoPanelChoices(
    picker: PanelPicker,
    help: SettingHelp?,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val shown = if (picker.searchable && query.isNotBlank()) {
        picker.options.filter { it.second.contains(query.trim(), ignoreCase = true) }
    } else picker.options
    val selIndex = shown.indexOfFirst { it.first == picker.selected }.coerceAtLeast(0)
    val first = remember { FocusRequester() }
    val search = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        delay(60)
        runCatching { (if (picker.searchable) search else first).requestFocus() }
    }
    MonoSettingPanelHeading(stringResource(R.string.settings_panel_choices))
    MonoPanelChoicesList(picker, shown, selIndex, help?.choices?.getOrNull(help.recommended), query, { query = it }, first, search, onDismiss, Modifier.weight(1f, fill = false))
    MonoKeyHints(
        listOf(
            "▲ ▼" to stringResource(R.string.content_key_select),
            stringResource(R.string.common_ok) to stringResource(R.string.settings_key_change),
            stringResource(R.string.common_back) to stringResource(R.string.common_cancel),
        ),
        Modifier.padding(top = MonoThemeTokens.spacing.md),
    )
}

@Composable
private fun MonoPanelChoicesList(
    picker: PanelPicker,
    shown: List<Pair<String, String>>,
    selIndex: Int,
    recommended: String?,
    query: String,
    onQueryChange: (String) -> Unit,
    first: FocusRequester,
    search: FocusRequester,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val list = rememberLazyListState(initialFirstVisibleItemIndex = (selIndex - 2).coerceAtLeast(0))
    Column(
        modifier
            .trapAllFocusExit()
            .focusGroup()
            .onPreviewKeyEvent { e ->
                if (e.key == Key.DirectionLeft && e.type == KeyEventType.KeyDown) { onDismiss(); true } else false
            },
    ) {
        if (picker.searchable) {
            MonoSettingsSearchField(
                query = query,
                onQueryChange = onQueryChange,
                placeholder = stringResource(R.string.common_search_hint),
                modifier = Modifier.fillMaxWidth().padding(bottom = MonoThemeTokens.spacing.sm).focusRequester(search),
            )
        }
        LazyColumn(Modifier.weight(1f, fill = false), state = list, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
            items(shown.size, key = { shown[it].first }, contentType = { "panel_choice" }) { i ->
                val (value, label) = shown[i]
                MonoPanelChoiceRow(
                    label = label,
                    description = picker.descriptions[value],
                    selected = value == picker.selected,
                    recommended = label == recommended,
                    preview = picker.preview?.let { fn -> { fn(value) } },
                    modifier = if (i == selIndex) Modifier.focusRequester(first) else Modifier,
                    onClick = { picker.onSelect(value) },
                )
            }
        }
    }
}

@Composable
private fun MonoPanelChoiceRow(
    label: String,
    description: String?,
    selected: Boolean,
    recommended: Boolean,
    preview: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = when {
        focused -> colors.focusFill
        selected -> colors.surfaceVariant
        else -> Color.Transparent
    }
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(bg, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoRadio(selected, onFocusSurface = focused)
        Column(Modifier.weight(1f, fill = false)) {
            MonoText(label.westernDigits(), style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!description.isNullOrBlank()) {
                MonoText(description, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (preview != null) {
                Box(
                    Modifier
                        .padding(top = spacing.xs)
                        .background(if (focused) colors.surface else Color.Transparent, shapes.medium)
                        .padding(spacing.xs),
                ) { preview() }
            }
        }
        if (recommended) MonoTag(stringResource(R.string.settings_panel_recommended), accentTint = true, focused = focused)
    }
}

@Composable
internal fun MonoPanelStepper(
    value: String,
    onStep: (Int) -> Unit,
    onReset: (() -> Unit)?,
    onDone: () -> Unit,
    preview: (@Composable () -> Unit)? = null,
    confirm: Boolean = false,
) {
    val spacing = MonoThemeTokens.spacing
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    preview?.let { Box(Modifier.fillMaxWidth().padding(bottom = spacing.md), contentAlignment = Alignment.Center) { it() } }
    Column(Modifier.trapAllFocusExit().focusGroup()) {
        MonoStepperBox(value, first, onDone, onStep)
        Row(Modifier.fillMaxWidth().padding(top = spacing.md), horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End)) {
            if (onReset != null) PillButton(stringResource(R.string.common_reset), onClick = onReset, primary = false)
            PillButton(stringResource(if (confirm) R.string.common_ok else R.string.common_done), onClick = onDone, primary = true)
        }
    }
    MonoKeyHints(
        listOf(
            "◀ ▶" to stringResource(R.string.settings_key_change),
            stringResource(R.string.common_back) to stringResource(if (confirm) R.string.common_cancel else R.string.common_done),
        ),
        Modifier.padding(top = spacing.md),
    )
}

@Composable
private fun MonoStepperBox(value: String, focus: FocusRequester, onDone: () -> Unit, onStep: (Int) -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.accent
    val iconColor = if (focused) colors.onFocus else colors.onSurfaceMuted
    Row(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .focusRequester(focus)
            .background(if (focused) colors.focusFill else colors.surfaceVariant, shapes.medium)
            .onPreviewKeyEvent { e ->
                val d = when (e.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
                if (d != 0 && e.type == KeyEventType.KeyDown) onStep(d)
                d != 0
            }
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onDone)
            .padding(horizontal = spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, iconColor, Modifier.size(18.dp))
        MonoText(
            value.westernDigits(),
            style = MonoThemeTokens.typography.title,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.weight(1f),
        )
        OwnTVIcon(OwnTVIcon.CHEVRON, iconColor, Modifier.size(18.dp))
    }
}

@Composable
internal fun MonoPanelSwitches(items: List<Triple<String, Boolean, () -> Unit>>, onDone: () -> Unit) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(60); runCatching { first.requestFocus() } }
    Column(Modifier.trapAllFocusExit().focusGroup(), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        items.forEachIndexed { i, (label, on, toggle) ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Row(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp)
                    .then(if (i == 0) Modifier.focusRequester(first) else Modifier)
                    .background(if (focused) colors.focusFill else colors.surfaceVariant, shapes.medium)
                    .combinedClickable(interactionSource = interaction, indication = null, onClick = toggle)
                    .padding(horizontal = spacing.md, vertical = spacing.sm),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                MonoText(
                    label,
                    style = MonoThemeTokens.typography.label,
                    color = if (focused) colors.onFocus else colors.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                MonoToggle(on, onFocusSurface = focused)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = spacing.sm), horizontalArrangement = Arrangement.End) {
            PillButton(stringResource(R.string.common_done), onClick = onDone, primary = true)
        }
    }
}

@Composable
internal fun MonoPlaylistSyncList(sources: List<SourceEntity>) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    Column(Modifier.padding(top = spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        sources.forEachIndexed { i, src ->
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
                StagePlaylistMark(PlaylistMark.of(src.name, i))
                MonoText(src.name, style = MonoThemeTokens.typography.label, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                src.lastSyncAt?.let {
                    MonoText(
                        stringResource(R.string.settings_synced_at, recordingWhen(it)).westernDigits(),
                        style = MonoThemeTokens.typography.meta,
                        color = colors.onSurfaceMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
internal fun MonoPopupSizeSample(sizePercent: Int) {
    val base = LocalDensity.current
    val sized = Density(
        density = base.density * PopupSizeScale.factor(sizePercent),
        fontScale = base.fontScale / LocalUiFontScaleFactor.current * LocalPopupFontScaleFactor.current,
    )
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    CompositionLocalProvider(LocalDensity provides sized) {
        Column(
            Modifier
                .width(300.dp)
                .background(colors.surfaceVariant, shapes.large)
                .padding(spacing.lg),
        ) {
            MonoText(stringResource(R.string.content_exit_owntv), style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(
                stringResource(R.string.content_exit_confirmation),
                style = MonoThemeTokens.typography.body,
                color = colors.onSurfaceMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.xs),
            )
            Row(Modifier.fillMaxWidth().padding(top = spacing.lg), horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End)) {
                Box(Modifier.background(colors.surface, shapes.medium).padding(horizontal = spacing.lg, vertical = spacing.xs)) {
                    MonoText(stringResource(R.string.common_cancel), style = MonoThemeTokens.typography.button, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.background(colors.accent, shapes.medium).padding(horizontal = spacing.lg, vertical = spacing.xs)) {
                    MonoText(stringResource(R.string.common_exit), style = MonoThemeTokens.typography.button, color = colors.onAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

@Composable
internal fun MonoSpanHelpBlock() {
    MonoPanelDivider()
    MonoSettingPanelHeading(stringResource(R.string.settings_span_heading))
    MonoText(stringResource(R.string.settings_span_help), style = MonoThemeTokens.typography.meta, color = MonoThemeTokens.colors.onSurfaceMuted)
    MonoText(
        stringResource(R.string.settings_span_ch_help),
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        modifier = Modifier.padding(top = MonoThemeTokens.spacing.xs),
    )
}

@Composable
internal fun MonoAccentSwatches(presets: List<Color>, current: Color) {
    val ringColor = MonoThemeTokens.colors.onBackground
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        (presets + current).forEachIndexed { i, c ->
            val on = i == presets.size
            Canvas(Modifier.size(16.dp)) {
                val r = size.minDimension / 2f
                drawCircle(c, radius = r)
                if (on) drawCircle(ringColor, radius = r + 1.5.dp.toPx(), style = Stroke(2.dp.toPx()))
            }
        }
    }
}

@Composable
internal fun MonoPanelDivider() {
    Box(
        Modifier
            .padding(vertical = MonoThemeTokens.spacing.md)
            .fillMaxWidth()
            .height(1.dp)
            .background(MonoThemeTokens.colors.surfaceVariant),
    )
}
