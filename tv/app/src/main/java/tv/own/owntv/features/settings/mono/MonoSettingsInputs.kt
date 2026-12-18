package tv.own.owntv.features.settings.mono

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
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
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.LocalTvImeWatcher
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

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
private fun RowScope.SearchFieldTextInput(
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
