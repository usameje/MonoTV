package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.LocalTvImeWatcher
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Compact toolbar pill button obeying strict `focusFill`/`onFocus` contrast without scaling or rings. */
@Composable
fun MonoToolPill(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    text: String? = null,
    icon: OwnTVIcon? = null,
    value: String? = null,
    valueAccent: Boolean = false,
    trailingIcon: OwnTVIcon? = null,
    enabled: Boolean = true,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = if (focused) colors.onFocus else colors.onBackground
    val iconFg = if (focused) colors.onFocus else colors.onSurfaceMuted
    val valFg = when {
        focused -> colors.onFocus
        valueAccent -> colors.accent
        else -> colors.onBackground
    }
    Row(
        modifier
            .heightIn(min = 38.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, iconFg, Modifier.size(16.dp))
        if (!text.isNullOrBlank()) {
            MonoText(text, style = MonoThemeTokens.typography.button.control(), color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (!value.isNullOrBlank()) {
            MonoText(
                value,
                style = MonoThemeTokens.typography.button,
                color = valFg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f, fill = false),
            )
        }
        if (trailingIcon != null) OwnTVIcon(trailingIcon, iconFg, Modifier.size(14.dp))
    }
}

/** Inline Mono search input field with explicit OK-to-edit D-pad behavior and high-contrast focus. */
@Composable
fun MonoInlineSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    height: Dp = 40.dp,
    onEditingChange: (Boolean) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shape = MonoThemeTokens.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val pillFocused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }
    val pillFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val bringIntoView = remember { BringIntoViewRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    MonoInlineSearchImeEffect(editing, fieldFocus, bringIntoView, onEditingChange)
    val bg = when {
        editing -> colors.surface
        pillFocused -> colors.focusFill
        else -> colors.surfaceVariant
    }
    val fg = if (pillFocused && !editing) colors.onFocus else colors.onBackground
    val hintFg = if (pillFocused && !editing) colors.onFocusMuted else colors.onSurfaceMuted
    val finishEdit = { editing = false; keyboard?.hide(); runCatching { pillFocus.requestFocus() }; Unit }
    Row(
        modifier
            .height(height)
            .background(bg, shape)
            .then(if (editing) Modifier.drawEditingOutline(shape, colors.accent) else Modifier)
            .focusRequester(pillFocus)
            .clickable(interaction, null) { editing = true }
            .padding(horizontal = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, hintFg, Modifier.size(16.dp))
        MonoInlineBasicInput(query, onQueryChange, placeholder, fg, hintFg, editing, finishEdit, { editing = false }, fieldFocus, bringIntoView, Modifier.weight(1f))
    }
}

@Composable
private fun MonoInlineSearchImeEffect(
    editing: Boolean,
    fieldFocus: FocusRequester,
    bringIntoView: BringIntoViewRequester,
    onEditingChange: (Boolean) -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val imeWatcher = LocalTvImeWatcher.current
    val imeMetrics = LocalTvImeMetrics.current
    LaunchedEffect(editing) {
        onEditingChange(editing)
        if (editing) {
            imeWatcher?.onImeRequested()
            runCatching { fieldFocus.requestFocus() }
            keyboard?.show()
            delay(120)
            runCatching { bringIntoView.bringIntoView() }
        } else {
            imeWatcher?.onImeDismissed()
        }
    }
    LaunchedEffect(editing, imeMetrics.keyboardTopPx, imeMetrics.visible) {
        if (editing && imeMetrics.visible) {
            delay(32)
            runCatching { bringIntoView.bringIntoView() }
        }
    }
}

private fun Modifier.drawEditingOutline(
    shape: androidx.compose.ui.graphics.Shape,
    color: Color,
): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val stroke = Stroke(2.dp.toPx())
    onDrawWithContent {
        drawContent()
        drawOutline(outline, color, style = stroke)
    }
}

@Composable
private fun MonoInlineBasicInput(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    fg: Color,
    hintFg: Color,
    editing: Boolean,
    onFinishEdit: () -> Unit,
    onLoseFocus: () -> Unit,
    fieldFocus: FocusRequester,
    bringIntoView: BringIntoViewRequester,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    Box(modifier, contentAlignment = Alignment.CenterStart) {
        if (query.isEmpty()) {
            MonoText(placeholder, style = MonoThemeTokens.typography.meta, color = hintFg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(bringIntoView)
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (editing && !it.isFocused) onLoseFocus() }
                .onPreviewKeyEvent { e ->
                    if (e.key == Key.Back) {
                        if (e.type == KeyEventType.KeyUp) onFinishEdit()
                        true
                    } else {
                        false
                    }
                },
            textStyle = MonoThemeTokens.typography.label.copy(color = fg, textDirection = TextDirection.Content),
            singleLine = true,
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onFinishEdit() }),
        )
    }
}

/** Flat, RTL-aware pill progress bar using Mono theme tokens (zero blur/glow). */
@Composable
fun MonoProgressBar(
    fraction: Float,
    modifier: Modifier = Modifier,
    height: Dp = 4.dp,
    trackColor: Color = MonoThemeTokens.colors.onBackground.copy(alpha = 0.16f),
    fillColor: Color = MonoThemeTokens.colors.accent,
) {
    val clamped = fraction.coerceIn(0f, 1f)
    Box(
        modifier
            .height(height)
            .drawBehind {
                val r = CornerRadius(size.height / 2f)
                drawRoundRect(trackColor, cornerRadius = r)
                val w = size.width * clamped
                if (w > 0f) {
                    val left = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                    drawRoundRect(fillColor, topLeft = Offset(left, 0f), size = Size(w, size.height), cornerRadius = r)
                }
            },
    )
}

/** Compact high-contrast LIVE badge built on `MonoText` (respects TV 13sp minimum). */
@Composable
fun MonoLiveBadge(text: String, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    Box(
        modifier
            .background(colors.accent, MonoThemeTokens.shapes.small)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
            color = colors.onAccent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Compact quality/genre chip that adapts cleanly on both normal and `focusFill` surfaces. */
@Composable
fun MonoTagChip(
    text: String,
    modifier: Modifier = Modifier,
    onFocusSurface: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val bg = if (onFocusSurface) colors.onFocus.copy(alpha = 0.14f) else colors.surfaceVariant
    val fg = if (onFocusSurface) colors.onFocus else colors.onSurfaceMuted
    Box(
        modifier
            .background(bg, MonoThemeTokens.shapes.small)
            .padding(horizontal = 8.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.meta,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            textAlign = TextAlign.Start,
        )
    }
}

/** Remote-key legend using Mono tokens and `MonoText` (zero `StageColors` / tv-material `Text`). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MonoKeyHints(
    hints: List<Pair<String, String>>,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        hints.forEach { (key, label) ->
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .background(colors.surfaceVariant, MonoThemeTokens.shapes.small)
                        .padding(horizontal = 6.dp, vertical = 1.dp),
                ) {
                    MonoText(
                        text = key,
                        style = MonoThemeTokens.typography.meta.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.onBackground,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                MonoText(
                    text = label,
                    style = MonoThemeTokens.typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Focusable two-line option row for [MonoPopupDialog] enforcing strict `focusFill`/`onFocus` contrast. */
@Composable
fun MonoPopupOptionRow(
    title: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    icon: OwnTVIcon? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surface
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 46.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, if (focused) colors.onFocus else colors.accent, Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            MonoText(
                text = title,
                style = MonoThemeTokens.typography.label,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textDirection = TextDirection.Content,
                textAlign = TextAlign.Start,
            )
            if (!subtitle.isNullOrBlank()) {
                MonoText(
                    text = subtitle,
                    style = MonoThemeTokens.typography.meta,
                    color = muted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textDirection = TextDirection.Content,
                    textAlign = TextAlign.Start,
                )
            }
        }
        if (checked) OwnTVIcon(OwnTVIcon.CHECK, if (focused) colors.onFocus else colors.accent, Modifier.size(18.dp))
    }
}

/** Compact pill toggle track that maintains clear contrast on both idle and `focusFill` surfaces. */
@Composable
fun MonoSwitchTrack(
    checked: Boolean,
    modifier: Modifier = Modifier,
    onFocusSurface: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val track = when {
        checked && onFocusSurface -> colors.onFocus
        checked -> colors.accent
        onFocusSurface -> colors.onFocus.copy(alpha = 0.25f)
        else -> colors.surfaceVariant
    }
    val thumb = when {
        checked && onFocusSurface -> colors.focusFill
        checked -> colors.onAccent
        onFocusSurface -> colors.onFocus
        else -> colors.onSurfaceMuted
    }
    Box(
        modifier
            .size(36.dp, 20.dp)
            .background(track, MonoThemeTokens.shapes.circle)
            .padding(3.dp),
        contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(14.dp).background(thumb, MonoThemeTokens.shapes.circle))
    }
}

/**
 * Near-opaque Mono popup menu host aligned cleanly inside both `MonoShell` and legacy `OwnTVShell`
 * safe areas (never sitting at legacy hardcoded dock heights).
 */
@Composable
fun MonoMenuPopupHost(
    width: Dp,
    onDismiss: () -> Unit,
    alignment: Alignment = Alignment.CenterEnd,
    topPadding: Dp? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    BackHandler { onDismiss() }
    val spacing = MonoThemeTokens.spacing
    val resolvedTop = topPadding ?: belowShellTop(spacing.tvSafeVertical, spacing.tvSafeVertical)
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        val colors = MonoThemeTokens.colors
        Box(
            Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
            contentAlignment = alignment,
        ) {
            MonoMenuPanel(
                Modifier
                    .padding(
                        start = spacing.tvSafeHorizontal,
                        end = spacing.tvSafeHorizontal,
                        top = resolvedTop,
                        bottom = spacing.tvSafeVertical,
                    )
                    .width(width)
                    .verticalScroll(rememberScrollState())
                    .trapAllFocusExit()
                    .focusGroup(),
                content = content,
            )
        }
    }
}
