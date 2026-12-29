package tv.own.owntv.features.settings.mono

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.settings.LocalSettingsPanel
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.features.settings.page.LocalSettingsInner
import tv.own.owntv.features.settings.page.SettingsCardHeading
import tv.own.owntv.features.settings.page.SettingsChoiceRow
import tv.own.owntv.features.settings.page.SettingsInnerRow
import tv.own.owntv.features.settings.page.innerRow
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val LONG_CLICK_GUARD_MS = 800L

@Composable
internal fun MonoToggle(on: Boolean, onFocusSurface: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val track = when {
        onFocusSurface && on -> colors.onFocus
        onFocusSurface -> colors.onFocus.copy(alpha = 0.24f)
        on -> colors.accent
        else -> colors.buttonFill
    }
    val thumb = when {
        onFocusSurface && on -> colors.focusFill
        onFocusSurface -> colors.onFocus
        on -> colors.onBackground
        else -> colors.onSurfaceMuted
    }
    val rim = if (onFocusSurface && !on) {
        Modifier.border(1.dp, colors.onFocus.copy(alpha = 0.5f), shapes.circle)
    } else {
        Modifier
    }
    Box(
        Modifier
            .size(width = 42.dp, height = 24.dp)
            .clip(shapes.circle)
            .then(rim)
            .background(track, shapes.circle)
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(thumb, CircleShape))
    }
}

@Composable
internal fun MonoRadio(on: Boolean, onFocusSurface: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val ringColor = when {
        onFocusSurface && on -> colors.onFocus
        onFocusSurface -> colors.onFocusMuted
        on -> colors.accent
        else -> colors.onSurfaceMuted
    }
    val dotColor = if (onFocusSurface) colors.onFocus else colors.accent
    Canvas(Modifier.size(18.dp)) {
        val radius = size.minDimension / 2f
        val stroke = 2.dp.toPx()
        drawCircle(color = ringColor, radius = radius - stroke / 2f, style = Stroke(stroke))
        if (on) drawCircle(color = dotColor, radius = radius * 0.45f)
    }
}

@Composable
internal fun MonoTag(
    text: String,
    accentTint: Boolean = false,
    focused: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    val bg = when {
        focused -> colors.onFocus.copy(alpha = 0.14f)
        accentTint -> colors.accent.copy(alpha = 0.18f)
        else -> colors.surfaceVariant
    }
    val fg = when {
        focused -> colors.onFocus
        accentTint -> colors.accent
        else -> colors.onSurfaceMuted
    }
    Box(
        modifier
            .background(bg, shapes.small)
            .padding(horizontal = spacing.sm, vertical = 2.dp),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.meta,
            color = fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
internal fun MonoSettingRow(
    icon: OwnTVIcon,
    title: String,
    desc: String?,
    value: SettingValue?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    help: SettingHelp? = null,
    onLongClick: (() -> Unit)? = null,
    onStep: ((Int) -> Unit)? = null,
    pinned: Boolean = false,
    enabled: Boolean = true,
    marked: Boolean = false,
    descTextDirection: TextDirection? = null,
) {
    if (LocalSettingsInner.current != null) {
        // A few values beside each other are a list in the panel here: left and right are the way to the menu.
        if (value is SettingValue.Segmented && onStep != null) {
            SettingsChoiceRow(icon, title, help?.text ?: desc.orEmpty(), value.options, value.selected, modifier) { onStep(it - value.selected) }
        } else {
            SettingsInnerRow(icon, title, desc, value, onClick, modifier, help, onLongClick, enabled)
        }
        return
    }
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val panel = LocalSettingsPanel.current
    var longAt by remember { mutableLongStateOf(0L) }
    val self = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val editingHere = panel?.editor != null && panel.opener === self
    val bg = when {
        focused -> colors.focusFill
        marked || editingHere -> colors.surfaceVariant
        else -> colors.surface
    }
    if (focused && panel != null) SideEffect { panel.help = help }

    Row(
        modifier
            .focusRequester(self)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .background(bg, shapes.medium)
            .then(stepKeyModifier(onStep.takeIf { enabled }))
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onLongClick = onLongClick?.let { l -> { longAt = SystemClock.uptimeMillis(); l() } },
                onClick = {
                    if (SystemClock.uptimeMillis() - longAt > LONG_CLICK_GUARD_MS) {
                        panel?.opener = self
                        onClick()
                    }
                },
            )
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoSettingRowBody(icon, title, desc, pinned, focused, descTextDirection, Modifier.weight(1f))
        if (value != null) MonoSettingValueView(value, focused)
    }
}

@Composable
private fun MonoSettingRowBody(
    icon: OwnTVIcon,
    title: String,
    desc: String?,
    pinned: Boolean,
    focused: Boolean,
    descTextDirection: TextDirection?,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val iconTint = if (focused) colors.onFocus else colors.onSurfaceMuted
    val titleColor = if (focused) colors.onFocus else colors.onBackground
    val descColor = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(spacing.md), verticalAlignment = Alignment.CenterVertically) {
        OwnTVIcon(icon, iconTint, Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
                MonoText(
                    text = title,
                    style = MonoThemeTokens.typography.heading,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (pinned) Box(Modifier.size(6.dp).background(if (focused) colors.onFocus else colors.accent, CircleShape))
            }
            if (!desc.isNullOrBlank()) {
                MonoText(
                    text = desc,
                    style = MonoThemeTokens.typography.meta,
                    color = descColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                    textDirection = descTextDirection,
                )
            }
        }
    }
}

private fun stepKeyModifier(onStep: ((Int) -> Unit)?): Modifier =
    if (onStep == null) {
        Modifier
    } else {
        Modifier.onPreviewKeyEvent { e ->
            val step = when (e.key) {
                Key.DirectionLeft -> -1
                Key.DirectionRight -> 1
                else -> 0
            }
            if (step != 0 && e.type == KeyEventType.KeyDown) onStep(step)
            step != 0
        }
    }

@Composable
private fun MonoSettingValueView(value: SettingValue, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val type = MonoThemeTokens.typography
    val accentOrBg = if (focused) colors.onFocus else colors.accent
    val mutedOrBg = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    val textOrBg = if (focused) colors.onFocus else colors.onBackground

    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        when (value) {
            is SettingValue.Switch -> MonoToggle(value.on, focused)
            is SettingValue.Choice -> {
                MonoText(value.text.westernDigits(), style = type.label, color = accentOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                OwnTVIcon(OwnTVIcon.CHEVRON_DOWN, mutedOrBg, Modifier.size(16.dp))
            }
            is SettingValue.Opens -> {
                if (!value.text.isNullOrBlank()) {
                    MonoText(value.text.westernDigits(), style = type.label, color = accentOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                OwnTVIcon(OwnTVIcon.CHEVRON, mutedOrBg, Modifier.size(16.dp))
            }
            is SettingValue.Stepper -> {
                val arrowColor = if (focused) colors.onFocus else colors.onSurfaceMuted
                OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, arrowColor, Modifier.size(16.dp))
                value.leading?.invoke(focused)
                MonoText(value.text.westernDigits(), style = type.label, color = accentOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                OwnTVIcon(OwnTVIcon.CHEVRON, arrowColor, Modifier.size(16.dp))
            }
            is SettingValue.Segmented -> MonoSegmentedDisplay(value.options, value.selected, focused)
            is SettingValue.Saved -> {
                MonoText(value.text.westernDigits(), style = type.label, color = accentOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (value.any) {
                    MonoText(stringResource(R.string.common_reset), style = type.label, color = textOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            is SettingValue.Action -> MonoText(value.text.westernDigits(), style = type.label, color = textOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            is SettingValue.Custom -> {
                // Fixed padding keeps layout identical on focus while isolating legacy/custom colors.
                Row(
                    Modifier
                        .background(if (focused) colors.background else Color.Transparent, shapes.medium)
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
                    horizontalArrangement = Arrangement.spacedBy(spacing.xs),
                    verticalAlignment = Alignment.CenterVertically,
                ) { value.content() }
            }
        }
    }
}

@Composable
private fun MonoSegmentedDisplay(options: List<String>, selected: Int, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val container = if (focused) colors.onFocus.copy(alpha = 0.14f) else colors.surfaceVariant
    Row(
        Modifier.background(container, shapes.medium).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val pillBg = when {
                active && focused -> colors.onFocus
                active -> colors.surface
                else -> Color.Transparent
            }
            val fg = when {
                active && focused -> colors.focusFill
                active -> colors.onBackground
                focused -> colors.onFocusMuted
                else -> colors.onSurfaceMuted
            }
            Box(
                Modifier
                    .background(pillBg, shapes.medium)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                contentAlignment = Alignment.Center,
            ) {
                MonoText(label, style = MonoThemeTokens.typography.meta, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
internal fun MonoSettingsHeading(text: String, count: Int?, first: Boolean = false) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    if (LocalSettingsInner.current != null) {
        SettingsCardHeading(text, if (first) Modifier else Modifier.padding(top = MonoListRhythm.GroupGap))
        return
    }
    Row(
        Modifier.padding(start = spacing.sm, top = if (first) 2.dp else spacing.md, bottom = spacing.xs),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MonoText(text, style = MonoThemeTokens.typography.label, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (count != null) {
            MonoText(formatSettingsCount(count), style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
internal fun MonoSettingsNote(title: String, body: String?) {
    val spacing = MonoThemeTokens.spacing
    val colors = MonoThemeTokens.colors
    val place = if (LocalSettingsInner.current != null) Modifier.fillMaxWidth().innerRow() else Modifier
    Column(place.padding(horizontal = spacing.lg, vertical = spacing.md)) {
        MonoText(title, style = MonoThemeTokens.typography.heading, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (body != null) {
            MonoText(
                body,
                style = MonoThemeTokens.typography.body,
                color = colors.onSurfaceMuted,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = spacing.xs),
            )
        }
    }
}

@Composable
internal fun MonoSearchResultRow(icon: OwnTVIcon, path: String, title: String, value: String?, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .background(if (focused) colors.focusFill else colors.surface, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (focused) colors.onFocus else colors.onBackground
        val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
        OwnTVIcon(icon, muted, Modifier.size(20.dp))
        Column(Modifier.weight(1f)) {
            MonoText(path, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(title, style = MonoThemeTokens.typography.heading, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            if (!value.isNullOrBlank()) {
                MonoText(value.westernDigits(), style = MonoThemeTokens.typography.label, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OwnTVIcon(OwnTVIcon.CHEVRON, muted, Modifier.size(16.dp))
        }
    }
}

@Composable
internal fun MonoActionColumn(actions: List<StageAction>, back: FocusRequester?, first: FocusRequester? = null) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Column(Modifier.padding(top = spacing.md), verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        actions.forEachIndexed { i, act ->
            var longAt by remember { mutableLongStateOf(0L) }
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val fg = when {
                focused -> colors.onFocus
                act.danger -> colors.error
                else -> colors.onBackground
            }
            val iconTint = when {
                focused -> colors.onFocus
                act.danger -> colors.error
                else -> colors.accent
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(if (i == 0 && first != null) Modifier.focusRequester(first) else Modifier)
                    .focusProperties { if (back != null) left = back }
                    .onPreviewKeyEvent { e ->
                        if (back != null && e.key == Key.Back) {
                            if (e.type == KeyEventType.KeyUp) runCatching { back.requestFocus() }
                            true
                        } else false
                    }
                    .background(if (focused) colors.focusFill else colors.surfaceVariant, shapes.medium)
                    .combinedClickable(
                        interactionSource = interaction,
                        indication = null,
                        onLongClick = act.onLongClick?.let { l -> { longAt = SystemClock.uptimeMillis(); l() } },
                        onClick = { if (SystemClock.uptimeMillis() - longAt > LONG_CLICK_GUARD_MS) act.onClick() },
                    )
                    .padding(horizontal = spacing.lg),
                horizontalArrangement = Arrangement.spacedBy(spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OwnTVIcon(act.icon, iconTint, Modifier.size(18.dp))
                MonoText(act.label, style = MonoThemeTokens.typography.button, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun MonoKeyHints(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    FlowRow(
        modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        hints.forEach { (key, label) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .defaultMinSize(minWidth = 28.dp)
                        .height(24.dp)
                        .background(colors.surfaceVariant, shapes.small)
                        .padding(horizontal = spacing.sm),
                    contentAlignment = Alignment.Center,
                ) {
                    MonoText(key, style = MonoThemeTokens.typography.meta, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(spacing.xs))
                MonoText(label, style = MonoThemeTokens.typography.meta, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
