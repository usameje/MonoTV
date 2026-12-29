package tv.own.owntv.features.customize

import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoNotice
import tv.own.owntv.ui.components.OwnTVIcon
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.customize.BULK_RENAME_MAX_ROWS
import tv.own.owntv.core.customize.BulkRenameSession
import tv.own.owntv.core.customize.RenameRules
import tv.own.owntv.features.settings.PickerDialog
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.mono.MonoWindowButtons
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.MonoPopupDialog
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import androidx.compose.ui.unit.dp

/** The two wide windows of the bulk rename: the rules and the review. */
internal val WIDE_WINDOW = 720.dp
private val RULE_CHOICE_WIDTH = 150.dp

/** Which field of a rule-builder row a nested picker is editing (focus returns to that row after). */
private enum class RuleField { TYPE, PLACEMENT, VALUE }


/**
 * Hosts whichever bulk-rename dialog the session's screen calls for, and restores D-pad focus to
 * [returnFocus] (the row/pill that opened the flow) once the whole flow closes.
 */
@Composable
fun BulkRenameFlow(session: BulkRenameSession, returnFocus: FocusRequester? = null) {
    val screen by session.screen.collectAsStateWithLifecycle()
    var wasOpen by remember { mutableStateOf(false) }
    // The opener row can change while the flow is idle (a second span started) — always restore to
    // the LATEST row, not the one from the composition that saw the flow open.
    val currentReturnFocus by rememberUpdatedState(returnFocus)
    LaunchedEffect(screen) {
        if (screen != BulkRenameSession.Screen.NONE) {
            wasOpen = true
        } else if (wasOpen) {
            wasOpen = false
            currentReturnFocus?.let { opener ->
                kotlinx.coroutines.delay(60)
                runCatching { opener.requestFocus() }
            }
        }
    }
    when (screen) {
        BulkRenameSession.Screen.CHOICE -> BulkRenameChoicePopup(session)
        BulkRenameSession.Screen.BUILDER -> BulkRuleBuilderDialog(session)
        BulkRenameSession.Screen.REVIEW -> BulkReviewDialog(session)
        BulkRenameSession.Screen.RESTORE_CONFIRM -> BulkRestoreConfirmDialog(session)
        BulkRenameSession.Screen.REFUSED -> BulkRefusedDialog(session)
        BulkRenameSession.Screen.NONE -> Unit
    }
}

/** The four-way choice that opens a bulk rename. */
@Composable
private fun BulkRenameChoicePopup(session: BulkRenameSession) {
    val count = session.entries.collectAsStateWithLifecycle().value.size
    val addFocus = remember { FocusRequester() }
    MonoActionPanel(
        icon = OwnTVIcon.PENCIL,
        title = stringResource(R.string.settings_bulk_rename_title),
        line = pluralStringResource(R.plurals.settings_bulk_rename_selected, count, count),
        onDismiss = { session.close() },
        first = addFocus,
    ) {
        MonoSidePanelItem(
            text = stringResource(R.string.settings_bulk_rename_add_rule), onClick = { session.openBuilder() },
            modifier = Modifier.focusRequester(addFocus), icon = OwnTVIcon.ADD,
        )
        MonoSidePanelItem(text = stringResource(R.string.settings_bulk_rename_auto_cleanup), onClick = { session.autoCleanup() }, icon = OwnTVIcon.SPARKLE)
        MonoSidePanelItem(text = stringResource(R.string.settings_bulk_rename_restore_original), onClick = { session.requestRestore() }, icon = OwnTVIcon.REFRESH)
    }
}

/** Rule builder: rows of type/placement/value/✕, options checkboxes, Apply. */
@Composable
private fun BulkRuleBuilderDialog(session: BulkRenameSession) {
    val rules = session.rules.collectAsStateWithLifecycle().value
    val options = session.options.collectAsStateWithLifecycle().value
    // Draft rows edited locally until Apply commits them to the session (and starts the preview).
    var draft by remember { mutableStateOf(rules) }
    var trim by remember { mutableStateOf(options.trimLeftovers) }
    var ignoreCase by remember { mutableStateOf(options.ignoreCase) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    // Nested picker target: (row index, field). The row's focus is restored when it closes.
    var editing by remember { mutableStateOf<Pair<Int, RuleField>?>(null) }
    var pickerRow by remember { mutableIntStateOf(-1) }
    var pendingRowFocus by remember { mutableIntStateOf(Int.MIN_VALUE) }
    val addRuleFocus = remember { FocusRequester() }
    val rowFocusers = remember(draft.size) { List(draft.size) { FocusRequester() } }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(60)
        runCatching { (rowFocusers.firstOrNull() ?: addRuleFocus).requestFocus() }
    }
    // Adding/deleting a rule disposes and rebuilds row focus nodes. Hand focus to the new row or the
    // Add button explicitly instead of relying on spatial fallback through a full-screen scrim.
    LaunchedEffect(draft.size, pendingRowFocus) {
        if (pendingRowFocus != Int.MIN_VALUE) {
            kotlinx.coroutines.delay(60)
            val target = rowFocusers.getOrNull(pendingRowFocus) ?: addRuleFocus
            runCatching { target.requestFocus() }
            pendingRowFocus = Int.MIN_VALUE
        }
    }
    // Focus the row that opened a nested picker once that picker closes (a scrim teardown can leave
    // focus in limbo otherwise).
    LaunchedEffect(editing) {
        if (editing == null && pickerRow >= 0) {
            val row = pickerRow
            pickerRow = -1
            kotlinx.coroutines.delay(60)
            runCatching { rowFocusers.getOrNull(row)?.requestFocus() }
        } else if (editing != null) {
            pickerRow = editing!!.first
        }
    }
    BackHandler { session.backToChoice() }

    fun submit() {
        val (out, error) = checkedRules(draft)
        errorRes = error
        if (error == null) session.submitRules(out, RenameRules.Options(trimLeftovers = trim, ignoreCase = ignoreCase))
    }

    MonoPopupDialog(
        onDismiss = { session.backToChoice() },
        title = stringResource(R.string.settings_bulk_rename_rules_title),
        body = stringResource(R.string.settings_bulk_rename_rules_description),
        width = WIDE_WINDOW,
    ) {
        Column(Modifier.padding(top = MonoThemeTokens.spacing.md), verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
            draft.forEachIndexed { i, rule ->
                BulkRuleRow(
                    rule = rule,
                    onEdit = { field -> editing = i to field },
                    onRemove = {
                        val next = draft.toMutableList().apply { removeAt(i) }
                        draft = next
                        pendingRowFocus = if (next.isEmpty()) -1 else i.coerceAtMost(next.lastIndex)
                    },
                    modifier = if (i < rowFocusers.size) Modifier.focusRequester(rowFocusers[i]) else Modifier,
                )
            }
            MonoSidePanelItem(
                text = stringResource(R.string.settings_bulk_rename_add_another_rule),
                onClick = {
                    pendingRowFocus = draft.size
                    draft = draft + RenameRules.Rule(RenameRules.Action.ADD, RenameRules.Placement.PREFIX, "")
                },
                modifier = Modifier.focusRequester(addRuleFocus),
                icon = OwnTVIcon.ADD,
            )
        }
        MonoSidePanelDivider()
        // The two options, both on at first.
        MonoSwitchRow(text = stringResource(R.string.settings_bulk_rename_trim_spaces), on = trim, onToggle = { trim = !trim })
        MonoSwitchRow(text = stringResource(R.string.settings_bulk_rename_ignore_case), on = ignoreCase, onToggle = { ignoreCase = !ignoreCase })
        errorRes?.let { MonoPanelNote(stringResource(it), error = true) }
        MonoWindowButtons(
            listOf(
                MonoWindowButton(stringResource(R.string.common_cancel), { session.backToChoice() }),
                MonoWindowButton(stringResource(R.string.settings_bulk_rename_apply), { submit() }),
            ),
        )

        editing?.let { (i, field) ->
            RuleFieldEditor(
                rule = draft[i],
                field = field,
                onChange = { changed ->
                    // A rule changed by hand is no longer the ready-made one.
                    draft = draft.toMutableList().apply { set(i, changed.copy(pattern = null, autoLabel = null)) }
                    editing = null
                },
                onDismiss = { editing = null },
            )
        }
    }
}

/** The rules of [draft] that say something, or the text of what is wrong with them. */
private fun checkedRules(draft: List<RenameRules.Rule>): Pair<List<RenameRules.Rule>, Int?> {
    val out = mutableListOf<RenameRules.Rule>()
    for (rule in draft) {
        if (rule.pattern != null) {
            // Auto-cleanup rules are internal regexes, but remain visible/removable in this
            // editor so "Edit rules" genuinely tunes the generated preset.
            out += rule
        } else if (rule.action == RenameRules.Action.ADD) {
            if (RenameRules.tokensOf(rule).size != 1) return emptyList<RenameRules.Rule>() to R.string.settings_bulk_rename_add_single_value_error
            out += rule
        } else if (RenameRules.tokensOf(rule).isNotEmpty()) {
            out += rule
        }
    }
    return out to if (out.isEmpty()) R.string.settings_bulk_rename_rule_required else null
}

/** The window for one [field] of [rule]: a short list, or the words themselves. */
@Composable
private fun RuleFieldEditor(rule: RenameRules.Rule, field: RuleField, onChange: (RenameRules.Rule) -> Unit, onDismiss: () -> Unit) {
    when (field) {
        RuleField.TYPE -> PickerDialog(
            title = stringResource(R.string.settings_bulk_rename_rule_type),
            options = listOf(
                RenameRules.Action.ADD.name to stringResource(R.string.settings_bulk_rename_action_add),
                RenameRules.Action.REMOVE.name to stringResource(R.string.settings_bulk_rename_action_remove),
            ),
            selected = rule.action.name,
            onSelect = { onChange(rule.copy(action = RenameRules.Action.valueOf(it))) },
            onDismiss = onDismiss,
        )
        RuleField.PLACEMENT -> PickerDialog(
            title = stringResource(R.string.settings_bulk_rename_where),
            options = listOf(
                RenameRules.Placement.PREFIX.name to stringResource(R.string.settings_bulk_rename_before),
                RenameRules.Placement.SUFFIX.name to stringResource(R.string.settings_bulk_rename_after),
            ),
            selected = rule.placement.name,
            onSelect = { onChange(rule.copy(placement = RenameRules.Placement.valueOf(it))) },
            onDismiss = onDismiss,
        )
        RuleField.VALUE -> TextInputDialog(
            title = stringResource(R.string.settings_bulk_rename_rule_value),
            initial = rule.value,
            hint = stringResource(R.string.settings_bulk_rename_value_hint),
            isName = false,
            onConfirm = { onChange(rule.copy(value = it)) },
            onDismiss = onDismiss,
        )
    }
}

/** One rule: what it does, where, with which words, and the button that takes it out. */
@Composable
private fun BulkRuleRow(rule: RenameRules.Rule, onEdit: (RuleField) -> Unit, onRemove: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs),
    ) {
        RuleButton(
            stringResource(
                if (rule.action == RenameRules.Action.ADD) R.string.settings_bulk_rename_action_add else R.string.settings_bulk_rename_action_remove,
            ) + " ▾",
            onClick = { onEdit(RuleField.TYPE) }, modifier = Modifier.width(RULE_CHOICE_WIDTH),
        )
        RuleButton(
            stringResource(
                if (rule.placement == RenameRules.Placement.PREFIX) R.string.settings_bulk_rename_before else R.string.settings_bulk_rename_after,
            ) + " ▾",
            onClick = { onEdit(RuleField.PLACEMENT) }, modifier = Modifier.width(RULE_CHOICE_WIDTH),
        )
        RuleButton(ruleValue(rule), onClick = { onEdit(RuleField.VALUE) }, modifier = Modifier.weight(1f))
        RuleButton("✕", onClick = onRemove)
    }
}

@Composable
private fun RuleButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) =
    PillButton(text, onClick, modifier, translucent = true, horizontalPadding = MonoThemeTokens.spacing.md)

@Composable
private fun ruleValue(rule: RenameRules.Rule): String = rule.autoLabel?.let { label ->
    stringResource(
        when (label) {
            RenameRules.AutoLabel.COUNTRY_PROVIDER -> R.string.settings_bulk_rename_auto_country_provider
            RenameRules.AutoLabel.QUALITY_CODEC -> R.string.settings_bulk_rename_auto_quality_codec
            RenameRules.AutoLabel.EMOJI_SYMBOLS -> R.string.settings_bulk_rename_auto_emoji_symbols
        },
    )
} ?: rule.value.ifBlank { stringResource(R.string.settings_bulk_rename_value_example) }

/** Confirm before ↺ Restore original names — the only undo for a bulk apply, so it's not optional. */
@Composable
private fun BulkRestoreConfirmDialog(session: BulkRenameSession) {
    MonoConfirmDialog(
        icon = OwnTVIcon.HISTORY,
        title = stringResource(R.string.settings_bulk_rename_restore_title),
        body = stringResource(R.string.settings_bulk_rename_restore_description),
        confirmLabel = stringResource(R.string.settings_bulk_rename_restore),
        onConfirm = { session.confirmRestore() },
        onCancel = { session.backToChoice() },
    )
}

/** The > [BULK_RENAME_MAX_ROWS] refusal: a clear message, nothing else. */
@Composable
private fun BulkRefusedDialog(session: BulkRenameSession) {
    MonoNotice(
        icon = OwnTVIcon.WARNING,
        title = stringResource(R.string.settings_bulk_rename_too_many_title),
        body = stringResource(R.string.settings_bulk_rename_too_many_description),
        onDismiss = { session.dismissRefused() },
    )
}
