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
import androidx.compose.ui.draw.alpha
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
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.features.settings.LocalSettingsPanel
import tv.own.owntv.features.settings.SettingHelp
import tv.own.owntv.features.settings.page.LocalSettingsInner
import tv.own.owntv.features.settings.page.innerRow
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.components.LocalTvImeWatcher
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.LocalPanelRows
import tv.own.owntv.ui.components.mono.searchWindow
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.components.MonoListRhythm
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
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
    /** Set = OK calls this instead of typing here (a search row opens the search window). */
    onActivate: (() -> Unit)? = null,
    /** An address, a user name or a code: hidden like a password, but readable while it is typed. */
    secret: Boolean = false,
    /** Off: dimmed and out of the focus order, the value stays. */
    enabled: Boolean = true,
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
    val hides = password || secret
    val stop = rememberFieldEditEffect(editing, fieldFocus, rowFocus, bring, onDone) { editing = false }
    PublishFieldHelp(panel, help, focused || editing, hides, shown, submitHint, backLabel)
    val inner = LocalSettingsInner.current != null
    // In a side panel it is one of the panel's rows.
    val inPanel = LocalPanelRows.current
    val settled = inPanel && LocalSettledPanel.current
    // As tall as the rows around it.
    val asRow = inner || settled
    if (inner && panel != null && (focused || editing)) SideEffect { panel.icon = icon; panel.last = rowFocus }
    val corner = if (inner) shapes.large else shapes.medium
    val rowBg = when {
        focused && !editing -> colors.focusFill
        (inner || inPanel) && !editing -> Color.Transparent
        editing -> colors.surfaceVariant
        else -> colors.surface
    }
    val fg = if (focused && !editing) colors.onFocus else colors.onBackground
    val muted = if (focused && !editing) colors.onFocusMuted else colors.onSurfaceMuted
    val border = if (editing) Modifier.border(2.dp, colors.accent, corner) else Modifier

    Row(
        modifier
            .then(if (inner) Modifier.innerRow().keyHint(MonoHint(help?.okHint ?: R.string.settings_key_change)) else Modifier)
            .focusRequester(rowFocus)
            .fillMaxWidth()
            .heightIn(min = if (asRow) MonoListRhythm.RowMinHeight else if (inPanel) MonoSidePanelDefaults.RowHeight else 56.dp)
            .alpha(if (enabled) 1f else 0.5f)
            .then(border)
            .background(rowBg, corner)
            .then(passwordToggleKeyModifier(hides, editing) { shown = !shown })
            .combinedClickable(interactionSource = interaction, indication = null, enabled = enabled, onClick = onActivate ?: { editing = true })
            .padding(
                horizontal = if (settled) MonoSidePanelDefaults.SettledRowInset else if (inPanel) MonoSidePanelDefaults.TextInset else spacing.lg,
                vertical = if (asRow) MonoListRhythm.RowPadding else if (inPanel) MonoSidePanelDefaults.RowPadding else spacing.md,
            ),
        horizontalArrangement = Arrangement.spacedBy(if (settled) MonoSidePanelDefaults.SettledRowGap else if (inPanel) 10.dp else spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!inner) OwnTVIcon(icon, muted, Modifier.size(if (inPanel) 18.dp else 20.dp))
        MonoFieldInputColumn(label, value, placeholder, editing, password, hides && !shown && !(secret && editing), keyboardType, fg, muted, fieldFocus, bring, onValueChange, stop, Modifier.weight(1f), typedWords = !hides)
        MonoFieldTrailing(hides, shown, focused, editing, panel == null || inner, muted)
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
    masked: Boolean,
    keyboardType: KeyboardType,
    fg: Color,
    muted: Color,
    fieldFocus: FocusRequester,
    bring: BringIntoViewRequester,
    onValueChange: (String) -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
    /** Words, that the keyboard may correct and learn. */
    typedWords: Boolean = true,
) {
    Column(modifier) {
        val asRow = LocalSettingsInner.current != null || LocalPanelRows.current
        val name = if (asRow) MonoThemeTokens.typography.label else MonoThemeTokens.typography.heading
        MonoText(label, style = name, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Box(Modifier.padding(top = if (asRow) MonoListRhythm.LineGap else 2.dp)) {
            // On an inner page and in a panel an example shows only while typing; at rest it reads like a value that is set.
            val rest = if (asRow) stringResource(R.string.player_subtitles_language_not_set) else placeholder
            if (value.isEmpty()) {
                MonoText(if (editing) placeholder else rest, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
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
                    autoCorrectEnabled = if (typedWords) null else false,
                ),
                keyboardActions = KeyboardActions(onDone = { onStop() }),
                visualTransformation = if (masked) PasswordVisualTransformation() else VisualTransformation.None,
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
    if (focused && !editing && LocalSettingsInner.current == null && !LocalPanelRows.current) {
        MonoText(
            stringResource(R.string.common_edit),
            style = MonoThemeTokens.typography.label,
            color = MonoThemeTokens.colors.onFocus,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Shows the query; OK opens the search window, or [onActivate] where a full page hands over to Settings search. */
@Composable
internal fun MonoSettingsSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    autoEdit: Boolean = false,
    onActivate: (() -> Unit)? = null,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val openWindow = searchWindow(placeholder, query, onQueryChange)
    LaunchedEffect(autoEdit) { if (autoEdit) { delay(250); openWindow() } }
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        modifier
            .height(44.dp)
            .background(if (focused) colors.focusFill else colors.surface, shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onActivate ?: openWindow)
            .padding(horizontal = spacing.lg),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.SEARCH, muted, Modifier.size(16.dp))
        MonoText(
            query.ifEmpty { placeholder },
            style = MonoThemeTokens.typography.label,
            color = if (query.isEmpty()) muted else fg,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
            modifier = Modifier.weight(1f),
        )
    }
}
