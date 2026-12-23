package tv.own.owntv.ui.components

import kotlinx.coroutines.delay
import tv.own.owntv.ui.stage.StagePopup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import tv.own.owntv.R
import tv.own.owntv.ui.stage.StageButton
import tv.own.owntv.ui.theme.mpx

/**
 * "Set TMDB name" in the Stage design: the user types the exact title (+ optional year)
 * to search TMDB under, overriding the auto-normalized provider title — the escape hatch when a match is
 * wrong or was negative-cached for 7 days; saving forces a fresh re-resolve.
 *
 * The title, the explanation, Title and Year side by side, then Cancel · Clear ([hasOverride] only) · Save
 * (does nothing while the title is blank).
 */
@Composable
fun SetTmdbNameDialog(
    initialTitle: String,
    initialYear: Int?,
    hasOverride: Boolean,
    onSave: (title: String, year: Int?) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit,
) {
    var title by remember { mutableStateOf(initialTitle) }
    var year by remember { mutableStateOf(initialYear?.toString() ?: "") }
    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { delay(80); runCatching { titleFocus.requestFocus() } }
    StagePopup(
        onDismiss = onDismiss,
        title = stringResource(R.string.setup_tmdb_name),
        body = stringResource(R.string.setup_tmdb_description),
        eyebrow = null,
        width = 940.mpx,
        buttons = {
            StageButton(stringResource(R.string.common_cancel), onClick = onDismiss)
            if (hasOverride) StageButton(stringResource(R.string.common_clear), onClick = onClear)
            StageButton(stringResource(R.string.common_save), onClick = { if (title.isNotBlank()) onSave(title.trim(), year.trim().toIntOrNull()) }, tinted = true)
        },
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(16.mpx)) {
            tv.own.owntv.features.settings.StageFieldRow(
                icon = tv.own.owntv.ui.components.OwnTVIcon.PENCIL,
                label = stringResource(R.string.common_title),
                value = title,
                onValueChange = { title = it },
                modifier = Modifier.weight(1f).focusRequester(titleFocus),
            )
            tv.own.owntv.features.settings.StageFieldRow(
                icon = tv.own.owntv.ui.components.OwnTVIcon.PENCIL,
                label = stringResource(R.string.setup_year_optional),
                value = year,
                onValueChange = { s -> year = s.filter { it.isDigit() }.take(4) },
                modifier = Modifier.width(390.mpx),
                keyboardType = KeyboardType.Number,
            )
        }
    }
}
