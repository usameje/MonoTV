package tv.own.owntv.ui.components.mono

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.arranged
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Near-opaque bordered Mono modal dialog host with IME-aware positioning and focus trapping.
 */
@Composable
fun MonoPopupDialog(
    onDismiss: () -> Unit,
    title: String?,
    modifier: Modifier = Modifier,
    body: String? = null,
    width: Dp = 520.dp,
    scroll: Boolean = true,
    dismissOnBackPress: Boolean = true,
    buttons: (@Composable RowScope.() -> Unit)? = null,
    /** Drawn over the whole window, above the card: the dialog's own [MonoToast]. */
    overlay: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit = {},
) {
    OwnTVPopup(
        onDismissRequest = onDismiss,
        dismissOnBackPress = dismissOnBackPress,
        stageLayout = true,
        stageScaled = false,
    ) {
        val ime = LocalTvImeMetrics.current
        val density = LocalDensity.current
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        val shapes = MonoThemeTokens.shapes
        BoxWithConstraints(
            Modifier.fillMaxSize().background(colors.scrim).trapAllFocusExit().focusGroup(),
            contentAlignment = if (ime.visible) Alignment.TopCenter else Alignment.Center,
        ) {
            val edge = spacing.xl
            val room = if (ime.visible) {
                with(density) { ime.keyboardTopPx.toDp() } - edge - spacing.md
            } else {
                maxHeight - edge * 2
            }
            Column(
                modifier
                    .padding(top = if (ime.visible) edge else 0.dp)
                    .width(width.coerceAtMost(maxWidth - edge * 2))
                    .heightIn(max = room.coerceAtLeast(120.dp))
                    .background(colors.popupSurface, shapes.large)
                    .border(1.dp, colors.popupBorder, shapes.large)
                    .then(if (scroll) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                    .padding(spacing.xl),
            ) {
                MonoPopupHeading(title, body)
                content()
                if (buttons != null) {
                    Row(
                        Modifier.fillMaxWidth().padding(top = spacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        content = buttons,
                    )
                }
            }
            overlay()
        }
    }
}

@Composable
private fun MonoPopupHeading(title: String?, body: String?) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    if (title != null) {
        MonoText(
            text = title,
            style = MonoThemeTokens.typography.title,
            color = colors.onBackground,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (!body.isNullOrBlank()) {
        MonoText(
            text = body,
            style = MonoThemeTokens.typography.body,
            color = colors.onSurfaceMuted,
            modifier = Modifier.padding(top = if (title != null) spacing.xs else 0.dp),
        )
    }
    if (title != null || !body.isNullOrBlank()) Spacer(Modifier.height(spacing.md))
}

/** Two-action Mono confirmation dialog using high-contrast [PillButton] actions. */
@Composable
fun MonoConfirmDialog(
    title: String,
    body: String?,
    confirmLabel: String,
    onConfirm: () -> Unit,
    cancelLabel: String,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
    onBack: () -> Unit = onCancel,
    focusCancel: Boolean = false,
    width: Dp = 460.dp,
) {
    val firstFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { firstFocus.requestFocus() }
    }
    MonoPopupDialog(
        onDismiss = onBack,
        title = title,
        body = body,
        width = width,
        modifier = modifier,
        buttons = {
            PillButton(
                text = cancelLabel,
                onClick = onCancel,
                primary = false,
                modifier = if (focusCancel) Modifier.focusRequester(firstFocus) else Modifier,
            )
            PillButton(
                text = confirmLabel,
                onClick = onConfirm,
                primary = true,
                modifier = if (focusCancel) Modifier else Modifier.focusRequester(firstFocus),
            )
        },
    )
}

/** Near-opaque bordered menu surface so underlying screen text never bleeds through. */
@Composable
fun MonoMenuPanel(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    Column(
        modifier
            .background(colors.popupSurface, shapes.large)
            .border(1.dp, colors.popupBorder, shapes.large)
            .padding(MonoThemeTokens.spacing.md),
        content = content,
    )
}

/** Menu heading with optional leading artwork, title, and muted subtitle. */
@Composable
fun MonoMenuHeader(
    title: String,
    subtitle: String? = null,
    leading: (@Composable () -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.padding(start = spacing.sm, end = spacing.sm, top = spacing.xs, bottom = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        leading?.invoke()
        Column(Modifier.weight(1f, fill = false)) {
            MonoText(
                text = title,
                style = MonoThemeTokens.typography.heading,
                color = colors.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                MonoText(
                    text = subtitle,
                    style = MonoThemeTokens.typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Compact section heading inside a [MonoMenuPanel]. */
@Composable
fun MonoMenuGroupLabel(text: String) {
    val spacing = MonoThemeTokens.spacing
    MonoText(
        text = text,
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = spacing.md, end = spacing.md, top = spacing.sm, bottom = spacing.xs),
    )
}

/** Subtle 1dp horizontal separator inside a [MonoMenuPanel]. */
@Composable
fun MonoMenuDivider() {
    Box(
        Modifier
            .padding(vertical = MonoThemeTokens.spacing.sm)
            .fillMaxWidth()
            .height(1.dp)
            .background(MonoThemeTokens.colors.surfaceVariant),
    )
}

/** Single focusable menu row enforcing strict `focusFill`/`onFocus` contrast. */
@Composable
fun MonoMenuItem(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: OwnTVIcon? = null,
    iconFilled: Boolean = false,
    value: String? = null,
    checked: Boolean = false,
    enabled: Boolean = true,
    danger: Boolean = false,
    leading: (@Composable (focused: Boolean) -> Unit)? = null,
    /** A hint line under the label; it takes `onFocusMuted` while the row is focused (§3). */
    subtitle: String? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = when {
        focused -> colors.onFocus
        danger -> colors.error
        else -> colors.onBackground
    }
    val iconTint = when {
        focused -> colors.onFocus
        danger -> colors.error
        else -> colors.onSurfaceMuted
    }
    Row(
        modifier
            .fillMaxWidth()
            .heightIn(min = 42.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .background(if (focused) colors.focusFill else Color.Transparent, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) OwnTVIcon(icon, iconTint, Modifier.size(18.dp), filled = iconFilled)
        leading?.invoke(focused)
        Column(Modifier.weight(1f)) {
            MonoText(
                text = text,
                style = MonoThemeTokens.typography.label,
                color = fg,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (!subtitle.isNullOrBlank()) {
                MonoText(
                    text = subtitle,
                    style = MonoThemeTokens.typography.meta,
                    color = if (focused) colors.onFocusMuted else colors.onSurfaceMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
        if (!value.isNullOrBlank()) {
            MonoText(
                text = value,
                style = MonoThemeTokens.typography.meta,
                color = if (focused) colors.onFocusMuted else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (checked) OwnTVIcon(OwnTVIcon.CHECK, if (focused) colors.onFocus else colors.accent, Modifier.size(18.dp))
    }
}

/** Side-by-side pill choices for compact option menus (such as episode sort order). */
@Composable
fun MonoMenuChoiceRow(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        modifier.fillMaxWidth().padding(horizontal = spacing.xs, vertical = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val bg = when {
                focused -> colors.focusFill
                active -> colors.accent
                else -> colors.surfaceVariant
            }
            val fg = when {
                focused -> colors.onFocus
                active -> colors.onAccent
                else -> colors.onBackground
            }
            Box(
                Modifier
                    .weight(1f)
                    .heightIn(min = 38.dp)
                    .then(if (active && focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
                    .background(bg, MonoThemeTokens.shapes.medium)
                    .combinedClickable(interactionSource = interaction, indication = null) { onSelect(index) }
                    .padding(horizontal = spacing.md, vertical = spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                MonoText(
                    text = label,
                    style = MonoThemeTokens.typography.button,
                    color = fg,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

/** Multi-select checkbox row with high-contrast dark ink when focused. */
@Composable
fun MonoCheckOptionRow(
    label: String,
    desc: String?,
    checked: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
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
            .background(bg, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onToggle)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoCheckIndicator(checked = checked, onFocusSurface = focused)
        Column(Modifier.weight(1f)) {
            MonoText(label, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!desc.isNullOrBlank()) {
                MonoText(desc, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
private fun MonoCheckIndicator(checked: Boolean, onFocusSurface: Boolean) {
    val colors = MonoThemeTokens.colors
    val shape = MonoThemeTokens.shapes.small
    val boxModifier = when {
        checked && onFocusSurface -> Modifier.background(colors.onFocus, shape)
        checked -> Modifier.background(colors.accent, shape)
        onFocusSurface -> Modifier.border(2.dp, colors.onFocusMuted, shape)
        else -> Modifier.border(2.dp, colors.onSurfaceMuted, shape)
    }
    Box(Modifier.size(20.dp).then(boxModifier), contentAlignment = Alignment.Center) {
        if (checked) {
            OwnTVIcon(
                icon = OwnTVIcon.CHECK,
                tint = if (onFocusSurface) colors.focusFill else colors.onAccent,
                modifier = Modifier.size(14.dp),
            )
        }
    }
}

/** Side-anchored near-opaque Mono options menu for movie, series, and episode actions. */
@Composable
fun MonoVodOptionsMenu(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    menu: ContentMenu,
    actions: List<MenuAction>,
    disabled: Set<String>,
    onDismiss: () -> Unit,
    values: Map<String, String> = emptyMap(),
    artWidth: Dp = 44.dp,
    artHeight: Dp = 66.dp,
    firstFocusKey: String? = null,
) {
    val focus = remember { FocusRequester() }
    val locale = LocalConfiguration.current.locales[0]
    val labels = listOf(
        R.string.content_menu_group_watch,
        R.string.content_menu_group_library,
        R.string.content_menu_group_organise,
        R.string.content_menu_group_details,
    ).map { stringResource(it).uppercase(locale) }
    val arrangedMenu = arranged(menu, actions)
    val ordered = arrangedMenu.actions
    val focusKey = ordered.firstOrNull { it.key == firstFocusKey && it.key !in disabled }?.key
        ?: ordered.firstOrNull { it.key !in disabled }?.key
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    BackHandler { onDismiss() }
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        val colors = MonoThemeTokens.colors
        val spacing = MonoThemeTokens.spacing
        Box(
            Modifier.fillMaxSize().background(colors.scrim).longPressMenuGuard(),
            contentAlignment = Alignment.CenterEnd,
        ) {
            MonoMenuPanel(
                Modifier
                    .padding(end = spacing.tvSafeHorizontal, top = spacing.tvSafeVertical, bottom = spacing.tvSafeVertical)
                    .width(360.dp)
                    .verticalScroll(rememberScrollState())
                    .trapAllFocusExit()
                    .focusGroup(),
            ) {
                MonoVodMenuHeader(title, subtitle, posterUrl, artWidth, artHeight)
                MonoVodMenuItems(ordered, arrangedMenu.headings, labels, values, disabled, focusKey, focus)
            }
        }
    }
}

@Composable
private fun MonoVodMenuHeader(
    title: String,
    subtitle: String?,
    posterUrl: String?,
    artWidth: Dp,
    artHeight: Dp,
) {
    MonoMenuHeader(
        title = title,
        subtitle = subtitle,
        leading = {
            Box(
                Modifier
                    .size(artWidth, artHeight)
                    .clip(MonoThemeTokens.shapes.medium)
                    .background(MonoThemeTokens.colors.surfaceVariant),
            ) {
                if (!posterUrl.isNullOrBlank()) {
                    AsyncImage(model = posterUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                }
            }
        },
    )
}

@Composable
private fun MonoVodMenuItems(
    ordered: List<MenuAction>,
    showHeadings: Boolean,
    labels: List<String>,
    values: Map<String, String>,
    disabled: Set<String>,
    focusKey: String?,
    focus: FocusRequester,
) {
    var previousGroup: Int? = null
    ordered.forEach { action ->
        if (showHeadings && action.group != previousGroup) {
            MonoMenuGroupLabel(labels[action.group])
        }
        previousGroup = action.group
        MonoMenuItem(
            text = action.label,
            icon = action.icon,
            value = values[action.key],
            enabled = action.key !in disabled,
            onClick = action.onClick,
            modifier = if (action.key == focusKey) Modifier.focusRequester(focus) else Modifier,
        )
    }
}
