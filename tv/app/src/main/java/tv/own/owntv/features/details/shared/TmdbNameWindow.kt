package tv.own.owntv.features.details.shared

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.R
import tv.own.owntv.features.search.MonoSearchField
import tv.own.owntv.features.search.SearchKeyboardFocus
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoEntryKeys
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.SearchEntry
import tv.own.owntv.ui.components.mono.TextWindowWidth
import tv.own.owntv.ui.shared.components.MonoPanelEdge
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The name a title is matched to on TMDB by hand, as both view models hand it out. */
internal class TmdbName(val title: String, val year: Int?, val hasOverride: Boolean)

private const val YEAR_DIGITS = 4

/** The digits of [typed], as many as a year has. */
internal fun yearDigits(typed: String): String = typed.filter(Char::isDigit).take(YEAR_DIGITS)

/**
 * "Set TMDB name": the exact title and an optional year beside it. Our keyboard types into the field that had the
 * focus last, which has the lighter fill. Clear, when a name is set, goes back to the automatic match.
 */
@Composable
internal fun TmdbNameWindow(
    /** What the window opens with; read once. */
    load: suspend () -> TmdbName,
    onSave: (title: String, year: Int?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var saved by remember { mutableStateOf<TmdbName?>(null) }
    LaunchedEffect(Unit) { saved = load() }
    val name = saved ?: return
    val title = remember { SearchEntry(name.title) }
    val year = remember { SearchEntry(name.year?.toString().orEmpty(), accept = ::yearDigits) }
    var typing by remember { mutableStateOf(title) }
    val keys = remember { SearchKeyboardFocus() }
    val save = { if (title.result.isNotEmpty()) onSave(title.result, year.result.toIntOrNull()) }
    MonoSidePanelHost(
        title = stringResource(R.string.setup_tmdb_name),
        onBack = onDismiss,
        icon = OwnTVIcon.MOVIES,
        line = stringResource(R.string.window_tmdb_line),
        initialFocus = keys.firstKeyFocus,
        width = TextWindowWidth,
        edge = MonoPanelEdge.CENTER,
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm)) {
            TmdbField(R.string.common_title, title, typing === title, { typing = title }, keys, save, Modifier.weight(1.5f))
            TmdbField(R.string.setup_year_optional, year, typing === year, { typing = year }, keys, save, Modifier.weight(1f), KeyboardType.Number)
        }
        MonoEntryKeys(typing, keys, stringResource(R.string.common_save), save, onDismiss)
        if (name.hasOverride) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_clear), icon = OwnTVIcon.TRASH, onClick = onClear,
                modifier = Modifier.padding(top = MonoThemeTokens.spacing.sm),
            )
        }
    }
}

@Composable
private fun TmdbField(
    label: Int,
    entry: SearchEntry,
    active: Boolean,
    onActive: () -> Unit,
    keys: SearchKeyboardFocus,
    onSubmit: () -> Unit,
    modifier: Modifier,
    keyboardType: KeyboardType = KeyboardType.Unspecified,
) {
    val own = remember { FocusRequester() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        MonoText(
            stringResource(label),
            Modifier.padding(horizontal = MonoSidePanelDefaults.TextInset),
            style = MonoThemeTokens.typography.meta,
            color = MonoThemeTokens.colors.onSurfaceMuted,
            maxLines = 1,
        )
        MonoSearchField(
            query = entry.text,
            onQueryChange = entry::type,
            placeholder = String(),
            // Up from the keyboard leads to the field it types into.
            pillFocus = if (active) keys.fieldFocus else own,
            focusDown = keys.topRowKeyFocus,
            focusToResults = null,
            uiIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
            modifier = Modifier.fillMaxWidth().onFocusChanged { if (it.hasFocus) onActive() },
            onSubmit = onSubmit,
            icon = OwnTVIcon.PENCIL,
            keyboardType = keyboardType,
            endsWithIme = true,
            typedInto = active,
        )
    }
}
