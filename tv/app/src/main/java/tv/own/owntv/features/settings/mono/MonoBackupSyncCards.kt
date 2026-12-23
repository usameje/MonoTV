package tv.own.owntv.features.settings.mono

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.StageColors

internal data class MonoRowAction(
    val text: String,
    val icon: OwnTVIcon,
    val onClick: () -> Unit,
)

@Composable
internal fun MonoActionRow(
    height: Dp,
    focus: FocusRequester?,
    onClick: () -> Unit,
    leading: @Composable (focused: Boolean) -> Unit,
    title: String,
    line: String?,
    modifier: Modifier = Modifier,
    actions: List<MonoRowAction> = emptyList(),
    trailing: (@Composable () -> Unit)? = null,
    extra: @Composable (focused: Boolean) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    var hasFocus by remember { mutableStateOf(false) }
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .padding(bottom = spacing.sm)
            .fillMaxWidth()
            .heightIn(min = height)
            .onFocusChanged { hasFocus = it.hasFocus }
            .background(if (hasFocus) colors.surfaceVariant else colors.surface, shapes.medium)
            .monoFocusBorder(hasFocus, shapes.medium, colors.accent)
            .focusGroup()
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
            Row(
                Modifier
                    .weight(1f)
                    .then(if (focus != null) Modifier.focusRequester(focus) else Modifier)
                    .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading(hasFocus)
                Column(Modifier.weight(1f)) {
                    MonoText(title, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (line != null) {
                        MonoText(line, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
                    }
                    extra(hasFocus)
                }
                trailing?.invoke()
            }
            if (hasFocus && actions.isNotEmpty()) MonoRowActionButtons(actions)
        }
    }
}

@Composable
private fun MonoRowActionButtons(actions: List<MonoRowAction>) {
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs), verticalAlignment = Alignment.CenterVertically) {
        actions.forEach { action ->
            MonoRowActionPill(action.text, action.icon, action.onClick)
        }
    }
}

@Composable
private fun MonoRowActionPill(text: String, icon: OwnTVIcon, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.onBackground
    Row(
        Modifier
            .height(38.dp)
            .background(if (focused) colors.focusFill else colors.surface, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, fg, Modifier.size(16.dp), filled = icon == OwnTVIcon.PLAY)
        MonoText(text, style = MonoThemeTokens.typography.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MonoActionPill(
    text: String,
    icon: OwnTVIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    danger: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bg = if (focused) colors.focusFill else colors.surfaceVariant
    val fg = when {
        focused -> colors.onFocus
        danger -> colors.error
        else -> colors.onBackground
    }
    Row(
        modifier
            .height(40.dp)
            .background(bg, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, fg, Modifier.size(16.dp))
        MonoText(text, style = MonoThemeTokens.typography.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
internal fun MonoBackupStatusCard(
    title: String,
    body: String,
    warning: Boolean,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val bg = if (warning) colors.error.copy(alpha = 0.14f) else colors.surface
    val borderMod = if (warning) Modifier.border(1.dp, colors.error.copy(alpha = 0.45f), shapes.medium) else Modifier
    val icon = if (warning) OwnTVIcon.WARNING else OwnTVIcon.CHECK
    val iconTint = if (warning) colors.error else StageColors.Ink
    Row(
        modifier
            .fillMaxWidth()
            .then(borderMod)
            .background(bg, shapes.medium)
            .padding(spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, iconTint, Modifier.size(28.dp))
        Column(Modifier.weight(1f)) {
            MonoText(title, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(body, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
    }
}

@Composable
internal fun MonoBackupActionCard(
    icon: OwnTVIcon,
    title: String,
    body: String,
    modifier: Modifier = Modifier,
    buttons: @Composable RowScope.() -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    var hasFocus by remember { mutableStateOf(false) }
    Column(
        modifier
            .onFocusChanged { hasFocus = it.hasFocus }
            .background(if (hasFocus) colors.surfaceVariant else colors.surface, shapes.medium)
            .monoFocusBorder(hasFocus, shapes.medium, colors.accent)
            .focusGroup()
            .padding(spacing.lg),
    ) {
        OwnTVIcon(icon, if (hasFocus) colors.onBackground else colors.onSurfaceMuted, Modifier.size(24.dp))
        MonoText(title, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.sm))
        MonoText(body, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.xs))
        Row(Modifier.padding(top = spacing.md), horizontalArrangement = Arrangement.spacedBy(spacing.sm), content = buttons)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonoBackupIncludedChips(labels: List<String>, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    FlowRow(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        labels.forEach { label ->
            Row(
                Modifier.height(36.dp).background(colors.surface, shapes.medium).padding(horizontal = spacing.md),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OwnTVIcon(OwnTVIcon.CHECK, StageColors.Ink, Modifier.size(16.dp))
                MonoText(label, style = MonoThemeTokens.typography.label, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun MonoSyncActionTile(
    icon: OwnTVIcon,
    title: String,
    body: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable (focused: Boolean) -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        modifier
            .zIndex(if (focused) 1f else 0f)
            .monoFocusScale(focused)
            .monoFocusBorder(focused, shapes.medium, colors.accent)
            .background(if (focused) colors.surfaceVariant else colors.surface, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, if (focused) colors.onBackground else colors.onSurfaceMuted, Modifier.size(24.dp))
        Column(Modifier.weight(1f)) {
            MonoText(title, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(body, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 2.dp))
        }
        trailing(focused)
    }
}

@Composable
internal fun MonoSyncHostingCard(
    deviceName: String,
    hint: String,
    pin: String,
    qr: Bitmap?,
    urls: List<String>,
    qrDescription: String,
    width: Dp,
    qrSize: Dp,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    Column(
        modifier
            .width(width)
            .background(colors.surface, shapes.medium)
            .padding(spacing.lg),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        MonoText(deviceName, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
        MonoText(hint, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
        MonoText(pin.westernDigits(), style = MonoThemeTokens.typography.title.copy(letterSpacing = 6.sp), color = colors.accent, maxLines = 1, overflow = TextOverflow.Ellipsis)
        qr?.let { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = qrDescription,
                modifier = Modifier.size(qrSize).clip(shapes.medium).background(Color.White).padding(8.dp),
                contentScale = ContentScale.Fit,
            )
        }
        urls.forEach { url ->
            MonoText(url.westernDigits(), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, textAlign = TextAlign.Center, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
