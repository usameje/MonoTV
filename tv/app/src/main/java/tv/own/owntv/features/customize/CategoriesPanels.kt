package tv.own.owntv.features.customize

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.categorylock.PinDoor
import tv.own.owntv.core.customize.MoveKind
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.profiles.PinPrompt
import tv.own.owntv.features.settings.page.SettingsChoice
import tv.own.owntv.features.settings.page.SettingsChoices
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoPinPanel
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.rememberShownAgainNote

/** The panel or question that is open over the page. */
@Composable
internal fun CategoriesPanels(vm: CustomizeViewModel, state: CategoriesState, rows: List<CustomizeCatRow>) {
    // The names of many at once have windows of their own.
    BulkRenameFlow(vm.bulk, returnFocus = state.row?.let(state.list::requester))
    val panel = state.panel ?: return
    val of = { key: String -> rows.firstOrNull { it.key == key } }
    when (panel) {
        is CategoriesPanel.Actions -> OrClose(state, of(panel.key)) { CategoryActions(vm, state, it) }
        is CategoriesPanel.Rename -> OrClose(state, of(panel.key)) { RenameCategory(vm, state, it) }
        is CategoriesPanel.Delete -> OrClose(state, of(panel.key)) { DeleteCategory(vm, state, it) }
        is CategoriesPanel.Several -> OrClose(state, of(panel.last)) { SeveralActions(vm, state, it) }
        CategoriesPanel.Create -> TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.window_new_category_line),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); state.close() },
            onDismiss = state::close,
        )
        CategoriesPanel.Order -> OrderChoice(vm, state)
        CategoriesPanel.FromProvider -> FromProviderChoice(vm, state)
        CategoriesPanel.More -> MoreActions(vm, state)
        CategoriesPanel.Restore -> RestoreQuestion(vm, state)
        is CategoriesPanel.CheckPin -> CheckPin(vm, state, panel.next)
        is CategoriesPanel.EditPin -> EditPin(vm, state, panel.edit)
    }
}

/** A category can go away under its own panel, by an update of the playlist: the panel goes with it. */
@Composable
private fun OrClose(state: CategoriesState, row: CustomizeCatRow?, content: @Composable (CustomizeCatRow) -> Unit) {
    if (row != null) content(row) else LaunchedEffect(Unit) { state.close() }
}

@Composable
private fun CategoryActions(vm: CustomizeViewModel, state: CategoriesState, row: CustomizeCatRow) {
    val first = remember { FocusRequester() }
    var moving by remember { mutableStateOf(false) }
    val shownAgain = rememberShownAgainNote()
    MonoSidePanelHost(
        title = row.displayName, icon = OwnTVIcon.FOLDER, line = null, titleMaxLines = 2, initialFocus = first, focusKey = moving,
        onBack = { if (moving) moving = false else state.close() },
        aside = if (moving) ({ CategoryPlace(vm, setOf(row.key)) }) else null,
    ) {
        if (moving) {
            MoveRows(first) { kind ->
                if (kind == MoveKind.TOP || kind == MoveKind.BOTTOM) vm.moveToEdge(row, top = kind == MoveKind.TOP) else vm.move(row, up = kind == MoveKind.UP)
            }
            return@MonoSidePanelHost
        }
        MonoSidePanelItem(stringResource(R.string.settings_page_category_open), { state.close(); vm.openItems(row) }, Modifier.focusRequester(first), OwnTVIcon.LIST)
        MonoSidePanelItem(stringResource(R.string.content_move), { moving = true }, icon = OwnTVIcon.MOVE, opens = true)
        MonoSidePanelItem(stringResource(R.string.settings_customize_rename), { state.open(CategoriesPanel.Rename(row.key)) }, icon = OwnTVIcon.PENCIL)
        MonoSidePanelItem(
            stringResource(if (row.hidden) R.string.settings_customize_show else R.string.settings_customize_hide),
            { vm.setCategoryHidden(row, !row.hidden); if (row.hidden) shownAgain(); state.close() },
            icon = OwnTVIcon.EYE_OFF,
        )
        MonoSidePanelItem(stringResource(R.string.settings_page_category_several), { vm.beginRange(row); state.close() }, icon = OwnTVIcon.LAYERS)
        // A provider's own category cannot be deleted.
        if (row.categoryId == null) {
            MonoSidePanelItem(stringResource(R.string.common_delete), { state.open(CategoriesPanel.Delete(row.key)) }, icon = OwnTVIcon.TRASH, danger = true)
        }
    }
}

/** The four ways to move; the panel stays, so that a category can go on step by step. */
@Composable
private fun ColumnScope.MoveRows(first: FocusRequester, onMove: (MoveKind) -> Unit) {
    MonoSidePanelItem(stringResource(R.string.settings_row_menu_move_up), { onMove(MoveKind.UP) }, Modifier.focusRequester(first), OwnTVIcon.CHEVRON_UP)
    MonoSidePanelItem(stringResource(R.string.settings_row_menu_move_down), { onMove(MoveKind.DOWN) }, icon = OwnTVIcon.CHEVRON_DOWN)
    MonoSidePanelItem(stringResource(R.string.settings_customize_move_top), { onMove(MoveKind.TOP) }, icon = OwnTVIcon.PAGE_TOWARD_FIRST)
    MonoSidePanelItem(stringResource(R.string.settings_customize_move_bottom), { onMove(MoveKind.BOTTOM) }, icon = OwnTVIcon.PAGE_TOWARD_LAST)
}

@Composable
private fun CategoryPlace(vm: CustomizeViewModel, keys: Set<String>) {
    val rows by vm.rows.collectAsStateWithLifecycle()
    moveWindow(rows, { it.key in keys }) { it.displayName }?.let { MovePlace(it) }
}

/** The choice of several ends at [last]: what happens to all of them. */
@Composable
private fun SeveralActions(vm: CustomizeViewModel, state: CategoriesState, last: CustomizeCatRow) {
    val first = remember { FocusRequester() }
    var moving by remember { mutableStateOf(false) }
    val shownAgain = rememberShownAgainNote()
    val keys = remember { vm.keysInRange(last).orEmpty().toSet() }
    val count = keys.size
    MonoSidePanelHost(
        title = pluralStringResource(R.plurals.settings_customize_range_selected, count, count),
        icon = OwnTVIcon.LAYERS, line = null, initialFocus = first, focusKey = moving,
        onBack = { if (moving) moving = false else { vm.cancelRange(); state.close() } },
        aside = if (moving) ({ CategoryPlace(vm, keys) }) else null,
    ) {
        if (moving) {
            MoveRows(first) { vm.moveRange(last, it) }
            return@MonoSidePanelHost
        }
        MonoSidePanelItem(stringResource(R.string.settings_customize_hide), { vm.applyRange(last, hidden = true); state.close() }, Modifier.focusRequester(first), OwnTVIcon.EYE_OFF)
        MonoSidePanelItem(stringResource(R.string.settings_customize_show), { vm.applyRange(last, hidden = false); shownAgain(); state.close() }, icon = OwnTVIcon.CHECK)
        MonoSidePanelItem(stringResource(R.string.settings_customize_rename), { vm.finishRenameRange(last); state.close() }, icon = OwnTVIcon.PENCIL)
        MonoSidePanelItem(stringResource(R.string.content_move), { moving = true }, icon = OwnTVIcon.MOVE, opens = true)
    }
}

@Composable
private fun RenameCategory(vm: CustomizeViewModel, state: CategoriesState, row: CustomizeCatRow) = TextInputDialog(
    title = stringResource(R.string.settings_customize_rename_category),
    initial = row.displayName,
    hint = stringResource(R.string.settings_customize_rename_hint, row.originalName),
    onConfirm = { name -> vm.renameCategory(row, name.takeIf { it.isNotBlank() }); state.close() },
    onDismiss = state::close,
)

@Composable
private fun DeleteCategory(vm: CustomizeViewModel, state: CategoriesState, row: CustomizeCatRow) = MonoConfirmDialog(
    icon = OwnTVIcon.TRASH,
    title = stringResource(R.string.settings_customize_delete_category, row.displayName),
    body = stringResource(R.string.settings_customize_delete_category_description),
    confirmLabel = stringResource(R.string.common_delete),
    onConfirm = { vm.deleteCustomCategory(row); state.close() },
    onCancel = state::close,
    focusCancel = true,
)

@Composable
private fun OrderChoice(vm: CustomizeViewModel, state: CategoriesState) {
    val sort by vm.currentSort.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.SORT,
        title = stringResource(R.string.settings_page_category_order),
        line = stringResource(R.string.settings_page_category_order_help),
        choices = listOf(SortMode.PLAYLIST, SortMode.ALPHA).map { SettingsChoice(it, stringResource(it.label)) },
        chosen = sort,
        onChoose = vm::setSort,
        onClose = state::close,
    )
}

@Composable
private fun FromProviderChoice(vm: CustomizeViewModel, state: CategoriesState) {
    val hide by vm.hideNewCategories.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.PLAYLIST,
        title = stringResource(R.string.settings_page_category_from_provider),
        line = stringResource(R.string.settings_page_category_from_provider_help),
        choices = listOf(
            SettingsChoice(false, stringResource(R.string.settings_customize_behavior_show)),
            SettingsChoice(true, stringResource(R.string.settings_customize_behavior_hide)),
        ),
        chosen = hide,
        onChoose = vm::setHideNewCategories,
        onClose = state::close,
    )
}

@Composable
private fun MoreActions(vm: CustomizeViewModel, state: CategoriesState) {
    val lock by vm.pinLock.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    MonoSidePanelHost(
        title = stringResource(R.string.settings_page_category_more), icon = OwnTVIcon.MORE, line = null, initialFocus = first, onBack = state::close,
    ) {
        MonoSidePanelItem(stringResource(R.string.settings_bulk_rename_title), { state.close(); vm.bulkRenameAll(autocleanup = false) }, Modifier.focusRequester(first), OwnTVIcon.PENCIL)
        MonoSidePanelItem(plain(stringResource(R.string.settings_bulk_rename_auto_cleanup)), { state.close(); vm.bulkRenameAll(autocleanup = true) }, icon = OwnTVIcon.REFRESH)
        when {
            !lock.loaded -> Unit
            lock.pin == null -> MonoSidePanelItem(plain(stringResource(R.string.settings_customize_set_pin)), { state.open(CategoriesPanel.EditPin(PinEdit.SET)) }, icon = OwnTVIcon.LOCK, wrapText = true)
            else -> {
                MonoSidePanelItem(plain(stringResource(R.string.settings_customize_change_pin)), { state.open(CategoriesPanel.CheckPin(PinEdit.CHANGE)) }, icon = OwnTVIcon.LOCK, wrapText = true)
                MonoSidePanelItem(stringResource(R.string.settings_customize_remove_pin), { state.open(CategoriesPanel.CheckPin(PinEdit.REMOVE)) }, icon = OwnTVIcon.LOCK, wrapText = true)
            }
        }
        MonoSidePanelItem(stringResource(R.string.settings_customize_restore_defaults), { state.open(CategoriesPanel.Restore) }, icon = OwnTVIcon.HISTORY, wrapText = true)
    }
}

/** Some of the older texts begin with a coloured sign; the panel has the app's own icons. */
internal fun plain(text: String): String = text.trimStart { !it.isLetter() }

@Composable
private fun RestoreQuestion(vm: CustomizeViewModel, state: CategoriesState) {
    val section by vm.section.collectAsStateWithLifecycle()
    val playlist by vm.restorePlaylistName.collectAsStateWithLifecycle()
    MonoConfirmDialog(
        icon = OwnTVIcon.HISTORY,
        title = stringResource(
            R.string.settings_customize_restore_defaults_title,
            stringResource(section.sectionTitle),
            playlist ?: stringResource(R.string.content_all_playlists),
        ),
        body = stringResource(R.string.settings_customize_restore_defaults_description),
        confirmLabel = stringResource(R.string.common_reset),
        onConfirm = { vm.restoreSectionDefaults(); state.close() },
        onCancel = state::close,
        focusCancel = true,
    )
}

/** Changing or removing the PIN needs the one in use first: without it every locked category would open. */
@Composable
private fun CheckPin(vm: CustomizeViewModel, state: CategoriesState, next: PinEdit) {
    val lock by vm.pinLock.collectAsStateWithLifecycle()
    val pin = lock.pin
    if (pin == null) {
        if (lock.loaded) LaunchedEffect(Unit) { state.close() }
        return
    }
    PinPrompt(
        pin = pin,
        door = PinDoor.CATEGORY,
        line = stringResource(if (next == PinEdit.REMOVE) R.string.settings_customize_remove_pin else R.string.settings_lock_change_pin),
        onUnlock = { state.open(CategoriesPanel.EditPin(next)) },
        onDismiss = state::close,
    )
}

@Composable
private fun EditPin(vm: CustomizeViewModel, state: CategoriesState, edit: PinEdit) {
    if (edit == PinEdit.REMOVE) {
        MonoConfirmDialog(
            icon = OwnTVIcon.LOCK,
            title = stringResource(R.string.settings_customize_remove_pin_title),
            body = stringResource(R.string.settings_customize_remove_pin_locks),
            confirmLabel = stringResource(R.string.settings_customize_remove),
            onConfirm = { vm.setPin(null); state.close() },
            onCancel = state::close,
        )
        return
    }
    // The new PIN, then the same once more.
    var entered by remember { mutableStateOf<String?>(null) }
    var mismatch by remember { mutableStateOf(false) }
    MonoPinPanel(
        title = stringResource(if (entered == null) R.string.settings_customize_new_pin else R.string.settings_customize_confirm_pin),
        line = stringResource(R.string.profiles_pin_digits),
        error = if (mismatch) stringResource(R.string.settings_customize_pin_mismatch) else null,
        onSubmit = { pin ->
            when (entered) {
                null -> entered = pin
                pin -> { vm.setPin(pin); state.close() }
                else -> mismatch = true
            }
        },
        onDismiss = state::close,
    )
}
