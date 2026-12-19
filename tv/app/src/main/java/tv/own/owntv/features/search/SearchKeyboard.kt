package tv.own.owntv.features.search

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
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
import tv.own.owntv.ui.components.mono.MonoMenuHeader
import tv.own.owntv.ui.components.mono.MonoMenuItem
import tv.own.owntv.ui.components.mono.MonoMenuPanel
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val MAX_GRID_ROWS = 5
private const val MAX_GRID_COLS = 12
private const val ACTION_COUNT = 4
private val KEY_HEIGHT = 34.dp
private val KEY_HORIZONTAL_GAP = 3.dp
private val ACTION_ICON_SIZE = 15.dp
private val GLOBE_ICON_SIZE = 17.dp
private val GLOBE_ICON_STROKE = 2.0.dp
private val LANGUAGE_ITEM_GAP = 5.dp
private val PICKER_WIDTH = 340.dp
private val PICKER_MAX_HEIGHT = 420.dp

private class KeyboardFocusMatrix(
    val chars: List<List<FocusRequester>>,
    val actions: List<FocusRequester>,
)

@Composable
private fun rememberKeyboardFocusMatrix(targets: SearchFocusTargets): KeyboardFocusMatrix = remember(targets) {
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
 * Compact fixed-column D-pad keyboard supporting all shipped MonoTV locales.
 *
 * The grid itself stays locked to [LayoutDirection.Ltr] so physical key positions never mirror in
 * RTL UI, while the results-facing edge respects [uiIsRtl].
 */
@Composable
internal fun SearchOnScreenKeyboard(
    layout: SearchKeyboardLayout,
    onKey: (SearchKey) -> Unit,
    onOpenLayoutPicker: () -> Unit,
    targets: SearchFocusTargets,
    focusToResultsTop: FocusRequester,
    focusToResultsBody: FocusRequester,
    uiIsRtl: Boolean,
    modifier: Modifier = Modifier,
) {
    val rows = SearchKeyboardLayouts.rowsFor(layout)
    val actions = SearchKeyboardLayouts.actions()
    val matrix = rememberKeyboardFocusMatrix(targets)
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
        Column(containerMod, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
            KeyboardCharacterGrid(rows, matrix, actions.size, targets, focusToResultsTop, focusToResultsBody, uiIsRtl, onKey)
            KeyboardActionRow(
                layout = layout,
                actions = actions,
                lastRowIndex = rows.lastIndex,
                lastRowCount = rows.last().size,
                matrix = matrix,
                targets = targets,
                focusToResultsBody = focusToResultsBody,
                uiIsRtl = uiIsRtl,
                onKey = onKey,
                onOpenLayoutPicker = onOpenLayoutPicker,
            )
        }
    }
}

@Composable
private fun KeyboardCharacterGrid(
    rows: List<List<String>>,
    matrix: KeyboardFocusMatrix,
    actionCount: Int,
    targets: SearchFocusTargets,
    focusToResultsTop: FocusRequester,
    focusToResultsBody: FocusRequester,
    uiIsRtl: Boolean,
    onKey: (SearchKey) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        rows.forEachIndexed { rowIndex, chars ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(KEY_HORIZONTAL_GAP),
            ) {
                chars.forEachIndexed { colIndex, char ->
                    val req = matrix.chars[rowIndex][colIndex]
                    val keyModifier = charKeyModifier(
                        rowIndex = rowIndex,
                        colIndex = colIndex,
                        rowCount = rows.size,
                        colCount = chars.size,
                        rows = rows,
                        matrix = matrix,
                        actionCount = actionCount,
                        targets = targets,
                        edgeTarget = if (rowIndex == 0) focusToResultsTop else focusToResultsBody,
                        uiIsRtl = uiIsRtl,
                        req = req,
                    )
                    MonoKeyCap(
                        label = char,
                        onClick = { onKey(SearchKey.CharKey(char)) },
                        modifier = keyModifier.weight(1f),
                    )
                }
            }
        }
    }
}

private fun charKeyModifier(
    rowIndex: Int,
    colIndex: Int,
    rowCount: Int,
    colCount: Int,
    rows: List<List<String>>,
    matrix: KeyboardFocusMatrix,
    actionCount: Int,
    targets: SearchFocusTargets,
    edgeTarget: FocusRequester,
    uiIsRtl: Boolean,
    req: FocusRequester,
): Modifier = Modifier
    .focusRequester(req)
    .onFocusChanged { if (it.isFocused) targets.lastKeyboardFocus = req }
    .focusProperties {
        up = if (rowIndex == 0) {
            targets.fieldFocus
        } else {
            val prevCount = rows[rowIndex - 1].size
            matrix.chars[rowIndex - 1][SearchKeyboardLayouts.adjacentColumn(colIndex, colCount, prevCount)]
        }
        down = if (rowIndex < rowCount - 1) {
            val nextCount = rows[rowIndex + 1].size
            matrix.chars[rowIndex + 1][SearchKeyboardLayouts.adjacentColumn(colIndex, colCount, nextCount)]
        } else {
            matrix.actions[SearchKeyboardLayouts.adjacentColumn(colIndex, colCount, actionCount)]
        }
        if (colIndex > 0) {
            left = matrix.chars[rowIndex][colIndex - 1]
        } else if (uiIsRtl) {
            left = edgeTarget
        }
        if (colIndex < colCount - 1) {
            right = matrix.chars[rowIndex][colIndex + 1]
        } else if (!uiIsRtl) {
            right = edgeTarget
        }
    }

@Composable
private fun KeyboardActionRow(
    layout: SearchKeyboardLayout,
    actions: List<SearchKeyAction>,
    lastRowIndex: Int,
    lastRowCount: Int,
    matrix: KeyboardFocusMatrix,
    targets: SearchFocusTargets,
    focusToResultsBody: FocusRequester,
    uiIsRtl: Boolean,
    onKey: (SearchKey) -> Unit,
    onOpenLayoutPicker: () -> Unit,
) {
    val lastAction = actions.lastIndex
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(KEY_HORIZONTAL_GAP),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        actions.forEachIndexed { index, action ->
            val req = matrix.actions[index]
            val keyMod = Modifier
                .weight(actionWeight(action))
                .focusRequester(req)
                .onFocusChanged { if (it.isFocused) targets.lastKeyboardFocus = req }
                .focusProperties {
                    up = matrix.chars[lastRowIndex][
                        SearchKeyboardLayouts.adjacentColumn(index, actions.size, lastRowCount)
                    ]
                    down = FocusRequester.Cancel
                    if (index > 0) left = matrix.actions[index - 1] else if (uiIsRtl) left = focusToResultsBody
                    if (index < lastAction) right = matrix.actions[index + 1] else if (!uiIsRtl) right = focusToResultsBody
                }
            MonoActionKey(
                action = action,
                layout = layout,
                onClick = {
                    if (action == SearchKeyAction.SWITCH_LANGUAGE) onOpenLayoutPicker()
                    else onKey(SearchKey.ActionKey(action))
                },
                modifier = keyMod,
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
            .background(if (focused) colors.focusFill else colors.surface, MonoThemeTokens.shapes.small)
            .clickable(interaction, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button,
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
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.small)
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
                    style = MonoThemeTokens.typography.meta,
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
        KeyboardGlobeIcon(contentColor)
        BasicText(
            text = isoCode,
            style = MonoThemeTokens.typography.meta.copy(color = contentColor, textAlign = TextAlign.Center),
            maxLines = 1,
            softWrap = false,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Minimal outline globe matching the top-bar and hero 2.0dp rounded monochrome icon stroke. */
@Composable
private fun KeyboardGlobeIcon(color: Color) {
    Canvas(Modifier.size(GLOBE_ICON_SIZE)) {
        val unit = size.minDimension / 24f
        val strokeWidth = GLOBE_ICON_STROKE.toPx() / unit
        val stroke = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        scale(unit, unit, pivot = Offset.Zero) {
            drawCircle(color = color, radius = 9.2f, center = Offset(12f, 12f), style = stroke)
            drawLine(color, Offset(2.8f, 12f), Offset(21.2f, 12f), strokeWidth = strokeWidth, cap = StrokeCap.Round)
            drawOval(color = color, topLeft = Offset(7.6f, 2.8f), size = Size(8.8f, 18.4f), style = stroke)
        }
    }
}

@Composable
private fun actionContent(action: SearchKeyAction): Pair<OwnTVIcon?, String>? = when (action) {
    SearchKeyAction.SPACE -> null to stringResource(R.string.search_keyboard_space)
    SearchKeyAction.BACKSPACE -> OwnTVIcon.BACK to stringResource(R.string.search_keyboard_delete)
    SearchKeyAction.CLEAR -> OwnTVIcon.CLOSE to stringResource(R.string.search_clear)
    SearchKeyAction.SWITCH_LANGUAGE -> null
}

@Composable
private fun layoutBadgeLabel(layout: SearchKeyboardLayout): String = when (layout) {
    SearchKeyboardLayout.ARABIC -> stringResource(R.string.search_keyboard_arabic)
    SearchKeyboardLayout.ENGLISH -> stringResource(R.string.search_keyboard_english)
    else -> layout.badge
}

/** Near-opaque popup allowing direct selection of any shipped keyboard layout. */
@Composable
internal fun SearchKeyboardLayoutPickerPopup(
    current: SearchKeyboardLayout,
    onSelect: (SearchKeyboardLayout) -> Unit,
    onDismiss: () -> Unit,
) {
    val activeFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { activeFocus.requestFocus() }
    }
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
            MonoMenuPanel(Modifier.width(PICKER_WIDTH).heightIn(max = PICKER_MAX_HEIGHT)) {
                MonoMenuHeader(title = stringResource(R.string.search_keyboard_layout_title))
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    SearchKeyboardLayout.entries.forEach { item ->
                        MonoMenuItem(
                            text = item.endonym,
                            value = layoutBadgeLabel(item),
                            checked = item == current,
                            onClick = { onSelect(item) },
                            modifier = if (item == current) Modifier.focusRequester(activeFocus) else Modifier,
                        )
                    }
                }
            }
        }
    }
}
