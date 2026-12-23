package tv.own.owntv.features.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.SourceEntity
import tv.own.owntv.features.settings.mono.MonoAccentSwatches
import tv.own.owntv.features.settings.mono.MonoActionColumn
import tv.own.owntv.features.settings.mono.MonoFieldRow
import tv.own.owntv.features.settings.mono.MonoPanelChoices
import tv.own.owntv.features.settings.mono.MonoPanelStepper
import tv.own.owntv.features.settings.mono.MonoPanelSwitches
import tv.own.owntv.features.settings.mono.MonoPlaylistSyncList
import tv.own.owntv.features.settings.mono.MonoPopupSizeSample
import tv.own.owntv.features.settings.mono.MonoRadio
import tv.own.owntv.features.settings.mono.MonoSearchResultRow
import tv.own.owntv.features.settings.mono.MonoSettingPanelHeading
import tv.own.owntv.features.settings.mono.MonoSettingPanelLine
import tv.own.owntv.features.settings.mono.MonoSettingRow
import tv.own.owntv.features.settings.mono.MonoSettingsHeading
import tv.own.owntv.features.settings.mono.MonoSettingsNote
import tv.own.owntv.features.settings.mono.MonoSettingsPageScaffold
import tv.own.owntv.features.settings.mono.MonoSpanHelpBlock
import tv.own.owntv.ui.components.OwnTVIcon

/** What a settings row shows on its right. */
sealed interface SettingValue {
    /** A switch; OK flips it. */
    class Switch(val on: Boolean) : SettingValue
    /** A choice made in a picker. */
    class Choice(val text: String) : SettingValue
    /** Opens a screen of its own. */
    class Opens(val text: String?) : SettingValue
    /** Stepper value changed in place with Left/Right. */
    class Stepper(val text: String, val leading: (@Composable (focused: Boolean) -> Unit)? = null) : SettingValue
    /** Options side by side; Left/Right or OK cycle the selection. */
    class Segmented(val options: List<String>, val selected: Int) : SettingValue
    /** Counted overrides with optional Reset label. */
    class Saved(val text: String, val any: Boolean) : SettingValue
    /** Plain action text. */
    class Action(val text: String) : SettingValue
    /** Custom trailing content (swatches, tags). */
    class Custom(val content: @Composable () -> Unit) : SettingValue
}

/** Context panel explanation for one focused settings row. */
@Stable
data class SettingHelp(
    val title: String,
    val text: String,
    val choices: List<String> = emptyList(),
    val chosen: Int = -1,
    val recommended: Int = -1,
    val hints: List<Pair<String, String>> = emptyList(),
    val extra: (@Composable () -> Unit)? = null,
    val footer: (@Composable () -> Unit)? = null,
)

/** In-panel editor hosted in the right-hand settings context pane instead of a popup. */
class PanelEditor(
    val owner: Any,
    val onDismiss: () -> Unit,
    val content: @Composable ColumnScope.(help: SettingHelp?) -> Unit,
)

/** Choice list descriptor rendered inside [PanelChoices]. */
class PanelPicker(
    val options: List<Pair<String, String>>,
    val selected: String,
    val onSelect: (String) -> Unit,
    val descriptions: Map<String, String>,
    val searchable: Boolean,
    val preview: (@Composable (String) -> Unit)? = null,
)

/** Focused row help & active in-panel editor shared with descendants of a settings scaffold. */
@Stable
class SettingsPanelState {
    var help by mutableStateOf<SettingHelp?>(null)
    var editor by mutableStateOf<PanelEditor?>(null)
    var opener: FocusRequester? = null
}

val LocalSettingsPanel = staticCompositionLocalOf<SettingsPanelState?> { null }

/** Only the UI zoom's text names a number: the zoom below which it warns. */
@Composable
private fun settingHelpText(id: Int): String =
    if (id == R.string.settings_help_zoom) stringResource(id, tv.own.owntv.features.shell.mono.LocalLowRamZoom.current) else stringResource(id, *NO_ARGS)

/** Panel help text, choices, and remote hints for row [key]. */
@Composable
fun settingHelp(
    key: String?,
    title: String,
    desc: String?,
    value: SettingValue?,
    choices: List<String> = emptyList(),
    chosen: Int = -1,
    recommended: Int = -1,
    pinnable: Boolean = true,
): SettingHelp {
    val text = key?.let { SETTING_HELP[it] }?.let { settingHelpText(it) } ?: desc.orEmpty()
    if (value is SettingValue.Switch && choices.isEmpty()) {
        val rec = key?.let { SWITCH_RECOMMENDED[it] }?.let { if (it) 0 else 1 } ?: -1
        return SettingHelp(
            title,
            text,
            listOf(stringResource(R.string.common_on), stringResource(R.string.common_off)),
            if (value.on) 0 else 1,
            rec,
            settingHints(value, pinnable),
        )
    }
    val current = if (chosen >= 0) chosen else when (value) {
        is SettingValue.Choice -> choices.indexOf(value.text)
        is SettingValue.Segmented -> value.selected
        else -> -1
    }
    return SettingHelp(title, text, choices, current, recommended, settingHints(value, pinnable))
}

/** Resolved display title and subtitle line for a row. */
class SettingWords(val title: String, val line: String?)

@Composable
fun settingWords(key: String?, title: String, desc: String?): SettingWords = SettingWords(
    key?.let { SETTING_TITLE[it] }?.let { stringResource(it) } ?: title,
    key?.let { SETTING_LINE[it] }?.let { stringResource(it, *NO_ARGS) } ?: desc,
)

/** Key hints for a row from what pressing it does. */
@Composable
fun settingHints(value: SettingValue?, pinnable: Boolean = true): List<Pair<String, String>> {
    val ok = stringResource(R.string.common_ok)
    val change = stringResource(R.string.settings_key_change)
    val keys = when (value) {
        is SettingValue.Stepper -> listOf(ok to stringResource(R.string.settings_key_open), "◀ ▶" to change)
        is SettingValue.Segmented -> listOf("◀ ▶" to change)
        is SettingValue.Switch -> listOf(ok to stringResource(R.string.settings_key_switch))
        is SettingValue.Opens, null -> listOf(ok to stringResource(R.string.settings_key_open))
        else -> listOf(ok to change)
    }
    return keys + listOfNotNull(
        if (pinnable) stringResource(R.string.content_key_hold_ok) to stringResource(R.string.settings_row_menu_pin) else null,
        stringResource(R.string.common_back) to stringResource(R.string.common_nav_settings),
    )
}

@Composable
fun StageSettingsPage(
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
) = MonoSettingsPageScaffold(
    group = group,
    count = count,
    searchQuery = searchQuery,
    onSearchQuery = onSearchQuery,
    scroll = scroll,
    modifier = modifier,
    searchFocus = searchFocus,
    rowsFocus = rowsFocus,
    panel = panel,
    crumb = crumb,
    panelTop = panelTop,
    parents = parents,
    tools = tools,
    searchAutoEdit = searchAutoEdit,
    onSearchActivate = onSearchActivate,
    toolbar = toolbar,
    list = list,
    settingsRoot = settingsRoot,
    showSearch = showSearch,
    rows = rows,
)

@Composable
fun SettingPanelHeading(text: String, modifier: Modifier = Modifier) =
    MonoSettingPanelHeading(text, modifier)

/** Hosts [content] in the page's right-hand panel; returns false when no panel is present. */
@Composable
fun panelEditor(onDismiss: () -> Unit, content: @Composable ColumnScope.(help: SettingHelp?) -> Unit): Boolean {
    val panel = LocalSettingsPanel.current ?: return false
    val token = remember { Any() }
    val editor = PanelEditor(token, onDismiss, content)
    SideEffect { panel.editor = editor }
    DisposableEffect(panel) { onDispose { if (panel.editor?.owner === token) panel.editor = null } }
    return true
}

@Composable
fun ColumnScope.PanelChoices(picker: PanelPicker, help: SettingHelp?, onDismiss: () -> Unit) =
    MonoPanelChoices(picker, help, onDismiss)

@Composable
fun PanelStepper(
    value: String,
    onStep: (Int) -> Unit,
    onReset: (() -> Unit)?,
    onDone: () -> Unit,
    preview: (@Composable () -> Unit)? = null,
    confirm: Boolean = false,
) = MonoPanelStepper(value, onStep, onReset, onDone, preview, confirm)

@Composable
fun PanelSwitches(items: List<Triple<String, Boolean, () -> Unit>>, onDone: () -> Unit) =
    MonoPanelSwitches(items, onDone)

@Composable
fun PopupSizeSample(sizePercent: Int) = MonoPopupSizeSample(sizePercent)

@Composable
fun SettingPanelLine(label: String, value: String) = MonoSettingPanelLine(label, value)

@Composable
fun StageRadio(on: Boolean) = MonoRadio(on)

@Composable
fun StageSettingsHeading(text: String, count: Int?, first: Boolean = false) =
    MonoSettingsHeading(text, count, first)

@Composable
fun StageSettingRow(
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
    descTextDirection: TextDirection? = null,
) = MonoSettingRow(
    icon = icon,
    title = title,
    desc = desc,
    value = value,
    onClick = onClick,
    modifier = modifier,
    help = help,
    onLongClick = onLongClick,
    onStep = onStep,
    pinned = pinned,
    enabled = enabled,
    marked = marked,
    keepPanel = keepPanel,
    descTextDirection = descTextDirection,
)

@Composable
fun AccentSwatches(presets: List<Color>, current: Color) = MonoAccentSwatches(presets, current)

@Composable
fun StageSettingsNote(title: String, body: String?) = MonoSettingsNote(title, body)

@Composable
fun StageSearchResultRow(icon: OwnTVIcon, path: String, title: String, value: String?, onClick: () -> Unit) =
    MonoSearchResultRow(icon, path, title, value, onClick)

@Composable
fun PlaylistSyncList(sources: List<SourceEntity>) = MonoPlaylistSyncList(sources)

/** Settings search from a full page: OK on a full page's search field hands over to Settings search. */
val LocalSettingsSearch = staticCompositionLocalOf<(() -> Unit)?> { null }

@Composable
fun StageFullPage(
    parents: List<String>,
    title: String,
    count: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    scroll: ScrollState = rememberScrollState(),
    rowsFocus: FocusRequester = remember { FocusRequester() },
    tools: (@Composable RowScope.() -> Unit)? = null,
    panelTop: (@Composable ColumnScope.() -> Unit)? = null,
    toolbar: (@Composable RowScope.() -> Unit)? = null,
    list: (@Composable (Modifier) -> Unit)? = null,
    handleBack: Boolean = true,
    settingsRoot: Boolean = true,
    rows: @Composable ColumnScope.() -> Unit = {},
) {
    BackHandler(enabled = handleBack) { onBack() }
    val search = LocalSettingsSearch.current
    MonoSettingsPageScaffold(
        group = title,
        count = count,
        searchQuery = "",
        onSearchQuery = {},
        scroll = scroll,
        modifier = modifier,
        rowsFocus = rowsFocus,
        parents = parents,
        tools = tools,
        panelTop = panelTop,
        onSearchActivate = { search?.invoke() },
        toolbar = toolbar,
        list = list,
        settingsRoot = settingsRoot,
        showSearch = search != null,
        rows = rows,
    )
}

@Composable
fun StageFieldRow(
    icon: OwnTVIcon,
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    help: SettingHelp? = null,
    placeholder: String = "",
    password: Boolean = false,
    keyboardType: androidx.compose.ui.text.input.KeyboardType = androidx.compose.ui.text.input.KeyboardType.Text,
    onDone: () -> Unit = {},
    backLabel: String? = null,
    submitHint: Pair<String, String>? = null,
    onActivate: (() -> Unit)? = null,
) = MonoFieldRow(
    icon = icon,
    label = label,
    value = value,
    onValueChange = onValueChange,
    modifier = modifier,
    help = help,
    placeholder = placeholder,
    password = password,
    keyboardType = keyboardType,
    onDone = onDone,
    backLabel = backLabel,
    submitHint = submitHint,
    onActivate = onActivate,
)

/** A [StageFieldRow] that searches: OK opens the search window with our own keyboard. */
@Composable
fun StageSearchFieldRow(
    label: String,
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    help: SettingHelp? = null,
) = StageFieldRow(
    icon = OwnTVIcon.SEARCH,
    label = label,
    value = query,
    onValueChange = onQueryChange,
    modifier = modifier,
    help = help,
    placeholder = placeholder,
    onActivate = tv.own.owntv.ui.components.mono.searchWindow(label, query, onQueryChange),
)

/** One action of a list page's focused item, drawn in the panel. */
class StageAction(
    val icon: OwnTVIcon,
    val label: String,
    val onClick: () -> Unit,
    val onLongClick: (() -> Unit)? = null,
    val danger: Boolean = false,
)

@Composable
fun StageActionColumn(actions: List<StageAction>, back: FocusRequester?, first: FocusRequester? = null) =
    MonoActionColumn(actions, back, first)

@Composable
fun SpanHelpBlock() = MonoSpanHelpBlock()

@Composable
fun dotSeparator(): String = stringResource(R.string.settings_breadcrumb_eyebrow, "", "")
