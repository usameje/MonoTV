package tv.own.owntv.features.customize

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.pluralStringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.customize.BulkPreviewRow
import tv.own.owntv.core.customize.BulkRenameSession
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.shared.components.MonoSidePanelDefaults
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.R
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.res.stringResource

/** What a bulk rename would do, name by name: apply or decline each at the row, or all of them at the end side. */
@Composable
internal fun BulkReviewDialog(session: BulkRenameSession) {
    val rows = session.preview.collectAsStateWithLifecycle().value
    // The focus starts on the first name that changes (the others have no buttons), else on "Apply all".
    val firstChanged = rows.indexOfFirst { !it.unchanged }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(60); runCatching { first.requestFocus() } }
    // Applying or declining takes rows out of the list; the window keeps the focus inside.
    MonoPopupDialog(
        onDismiss = { session.done() },
        title = stringResource(R.string.settings_bulk_rename_review),
        body = stringResource(R.string.settings_bulk_rename_review_description),
        width = WIDE_WINDOW,
        scroll = false,
    ) {
        Row(
            Modifier.fillMaxWidth().padding(top = MonoThemeTokens.spacing.md).height(LIST_HEIGHT),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md),
        ) {
            LazyColumn(
                Modifier.weight(1f).fillMaxHeight(),
                contentPadding = PaddingValues(bottom = MonoThemeTokens.spacing.sm),
                verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
            ) {
                itemsIndexed(rows, key = { _, row -> row.key }) { index, row ->
                    BulkReviewRow(
                        row = row,
                        onApply = { session.applyRows(setOf(row.key)) },
                        onDecline = { session.declineRows(setOf(row.key)) },
                        applyModifier = if (index == firstChanged) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
            // In the middle of the height, so the key to the side from any row lands here without scrolling.
            Column(Modifier.width(SIDE_WIDTH).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs, Alignment.CenterVertically)) {
                BulkReviewCounts(rows)
                BulkButton(stringResource(R.string.settings_bulk_rename_apply_all), session::applyAll, if (firstChanged == -1) Modifier.focusRequester(first) else Modifier)
                BulkButton(stringResource(R.string.settings_bulk_rename_decline_all), session::declineAll)
                BulkButton(stringResource(R.string.settings_bulk_rename_edit_rules), session::editRules)
                BulkButton(stringResource(R.string.common_done), session::done)
            }
        }
    }
}

@Composable
private fun BulkButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PillButton(text, onClick, modifier.fillMaxWidth(), translucent = true, horizontalPadding = MonoThemeTokens.spacing.sm)

@Composable
private fun BulkReviewCounts(rows: List<BulkPreviewRow>) {
    val colors = MonoThemeTokens.colors
    val changed = rows.count { !it.unchanged }
    val same = rows.count { it.unchanged }
    val twice = rows.count { it.duplicate }
    Column(Modifier.fillMaxWidth().padding(bottom = MonoThemeTokens.spacing.sm), horizontalAlignment = Alignment.CenterHorizontally) {
        ReviewLine(pluralStringResource(R.plurals.settings_bulk_rename_will_change, changed, changed), colors.onBackground)
        ReviewLine(pluralStringResource(R.plurals.settings_bulk_rename_unchanged_count, same, same), colors.onSurfaceMuted)
        ReviewLine(pluralStringResource(R.plurals.settings_bulk_rename_duplicates_count, twice, twice), if (twice > 0) colors.error else colors.onSurfaceMuted)
    }
}

@Composable
private fun ReviewLine(text: String, color: Color) =
    MonoText(text, style = MonoThemeTokens.typography.meta, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)

/** The old name over the new one, and what is wrong with it if anything is. */
@Composable
private fun BulkReviewRow(row: BulkPreviewRow, onApply: () -> Unit, onDecline: () -> Unit, applyModifier: Modifier) {
    val colors = MonoThemeTokens.colors
    Row(
        Modifier.fillMaxWidth().background(colors.keyFill, MonoThemeTokens.shapes.medium)
            .padding(horizontal = MonoSidePanelDefaults.TextInset, vertical = MonoSidePanelDefaults.RowPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        Column(Modifier.weight(1f)) {
            MonoText(row.oldName, style = MonoThemeTokens.typography.label, color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (row.unchanged) {
                val why = if (row.blankRejected) R.string.settings_bulk_rename_blank_rejected else R.string.settings_bulk_rename_unchanged
                ReviewLine(stringResource(why), colors.onSurfaceMuted)
            } else {
                ReviewLine(stringResource(R.string.settings_bulk_rename_result, row.newName), if (row.duplicate) colors.error else colors.onBackground)
                if (row.duplicate) ReviewLine(stringResource(R.string.settings_bulk_rename_duplicate), colors.error)
            }
        }
        if (!row.unchanged) {
            PillButton(stringResource(R.string.settings_bulk_rename_apply), onApply, applyModifier, translucent = true, horizontalPadding = MonoThemeTokens.spacing.sm)
            PillButton(stringResource(R.string.settings_bulk_rename_decline), onDecline, translucent = true, horizontalPadding = MonoThemeTokens.spacing.sm)
        }
    }
}

private val LIST_HEIGHT = 280.dp
private val SIDE_WIDTH = 150.dp
