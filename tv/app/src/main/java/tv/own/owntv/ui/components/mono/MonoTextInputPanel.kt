package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.features.search.SearchFieldRow
import tv.own.owntv.features.search.SearchKeyboardFocus
import tv.own.owntv.features.search.SearchOnScreenKeyboard
import tv.own.owntv.features.search.rememberSearchLayoutChoice
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchQueryEditor
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.util.Locale

/** Wide enough for twelve keys in a row; the field, the keyboard and the buttons share it. */
internal val SearchEntryWidth = 440.dp
/** The width of a centred window with the keyboard in it. */
internal val TextWindowWidth = SearchEntryWidth + MonoSidePanelDefaults.EdgePadding * 2

/** The text of an open search window: our keys, the system keyboard and the voice button all write here. */
@Stable
internal class SearchEntry(
    initial: String,
    /** Writes the first letter our lower-case keys type as a capital, by the rules of this language: for names. */
    private val capitals: Locale? = null,
    /** What the field takes of a typed text. */
    private val accept: (String) -> String = { it },
) {
    var text by mutableStateOf(initial)
        private set

    fun type(typed: String) { text = accept(typed) }

    fun press(key: SearchKey) {
        val first = capitals != null && text.isEmpty() && key is SearchKey.CharKey
        type(SearchQueryEditor.apply(text, if (first) SearchKey.CharKey(key.value.replaceFirstChar { it.titlecase(capitals) }) else key))
    }

    val result: String get() = text.trim()
}

/**
 * A window that types a text (a search, a filter, a name), the shared panel in the centre of the screen: [icon], the title
 * and [line], the Search page's field with its voice button, our own keyboard, then Cancel and [confirmLabel].
 * Focus starts on the keyboard; the system keyboard opens only by OK on the field. [onConfirm] gets the trimmed
 * text, possibly empty. Back cancels and changes nothing. [capitalise] starts a name with a capital letter;
 * [onDelete] adds a last row that deletes the thing being named.
 */
@Composable
fun MonoTextInputPanel(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    placeholder: String = "",
    icon: OwnTVIcon = OwnTVIcon.SEARCH,
    line: String? = null,
    capitalise: Boolean = false,
    onDelete: (() -> Unit)? = null,
) {
    val locale = LocalConfiguration.current.locales[0]
    val entry = remember { SearchEntry(initial, capitals = locale.takeIf { capitalise }) }
    val keys = remember { SearchKeyboardFocus() }
    MonoSidePanelHost(
        title = title,
        onBack = onDismiss,
        icon = icon,
        line = line,
        initialFocus = keys.firstKeyFocus,
        width = TextWindowWidth,
        edge = MonoPanelEdge.CENTER,
    ) {
        MonoSearchEntry(entry, keys, placeholder, confirmLabel, { onConfirm(entry.result) }, onDismiss, icon = icon)
        if (onDelete != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_delete), icon = OwnTVIcon.TRASH, danger = true, onClick = onDelete,
                modifier = Modifier.padding(top = MonoThemeTokens.spacing.sm),
            )
        }
    }
}

/**
 * A search field on a page is a button for the search window: draws the window while it is open and returns
 * what opens it. [onQueryChange] runs on Search only.
 */
@Composable
internal fun searchWindow(
    title: String,
    query: String,
    onQueryChange: (String) -> Unit,
    onOpenChange: (Boolean) -> Unit = {},
): () -> Unit {
    var open by remember { mutableStateOf(false) }
    val show = { shown: Boolean -> open = shown; onOpenChange(shown) }
    if (open) {
        MonoTextInputPanel(
            title = title.trimEnd('…'),
            initial = query,
            confirmLabel = stringResource(R.string.common_search),
            onConfirm = { show(false); onQueryChange(it) },
            onDismiss = { show(false) },
        )
    }
    return { show(true) }
}

/** The field, the keyboard and the two buttons. [results] is what stands beside them at the end edge, if anything. */
@Composable
internal fun MonoSearchEntry(
    entry: SearchEntry,
    keys: SearchKeyboardFocus,
    placeholder: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    results: FocusRequester = FocusRequester.Cancel,
    icon: OwnTVIcon = OwnTVIcon.SEARCH,
) {
    Column(modifier) {
        SearchFieldRow(
            query = entry.text,
            onQueryChange = entry::type,
            fieldFocus = keys.fieldFocus,
            focusDown = keys.topRowKeyFocus,
            focusToResults = results,
            uiIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
            modifier = Modifier.fillMaxWidth(),
            placeholder = placeholder,
            onSubmit = onConfirm,
            endsWithIme = true,
            icon = icon,
            typedInto = true,
        )
        MonoEntryKeys(entry, keys, confirmLabel, onConfirm, onDismiss, results)
    }
}

/** Our keyboard typing into [entry], and the two buttons under it. */
@Composable
internal fun MonoEntryKeys(
    entry: SearchEntry,
    keys: SearchKeyboardFocus,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    results: FocusRequester = FocusRequester.Cancel,
) {
    val confirm = remember { FocusRequester() }
    val layout = rememberSearchLayoutChoice()
    Column(Modifier.padding(top = MonoThemeTokens.spacing.md)) {
        SearchOnScreenKeyboard(
            layout = layout.layout,
            onKey = entry::press,
            onOpenLayoutPicker = layout::openPicker,
            targets = keys,
            focusToResultsTop = results,
            focusToResultsBody = results,
            uiIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
            below = confirm,
        )
        SearchEntryButtons(confirmLabel, onConfirm, onDismiss, confirm, keys.keyboardGroupFocus, results)
    }
    layout.Picker(keys)
}

@Composable
private fun SearchEntryButtons(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
    confirm: FocusRequester,
    keyboard: FocusRequester,
    results: FocusRequester,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.fillMaxWidth().padding(top = MonoSidePanelDefaults.ButtonsGap),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        PillButton(
            text = stringResource(R.string.common_cancel),
            onClick = onCancel,
            translucent = true,
            modifier = Modifier.weight(1f).focusProperties { up = keyboard },
        )
        PillButton(
            text = confirmLabel,
            onClick = onConfirm,
            translucent = true,
            modifier = Modifier.weight(1f).focusRequester(confirm).focusProperties {
                up = keyboard
                end = results
            },
        )
    }
}
