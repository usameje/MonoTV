package tv.own.owntv.features.shell.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.features.settings.lock.MenuChangeGate
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoOptionsPanel
import tv.own.owntv.ui.components.mono.PANEL_PAGE_ROWS
import tv.own.owntv.ui.components.mono.PanelAction
import tv.own.owntv.ui.components.mono.PanelPages
import tv.own.owntv.ui.components.mono.panelPages

/** What the hold-OK menu of a category can hold; Back closes it, so there is no "Cancel". */
internal enum class CategoryMenuRow { FAVOURITE, SORT, MOVE, HIDE, LOCK, RESTORE }

private val ON_SECOND_PAGE = setOf(CategoryMenuRow.HIDE, CategoryMenuRow.LOCK, CategoryMenuRow.RESTORE)

/**
 * One page while everything fits, else [ON_SECOND_PAGE] goes behind "More options". "Restore" joins an open
 * menu a moment later, so its place is always counted: the pages must not change under the focus.
 */
internal fun categoryMenuRows(
    canFavourite: Boolean,
    sorts: Boolean,
    canMove: Boolean,
    canHide: Boolean,
    canLock: Boolean,
    restores: Boolean,
): PanelPages<CategoryMenuRow> {
    val rows = CategoryMenuRow.entries.filter {
        when (it) {
            CategoryMenuRow.FAVOURITE -> canFavourite
            CategoryMenuRow.SORT -> sorts
            CategoryMenuRow.MOVE -> canMove
            CategoryMenuRow.HIDE -> canHide
            CategoryMenuRow.LOCK -> canLock
            CategoryMenuRow.RESTORE -> restores
        }
    }
    if ((rows + CategoryMenuRow.RESTORE).distinct().size <= PANEL_PAGE_ROWS) return PanelPages(rows)
    val (second, first) = rows.partition { it in ON_SECOND_PAGE }
    return panelPages(first, listOf(second))
}

/** The hold-OK panel of a category, and the question "Restore" asks before it runs. */
@Composable
fun CategoryContextMenu(
    categoryName: String,
    canHide: Boolean,
    canMove: Boolean = true,
    onHide: () -> Unit,
    onMove: () -> Unit,
    onDismiss: () -> Unit,
    resetLabel: String? = null,
    /** What restoring will change; without any line there is no "Restore" row. */
    resetLines: List<String> = emptyList(),
    onReset: () -> Unit = {},
    locked: Boolean? = null,
    onToggleLock: () -> Unit = {},
    /** Whether it is a favourite; null leaves the row out. */
    favourite: Boolean? = null,
    onToggleFavourite: () -> Unit = {},
    /** Live's "Sort channels", with the order in use; null leaves it out. */
    sortValue: String? = null,
    onSort: () -> Unit = {},
    /** The category's label badge, beside its name. */
    badge: String? = null,
) {
    var confirmingReset by remember { mutableStateOf(false) }
    // The row the panel comes back to after "No" to the question.
    var startRow by remember { mutableStateOf<CategoryMenuRow?>(null) }
    val gate: MenuChangeGate = koinInject()
    val restoreLabel = resetLabel ?: stringResource(R.string.common_reset)
    if (confirmingReset) {
        MonoConfirmDialog(
            icon = OwnTVIcon.HISTORY,
            title = categoryName,
            body = stringResource(R.string.content_category_restore_question) + " " +
                resetLines.joinToString(stringResource(R.string.content_epg_bits_separator)),
            confirmLabel = restoreLabel,
            onConfirm = onReset,
            cancelLabel = stringResource(R.string.common_cancel),
            onCancel = { confirmingReset = false },
            // Restoring throws the own order and the hidden marks away.
            focusCancel = true,
        )
        return
    }
    val rows = categoryMenuRows(
        canFavourite = favourite != null,
        sorts = sortValue != null, canMove = canMove, canHide = canHide, canLock = locked != null,
        restores = resetLabel != null && resetLines.isNotEmpty(),
    )
    val actions = (rows.first + rows.more.flatten()).associateWith { row ->
        when (row) {
            CategoryMenuRow.FAVOURITE -> row.action(
                stringResource(if (favourite == true) R.string.content_remove_favourite else R.string.content_add_favourite),
                OwnTVIcon.FAVORITE,
            ) { onToggleFavourite() }
            CategoryMenuRow.SORT -> row.action(stringResource(R.string.live_sort_channels_title), OwnTVIcon.SORT, sortValue, onSort)
            CategoryMenuRow.MOVE -> row.action(stringResource(R.string.content_move), OwnTVIcon.MOVE) { gate.run(onMove) }
            CategoryMenuRow.HIDE -> row.action(stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF) { gate.run(onHide) }
            CategoryMenuRow.LOCK -> row.action(
                stringResource(if (locked == true) R.string.settings_customize_remove_lock else R.string.content_category_lock), OwnTVIcon.LOCK,
            ) { gate.run(onToggleLock) }
            CategoryMenuRow.RESTORE -> row.action(restoreLabel, OwnTVIcon.REFRESH) {
                gate.run {
                    startRow = CategoryMenuRow.RESTORE
                    confirmingReset = true
                }
            }
        }
    }
    MonoOptionsPanel(
        title = categoryName,
        pages = rows.map(actions::getValue),
        onDismiss = onDismiss,
        startKey = startRow?.name,
        header = badge?.let { { MonoMenuHeader(title = categoryName, badge = it) } },
    )
}

private fun CategoryMenuRow.action(label: String, icon: OwnTVIcon, value: String? = null, onClick: () -> Unit) =
    PanelAction(key = name, label = label, icon = icon, value = value, onClick = onClick)
