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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val KEY_MIN_HEIGHT = 36.dp
private val ACTION_COLUMN_WIDTH = 124.dp
private val ACTION_ICON_SIZE = 16.dp

/**
 * Compact D-pad-tuned on-screen keyboard with English QWERTY and Arabic layouts.
 *
 * The grid is locked to [LayoutDirection.Ltr] so physical key positions never mirror when the app
 * UI is in Arabic RTL.
 */
@Composable
internal fun SearchOnScreenKeyboard(
    layout: SearchKeyboardLayout,
    onKey: (SearchKey) -> Unit,
    firstKeyFocus: FocusRequester,
    focusUp: FocusRequester,
    focusDown: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val rows = SearchKeyboardLayouts.rowsFor(layout)
    val actions = SearchKeyboardLayouts.actions()
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = modifier.fillMaxWidth().focusGroup(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.Top,
        ) {
            KeyboardCharacterGrid(
                rows = rows,
                onKey = onKey,
                firstKeyFocus = firstKeyFocus,
                focusUp = focusUp,
                focusDown = focusDown,
                modifier = Modifier.weight(1f),
            )
            KeyboardActionColumn(
                layout = layout,
                actions = actions,
                onKey = onKey,
                focusUp = focusUp,
                focusDown = focusDown,
                modifier = Modifier.width(ACTION_COLUMN_WIDTH),
            )
        }
    }
}

@Composable
private fun KeyboardCharacterGrid(
    rows: List<List<String>>,
    onKey: (SearchKey) -> Unit,
    firstKeyFocus: FocusRequester,
    focusUp: FocusRequester,
    focusDown: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val lastRow = rows.lastIndex
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        rows.forEachIndexed { rowIndex, chars ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            ) {
                chars.forEachIndexed { colIndex, char ->
                    val keyModifier = Modifier
                        .weight(1f)
                        .then(if (rowIndex == 1 && colIndex == 0) Modifier.focusRequester(firstKeyFocus) else Modifier)
                        .focusProperties {
                            if (rowIndex == 0) up = focusUp
                            if (rowIndex == lastRow) down = focusDown
                        }
                    MonoKeyCap(
                        label = char,
                        onClick = { onKey(SearchKey.CharKey(char)) },
                        modifier = keyModifier,
                    )
                }
            }
        }
    }
}

@Composable
private fun KeyboardActionColumn(
    layout: SearchKeyboardLayout,
    actions: List<SearchKeyAction>,
    onKey: (SearchKey) -> Unit,
    focusUp: FocusRequester,
    focusDown: FocusRequester,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val lastAction = actions.lastIndex
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(spacing.xs)) {
        actions.forEachIndexed { index, action ->
            MonoActionKey(
                action = action,
                layout = layout,
                onClick = { onKey(SearchKey.ActionKey(action)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .focusProperties {
                        if (index == 0) up = focusUp
                        if (index == lastAction) down = focusDown
                    },
            )
        }
    }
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
            .heightIn(min = KEY_MIN_HEIGHT)
            .background(if (focused) colors.onBackground else colors.surface, MonoThemeTokens.shapes.small)
            .clickable(interaction, null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button,
            color = if (focused) colors.background else colors.onBackground,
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
    val contentColor = if (focused) colors.background else colors.onBackground
    val (icon, label) = actionContent(action, layout)

    Box(
        modifier
            .heightIn(min = KEY_MIN_HEIGHT)
            .background(if (focused) colors.onBackground else colors.surfaceVariant, MonoThemeTokens.shapes.small)
            .clickable(interaction, null, onClick = onClick)
            .padding(horizontal = spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(spacing.xs),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                OwnTVIcon(icon, contentColor, Modifier.size(ACTION_ICON_SIZE))
            }
            MonoText(
                text = label,
                style = MonoThemeTokens.typography.button,
                color = contentColor,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun actionContent(action: SearchKeyAction, layout: SearchKeyboardLayout): Pair<OwnTVIcon?, String> =
    when (action) {
        SearchKeyAction.SWITCH_LANGUAGE -> OwnTVIcon.LANGUAGE to stringResource(
            if (layout == SearchKeyboardLayout.ENGLISH) R.string.search_keyboard_arabic else R.string.search_keyboard_english,
        )
        SearchKeyAction.SPACE -> null to stringResource(R.string.search_keyboard_space)
        SearchKeyAction.BACKSPACE -> OwnTVIcon.BACK to stringResource(R.string.search_keyboard_delete)
        SearchKeyAction.CLEAR -> OwnTVIcon.CLOSE to stringResource(R.string.search_clear)
    }
