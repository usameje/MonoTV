package tv.own.owntv.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.MonoMenuPanel
import tv.own.owntv.ui.components.mono.MonoPanelList
import tv.own.owntv.ui.components.mono.OpenAtSelection
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.components.MonoSidePanelRow
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.text.control
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val MAX_GRID_ROWS = 5
private const val MAX_GRID_COLS = 12
private const val ACTION_COUNT = 4
private val KEY_HEIGHT = 34.dp

/** Between the keys, across and down. */
private val KEY_GAP = 4.dp
private val ACTION_ICON_SIZE = 15.dp
private val GLOBE_ICON_SIZE = 17.dp
private val GLOBE_ICON_STROKE = 2.0.dp
private val LANGUAGE_ITEM_GAP = 5.dp
private val PICKER_WIDTH = 340.dp
/** Room for the title and seven whole rows. */
private val PICKER_MAX_HEIGHT = 468.dp
private const val PICKER_ICON_EM = 1.3f

private class KeyboardFocusMatrix(
    val chars: List<List<FocusRequester>>,
    val actions: List<FocusRequester>,
)

/** Where a direction key leads from the keyboard's edges: [results] beside it, [below] under its last row. */
private class KeyboardExits(val resultsTop: FocusRequester, val resultsBody: FocusRequester, val below: FocusRequester)

@Composable
private fun rememberKeyboardFocusMatrix(targets: SearchKeyboardFocus): KeyboardFocusMatrix = remember(targets) {
    val chars = List(MAX_GRID_ROWS) { r ->
        List(MAX_GRID_COLS) { c ->
            when {
                r == 0 && c == 0 -> targets.topRowKeyFocus
                r == 1 && c == 0 -> targets.firstKeyFocus
                else -> FocusRequester()
            }
        }
    }
    val actions = List(ACTION_COUNT) { i ->
        if (i == 0) targets.switchLangFocus else FocusRequester()
    }
    KeyboardFocusMatrix(chars, actions)
}

/**
 * Compact fixed-column D-pad keyboard supporting all shipped MonoTV locales: the one keyboard of the Search
 * page and of every search window (`MonoTextInputPanel`). [below] takes the focus down from the last row.
 *
 * The grid itself stays locked to [LayoutDirection.Ltr] so physical key positions never mirror in
 * RTL UI, while the results-facing edge respects [uiIsRtl].
 */
@Composable
internal fun SearchOnScreenKeyboard(
    layout: SearchKeyboardLayout,
    onKey: (SearchKey) -> Unit,
    onOpenLayoutPicker: () -> Unit,
    targets: SearchKeyboardFocus,
    focusToResultsTop: FocusRequester,
    focusToResultsBody: FocusRequester,
    uiIsRtl: Boolean,
    modifier: Modifier = Modifier,
    below: FocusRequester = FocusRequester.Cancel,
) {
    val rows = SearchKeyboardLayouts.rowsFor(layout)
    val actions = SearchKeyboardLayouts.actions()
    val rowSizes = rows.map { it.size } + actions.size
    val matrix = rememberKeyboardFocusMatrix(targets)
    val exits = KeyboardExits(focusToResultsTop, focusToResultsBody, below)
    val keyFocus = { place: KeyPlace -> Modifier.keyFocus(place, rowSizes, matrix, targets, exits, uiIsRtl) }
    val containerMod = modifier
        .fillMaxWidth()
        .focusRequester(targets.keyboardGroupFocus)
        .focusProperties {
            onEnter = {
                val last = targets.lastKeyboardFocus
                if (!runCatching { last.requestFocus() }.getOrDefault(false)) {
                    runCatching { targets.firstKeyFocus.requestFocus() }
                }
            }
        }
        .focusGroup()

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Column(containerMod, verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
            KeyboardCharacterGrid(rows, keyFocus, onKey)
            KeyboardActionRow(layout, actions, { index -> keyFocus(KeyPlace(rows.size, index)) }, onKey, onOpenLayoutPicker)
        }
    }
}

@Composable
private fun KeyboardCharacterGrid(
    rows: List<List<String>>,
    keyFocus: (KeyPlace) -> Modifier,
    onKey: (SearchKey) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(KEY_GAP)) {
        rows.forEachIndexed { rowIndex, chars ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KEY_GAP),
            ) {
                chars.forEachIndexed { colIndex, char ->
                    MonoKeyCap(
                        label = char,
                        onClick = { onKey(SearchKey.CharKey(char)) },
                        modifier = keyFocus(KeyPlace(rowIndex, colIndex)).weight(1f),
                    )
                }
            }
        }
    }
}

/** One key's place in the focus order; [keyTarget] decides where each direction leads. */
private fun Modifier.keyFocus(
    place: KeyPlace,
    rowSizes: List<Int>,
    matrix: KeyboardFocusMatrix,
    targets: SearchKeyboardFocus,
    exits: KeyboardExits,
    uiIsRtl: Boolean,
): Modifier {
    fun requesterAt(at: KeyPlace) = if (at.row == rowSizes.lastIndex) matrix.actions[at.col] else matrix.chars[at.row][at.col]
    fun towards(step: KeyStep): FocusRequester = when (val target = keyTarget(place, step, rowSizes, uiIsRtl)) {
        is KeyTarget.Key -> requesterAt(target.place)
        KeyTarget.Field -> targets.fieldFocus
        KeyTarget.Below -> exits.below
        KeyTarget.Results -> if (place.row == 0) exits.resultsTop else exits.resultsBody
        KeyTarget.Free -> FocusRequester.Default
    }
    val own = requesterAt(place)
    return focusRequester(own)
        .onFocusChanged { if (it.isFocused) targets.lastKeyboardFocus = own }
        .focusProperties {
            up = towards(KeyStep.UP)
            down = towards(KeyStep.DOWN)
            left = towards(KeyStep.LEFT)
            right = towards(KeyStep.RIGHT)
        }
}

@Composable
private fun KeyboardActionRow(
    layout: SearchKeyboardLayout,
    actions: List<SearchKeyAction>,
    keyFocus: (Int) -> Modifier,
    onKey: (SearchKey) -> Unit,
    onOpenLayoutPicker: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(KEY_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEachIndexed { index, action ->
            MonoActionKey(
                action = action,
                layout = layout,
                onClick = {
                    if (action == SearchKeyAction.SWITCH_LANGUAGE) onOpenLayoutPicker()
                    else onKey(SearchKey.ActionKey(action))
                },
                modifier = keyFocus(index).weight(actionWeight(action)),
            )
        }
    }
}

private fun actionWeight(action: SearchKeyAction): Float = when (action) {
    SearchKeyAction.SWITCH_LANGUAGE -> 1.0f
    SearchKeyAction.SPACE -> 1.3f
    SearchKeyAction.BACKSPACE -> 1.05f
    SearchKeyAction.CLEAR -> 0.95f
}

@Composable
private fun MonoKeyCap(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier
            .height(KEY_HEIGHT)
            .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.medium)
            .clickable(interaction, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button.control(),
            color = if (focused) colors.onFocus else colors.onBackground,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun MonoActionKey(
    action: SearchKeyAction,
    layout: SearchKeyboardLayout,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val contentColor = if (focused) colors.onFocus else colors.onBackground
    val switchCd = if (action == SearchKeyAction.SWITCH_LANGUAGE) {
        stringResource(R.string.search_keyboard_switch_cd, layout.endonym)
    } else {
        null
    }

    Box(
        modifier
            .height(KEY_HEIGHT)
            .background(if (focused) colors.focusFill else colors.buttonFill, MonoThemeTokens.shapes.medium)
            .then(if (switchCd != null) Modifier.semantics { contentDescription = switchCd } else Modifier)
            .clickable(interaction, null, onClick = onClick)
            .padding(horizontal = spacing.xs),
        contentAlignment = Alignment.Center,
    ) {
        if (action == SearchKeyAction.SWITCH_LANGUAGE) {
            LanguageKeyContent(layout.isoCode, contentColor)
        } else {
            val content = actionContent(action) ?: return@Box
            val (icon, label) = content
            Row(
                horizontalArrangement = Arrangement.spacedBy(spacing.xs, Alignment.CenterHorizontally),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (icon != null) {
                    OwnTVIcon(icon, contentColor, Modifier.size(ACTION_ICON_SIZE))
                }
                MonoText(
                    text = label,
                    style = MonoThemeTokens.typography.meta.control(),
                    color = contentColor,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun LanguageKeyContent(isoCode: String, contentColor: Color) {
    Row(
        horizontalArrangement = Arrangement.spacedBy(LANGUAGE_ITEM_GAP, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.LANGUAGE, contentColor, Modifier.size(GLOBE_ICON_SIZE), strokeWidth = GLOBE_ICON_STROKE)
        BasicText(
            text = isoCode,
            style = MonoThemeTokens.typography.meta.control().copy(color = contentColor, textAlign = TextAlign.Center),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun actionContent(action: SearchKeyAction): Pair<OwnTVIcon?, String>? = when (action) {
    SearchKeyAction.SPACE -> null to stringResource(R.string.search_keyboard_space)
    SearchKeyAction.BACKSPACE -> OwnTVIcon.BACKSPACE to stringResource(R.string.search_keyboard_delete)
    SearchKeyAction.CLEAR -> OwnTVIcon.CLEAR to stringResource(R.string.search_clear)
    SearchKeyAction.SWITCH_LANGUAGE -> null
}

/** Near-opaque popup allowing direct selection of any shipped keyboard layout. */
@Composable
internal fun SearchKeyboardLayoutPickerPopup(
    current: SearchKeyboardLayout,
    onSelect: (SearchKeyboardLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeFocus = remember { FocusRequester() }
    val layouts = SearchKeyboardLayout.entries
    val listState = rememberLazyListState(current.ordinal)
    OwnTVPopup(
        onDismissRequest = onDismiss,
        dismissOnBackPress = true,
        stageLayout = true,
        stageScaled = false,
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .background(MonoThemeTokens.colors.scrim)
                .trapAllFocusExit()
                .focusGroup(),
            contentAlignment = Alignment.Center,
        ) {
            MonoMenuPanel(Modifier.padding(vertical = MonoThemeTokens.spacing.tvSafeVertical).width(PICKER_WIDTH).heightIn(max = PICKER_MAX_HEIGHT)) {
                LayoutPickerTitle()
                OpenAtSelection(listState, current.ordinal, activeFocus)
                MonoPanelList(listState, Modifier.fillMaxWidth().weight(1f, fill = false), rowCount = layouts.size) {
                    items(layouts, key = { it.name }) { item ->
                        MonoSidePanelRow(
                            text = item.endonym,
                            checked = item == current,
                            onClick = { onSelect(item) },
                            modifier = if (item == current) Modifier.focusRequester(activeFocus) else Modifier,
                            // Not the row's value: the code sits on the name's own centre line.
                            trailing = { tint -> MonoText(item.codes, style = MonoThemeTokens.typography.meta.control(), color = tint, maxLines = 1) },
                        )
                    }
                }
            }
        }
    }
}

/** The title with a keyboard before it, a little taller than its letters at every text size. */
@Composable
private fun LayoutPickerTitle() {
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.heading.control()
    val color = MonoThemeTokens.colors.onBackground
    val iconSize = with(LocalDensity.current) { (style.fontSize * PICKER_ICON_EM).toDp() }
    Row(
        Modifier.padding(start = spacing.sm, end = spacing.sm, top = spacing.xs, bottom = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnTVIcon(OwnTVIcon.KEYBOARD, color, Modifier.size(iconSize))
        MonoText(
            text = stringResource(R.string.search_keyboard_layout_title),
            style = style,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
