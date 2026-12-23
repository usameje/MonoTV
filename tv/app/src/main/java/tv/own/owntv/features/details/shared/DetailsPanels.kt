package tv.own.owntv.features.details.shared

import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.features.search.MonoSearchField
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A question before something that cannot be undone: the title asks, [message] says what it covers. Cancel has focus. */
@Composable
internal fun DetailsConfirmPanel(
    title: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    message: @Composable () -> Unit,
) {
    val cancel = remember { FocusRequester() }
    MonoSidePanelHost(title = title, titleMaxLines = 2, onBack = onDismiss, initialFocus = cancel) {
        message()
        PanelButtons(confirmLabel, onConfirm, onDismiss, cancelModifier = Modifier.focusRequester(cancel))
    }
}

/** A plain text line of a panel, lined up with its title. */
@Composable
internal fun PanelText(text: String) {
    MonoText(
        text,
        Modifier.fillMaxWidth().padding(horizontal = MonoSidePanelDefaults.TextInset),
        style = MonoThemeTokens.typography.meta,
        color = MonoThemeTokens.colors.onSurfaceMuted,
    )
}

/** Cancel and the confirming button, side by side, as in every panel with a field. */
@Composable
private fun PanelButtons(
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    cancelModifier: Modifier = Modifier,
    confirmModifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    Row(
        Modifier.fillMaxWidth().padding(start = spacing.xs, end = spacing.xs, top = MonoSidePanelDefaults.ButtonsGap),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        PillButton(stringResource(R.string.common_cancel), onDismiss, cancelModifier.weight(1f), translucent = true)
        PillButton(confirmLabel, onConfirm, confirmModifier.weight(1f), translucent = true)
    }
}

/** Deletes downloaded subtitles one by one; OK on a row deletes it, and the first one left takes focus. */
@Composable
internal fun DeleteSubtitlesPanel(subtitles: List<LinkedSubtitle>, onDelete: (LinkedSubtitle) -> Unit, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.player_subtitles_delete_title), titleMaxLines = 2, onBack = onBack,
        initialFocus = first, focusKey = subtitles.size,
    ) {
        subtitles.forEachIndexed { index, subtitle ->
            MonoSidePanelItem(
                text = subtitle.languageName ?: subtitle.language ?: stringResource(R.string.player_subtitles_subtitle),
                subtitle = subtitle.releaseName,
                icon = OwnTVIcon.TRASH,
                onClick = { onDelete(subtitle) },
                modifier = if (index == 0) Modifier.focusRequester(first) else Modifier,
            )
        }
    }
}

/** The name a title is matched to on TMDB by hand, as both view models hand it out. */
internal class TmdbName(val title: String, val year: Int?, val hasOverride: Boolean)

/** "Set TMDB name": the exact title and an optional year; Clear, when a name is set, goes back to the automatic match. */
@Composable
internal fun TmdbNamePanel(
    /** What the panel opens with; read once. */
    load: suspend () -> TmdbName,
    onSave: (title: String, year: Int?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var saved by remember { mutableStateOf<TmdbName?>(null) }
    LaunchedEffect(Unit) { saved = load() }
    val name = saved ?: return
    var title by remember { mutableStateOf(name.title) }
    var year by remember { mutableStateOf(name.year?.toString().orEmpty()) }
    val titleField = remember { FocusRequester() }
    val yearField = remember { FocusRequester() }
    val confirm = remember { FocusRequester() }
    val save = { if (title.isNotBlank()) onSave(title.trim(), year.toIntOrNull()) }
    MonoSidePanelHost(title = stringResource(R.string.setup_tmdb_name), onBack = onDismiss, initialFocus = titleField) {
        PanelText(stringResource(R.string.setup_tmdb_description))
        PanelField(R.string.common_title, title, { title = it }, titleField, yearField, save)
        PanelField(
            R.string.setup_year_optional, year, { typed -> year = typed.filter(Char::isDigit).take(4) }, yearField, confirm, save, KeyboardType.Number,
        )
        PanelButtons(stringResource(R.string.common_save), save, onDismiss, confirmModifier = Modifier.focusRequester(confirm))
        if (name.hasOverride) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_clear), icon = OwnTVIcon.TRASH, onClick = onClear,
                modifier = Modifier.padding(top = MonoThemeTokens.spacing.sm),
            )
        }
    }
}

@Composable
private fun PanelField(
    label: Int,
    value: String,
    onChange: (String) -> Unit,
    focus: FocusRequester,
    below: FocusRequester,
    onSubmit: () -> Unit,
    keyboardType: KeyboardType = KeyboardType.Unspecified,
) {
    MonoSidePanelSection(text = stringResource(label))
    MonoSearchField(
        query = value,
        onQueryChange = onChange,
        placeholder = String(),
        pillFocus = focus,
        focusDown = below,
        focusToResults = null,
        uiIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl,
        modifier = Modifier.fillMaxWidth().padding(horizontal = MonoThemeTokens.spacing.xs),
        onSubmit = onSubmit,
        icon = OwnTVIcon.PENCIL,
        keyboardType = keyboardType,
    )
}
