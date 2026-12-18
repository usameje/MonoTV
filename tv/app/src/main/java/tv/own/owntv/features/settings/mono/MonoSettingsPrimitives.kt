package tv.own.owntv.features.settings.mono

import android.os.SystemClock
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.settings.LocalSettingsPanel
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.SettingValue
import tv.own.owntv.features.settings.StageAction
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.LocalTvImeWatcher
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.settings.formatSettingsCount
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val LONG_CLICK_GUARD_MS = 800L

@Composable
internal fun MonoToggle(on: Boolean, focused: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val track = when {
        on -> colors.accent
        focused -> colors.background.copy(alpha = 0.28f)
        else -> colors.surfaceVariant
    }
    val thumb = when {
        on -> colors.onAccent
        focused -> colors.background
        else -> colors.onSurfaceMuted
    }
    Box(
        Modifier
            .size(width = 42.dp, height = 24.dp)
            .clip(shapes.pill)
            .background(track, shapes.pill)
            .padding(3.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(18.dp).background(thumb, CircleShape))
    }
}

@Composable
internal fun MonoRadio(on: Boolean, focused: Boolean = false) {
    val colors = MonoThemeTokens.colors
    val ringColor = when {
        on -> colors.accent
        focused -> colors.background.copy(alpha = 0.7f)
        else -> colors.onSurfaceMuted
    }
    Canvas(Modifier.size(18.dp)) {
        val radius = size.minDimension / 2f
        val stroke = 2.dp.toPx()
        drawCircle(color = ringColor, radius = radius - stroke / 2f, style = Stroke(stroke))
        if (on) drawCircle(color = colors.accent, radius = radius * 0.45f)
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
        focused -> colors.background.copy(alpha = 0.16f)
        accentTint -> colors.accent.copy(alpha = 0.18f)
        else -> colors.surfaceVariant
    }
    val fg = when {
        focused -> colors.background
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
    keepPanel: Boolean = false,
) {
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
        focused -> colors.onBackground
        marked || keepPanel || editingHere -> colors.surfaceVariant
        else -> colors.surface
    }
    if ((focused || keepPanel) && panel != null) SideEffect { panel.help = help }

    Row(
        modifier
            .focusRequester(self)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .background(bg, shapes.card)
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
        MonoSettingRowBody(icon, title, desc, pinned, focused, Modifier.weight(1f))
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
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val iconTint = if (focused) colors.background else colors.onSurfaceMuted
    val titleColor = if (focused) colors.background else colors.onBackground
    val descColor = if (focused) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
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
                if (pinned) Box(Modifier.size(6.dp).background(if (focused) colors.background else colors.accent, CircleShape))
            }
            if (!desc.isNullOrBlank()) {
                MonoText(
                    text = desc,
                    style = MonoThemeTokens.typography.meta,
                    color = descColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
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
    val accentOrBg = if (focused) colors.background else colors.accent
    val mutedOrBg = if (focused) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
    val textOrBg = if (focused) colors.background else colors.onBackground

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
                OwnTVIcon(OwnTVIcon.CHEVRON_LEFT, mutedOrBg, Modifier.size(16.dp))
                MonoText(value.text.westernDigits(), style = type.label, color = accentOrBg, maxLines = 1, overflow = TextOverflow.Ellipsis)
                OwnTVIcon(OwnTVIcon.CHEVRON, mutedOrBg, Modifier.size(16.dp))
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
                // Fixed padding keeps layout identical on focus while isolating legacy Stage colors.
                Box(
                    Modifier
                        .background(if (focused) colors.background else Color.Transparent, shapes.small)
                        .padding(horizontal = spacing.sm, vertical = spacing.xs),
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
    val container = if (focused) colors.background.copy(alpha = 0.14f) else colors.surfaceVariant
    Row(
        Modifier.background(container, shapes.small).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        options.forEachIndexed { index, label ->
            val active = index == selected
            val pillBg = when {
                active && focused -> colors.background
                active -> colors.surface
                else -> Color.Transparent
            }
            val fg = when {
                active && focused -> colors.onBackground
                active -> colors.onBackground
                focused -> colors.background.copy(alpha = 0.78f)
                else -> colors.onSurfaceMuted
            }
            Box(
                Modifier
                    .background(pillBg, shapes.small)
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
    Column(Modifier.padding(horizontal = spacing.lg, vertical = spacing.md)) {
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
            .background(if (focused) colors.onBackground else colors.surface, shapes.card)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val fg = if (focused) colors.background else colors.onBackground
        val muted = if (focused) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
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
internal fun MonoFieldRow(
    icon: OwnTVIcon,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    help: SettingHelp? = null,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: KeyboardType = KeyboardType.Text,
    onDone: () -> Unit = {},
    backLabel: String? = null,
    submitHint: Pair<String, String>? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val panel = LocalSettingsPanel.current
    var editing by remember { mutableStateOf(false) }
    var shown by remember { mutableStateOf(false) }
    val rowFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val bring = remember { BringIntoViewRequester() }
    val stop = rememberFieldEditEffect(editing, fieldFocus, rowFocus, bring, onDone) { editing = false }
    PublishFieldHelp(panel, help, focused || editing, password, shown, submitHint, backLabel)
    val rowBg = when {
        focused && !editing -> colors.onBackground
        editing -> colors.surfaceVariant
        else -> colors.surface
    }
    val fg = if (focused && !editing) colors.background else colors.onBackground
    val muted = if (focused && !editing) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
    val border = if (editing) Modifier.border(2.dp, colors.accent, shapes.card) else Modifier

    Row(
        modifier
            .focusRequester(rowFocus)
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .then(border)
            .background(rowBg, shapes.card)
            .then(passwordToggleKeyModifier(password, editing) { shown = !shown })
            .combinedClickable(interactionSource = interaction, indication = null, onClick = { editing = true })
            .padding(horizontal = spacing.lg, vertical = spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(icon, muted, Modifier.size(20.dp))
        MonoFieldInputColumn(label, value, placeholder, editing, password, shown, keyboardType, fg, muted, fieldFocus, bring, onValueChange, stop, Modifier.weight(1f))
        MonoFieldTrailing(password, shown, focused, editing, panel == null, muted)
    }
}

@Composable
private fun rememberFieldEditEffect(
    editing: Boolean,
    fieldFocus: FocusRequester,
    rowFocus: FocusRequester,
    bring: BringIntoViewRequester,
    onDone: () -> Unit,
    clearEditing: () -> Unit,
): () -> Unit {
    val keyboard = LocalSoftwareKeyboardController.current
    val imeWatcher = LocalTvImeWatcher.current
    LaunchedEffect(editing) {
        if (editing) {
            imeWatcher?.onImeRequested()
            runCatching { fieldFocus.requestFocus() }
            delay(50)
            keyboard?.show()
            delay(120)
            runCatching { bring.bringIntoView() }
        } else {
            imeWatcher?.onImeDismissed()
        }
    }
    return {
        if (editing) {
            clearEditing()
            keyboard?.hide()
            runCatching { rowFocus.requestFocus() }
            onDone()
        }
    }
}

@Composable
private fun PublishFieldHelp(
    panel: tv.own.owntv.features.settings.SettingsPanelState?,
    help: SettingHelp?,
    active: Boolean,
    password: Boolean,
    shown: Boolean,
    submitHint: Pair<String, String>?,
    backLabel: String?,
) {
    if (!active || panel == null || help == null) return
    val hints = listOfNotNull(
        stringResource(R.string.common_ok) to stringResource(R.string.common_edit),
        if (password) "▶" to stringResource(if (shown) R.string.common_hide else R.string.common_show) else submitHint,
        stringResource(R.string.common_back) to (backLabel ?: stringResource(R.string.common_nav_settings)),
    )
    SideEffect { panel.help = help.copy(hints = hints) }
}

private fun passwordToggleKeyModifier(password: Boolean, editing: Boolean, onToggle: () -> Unit): Modifier =
    if (!password) Modifier
    else Modifier.onPreviewKeyEvent { e ->
        if (!editing && e.key == Key.DirectionRight) {
            if (e.type == KeyEventType.KeyDown) onToggle()
            true
        } else false
    }

@Composable
private fun MonoFieldInputColumn(
    label: String,
    value: String,
    placeholder: String,
    editing: Boolean,
    password: Boolean,
    shown: Boolean,
    keyboardType: KeyboardType,
    fg: Color,
    muted: Color,
    fieldFocus: FocusRequester,
    bring: BringIntoViewRequester,
    onValueChange: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier) {
        MonoText(label, style = MonoThemeTokens.typography.heading, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(top = 2.dp)) {
            if (value.isEmpty() && !editing) {
                MonoText(placeholder, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier
                    .fillMaxWidth()
                    .bringIntoViewRequester(bring)
                    .focusRequester(fieldFocus)
                    .focusProperties { canFocus = editing }
                    .onFocusChanged { if (editing && !it.isFocused) onStop() }
                    .onPreviewKeyEvent {
                        if (it.key == Key.Back) {
                            if (it.type == KeyEventType.KeyUp) onStop()
                            true
                        } else false
                    },
                textStyle = MonoThemeTokens.typography.meta.copy(color = fg),
                singleLine = true,
                cursorBrush = SolidColor(MonoThemeTokens.colors.accent),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (password && keyboardType == KeyboardType.Text) KeyboardType.Password else keyboardType,
                    imeAction = ImeAction.Done,
                    autoCorrectEnabled = if (password) false else null,
                ),
                keyboardActions = KeyboardActions(onDone = { onStop() }),
                visualTransformation = if (password && !shown) PasswordVisualTransformation() else VisualTransformation.None,
            )
        }
    }
}

@Composable
private fun MonoFieldTrailing(
    password: Boolean,
    shown: Boolean,
    focused: Boolean,
    editing: Boolean,
    showPasswordHint: Boolean,
    muted: Color,
) {
    if (password && (focused || editing) && !editing && showPasswordHint) {
        MonoText(
            "▶ " + stringResource(if (shown) R.string.common_hide else R.string.common_show),
            style = MonoThemeTokens.typography.label,
            color = muted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (focused && !editing) {
        MonoText(
            stringResource(R.string.common_edit),
            style = MonoThemeTokens.typography.label,
            color = MonoThemeTokens.colors.background,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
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
                focused -> colors.background
                act.danger -> colors.error
                else -> colors.onBackground
            }
            val iconTint = when {
                focused -> colors.background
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
                    .background(if (focused) colors.onBackground else colors.surfaceVariant, shapes.pill)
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

@Composable
internal fun MonoSettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoEdit: Boolean = false,
    onActivate: (() -> Unit)? = null,
    onEditingChange: (Boolean) -> Unit = {},
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val pillFocused by interaction.collectIsFocusedAsState()
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(autoEdit) { if (autoEdit) { delay(250); editing = true } }
    val pillFocus = remember { FocusRequester() }
    val fieldFocus = remember { FocusRequester() }
    val bring = remember { BringIntoViewRequester() }
    SearchFieldEditEffects(editing, fieldFocus, bring, onEditingChange)
    val bg = when {
        pillFocused && !editing -> colors.onBackground
        editing -> colors.surfaceVariant
        else -> colors.surface
    }
    val fg = if (pillFocused && !editing) colors.background else colors.onBackground
    val muted = if (pillFocused && !editing) colors.background.copy(alpha = 0.78f) else colors.onSurfaceMuted
    val border = if (editing) Modifier.border(2.dp, colors.accent, shapes.pill) else Modifier
    Row(
        modifier
            .height(44.dp)
            .then(border)
            .background(bg, shapes.pill)
            .focusRequester(pillFocus)
            .combinedClickable(interactionSource = interaction, indication = null) {
                if (onActivate != null) onActivate() else editing = true
            }
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, muted, Modifier.size(16.dp))
        SearchFieldTextInput(query, placeholder, editing, fg, muted, fieldFocus, pillFocus, bring, onQueryChange) {
            editing = false
        }
    }
}

@Composable
private fun SearchFieldEditEffects(
    editing: Boolean,
    fieldFocus: FocusRequester,
    bring: BringIntoViewRequester,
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
            runCatching { bring.bringIntoView() }
        } else {
            imeWatcher?.onImeDismissed()
        }
    }
    LaunchedEffect(editing, imeMetrics.keyboardTopPx, imeMetrics.visible) {
        if (editing && imeMetrics.visible) { delay(32); runCatching { bring.bringIntoView() } }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.SearchFieldTextInput(
    query: String,
    placeholder: String,
    editing: Boolean,
    fg: Color,
    muted: Color,
    fieldFocus: FocusRequester,
    pillFocus: FocusRequester,
    bring: BringIntoViewRequester,
    onQueryChange: (String) -> Unit,
    onStopEditing: () -> Unit,
) {
    val keyboard = LocalSoftwareKeyboardController.current
    val finish = {
        onStopEditing()
        keyboard?.hide()
        runCatching { pillFocus.requestFocus() }
        Unit
    }
    Box(Modifier.weight(1f)) {
        if (query.isEmpty()) {
            MonoText(placeholder, style = MonoThemeTokens.typography.label, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            modifier = Modifier
                .fillMaxWidth()
                .bringIntoViewRequester(bring)
                .focusRequester(fieldFocus)
                .focusProperties { canFocus = editing }
                .onFocusChanged { if (editing && !it.isFocused) onStopEditing() }
                .onPreviewKeyEvent {
                    if (it.key == Key.Back) {
                        if (it.type == KeyEventType.KeyUp) finish()
                        true
                    } else false
                },
            textStyle = MonoThemeTokens.typography.label.copy(color = fg),
            singleLine = true,
            cursorBrush = SolidColor(MonoThemeTokens.colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { finish() }),
        )
    }
}
