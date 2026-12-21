package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import tv.own.owntv.R
import tv.own.owntv.features.search.MonoSearchField
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * One text field in the shared side panel (the grid's Search, the category filter): the title, the same
 * field pill as the Search screen (focus fill, accent border while typing) and two translucent
 * [PillButton]s, Cancel and [confirmLabel]. OK on the field opens the keyboard; the keyboard's Search
 * key confirms. [onConfirm] gets the trimmed text, possibly empty. Back cancels.
 */
@Composable
fun MonoTextInputPanel(
    title: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    var value by remember { mutableStateOf(initial) }
    val field = remember { FocusRequester() }
    val confirm = remember { FocusRequester() }
    val cancel = remember { FocusRequester() }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    MonoSidePanelHost(title = title, onBack = onDismiss, initialFocus = field) {
        MonoSearchField(
            query = value,
            onQueryChange = { value = it },
            placeholder = "",
            pillFocus = field,
            focusDown = confirm,
            focusToResults = null,
            uiIsRtl = rtl,
            modifier = Modifier.fillMaxWidth().padding(horizontal = spacing.xs),
            onSubmit = { onConfirm(value.trim()) },
        )
        Row(
            Modifier.fillMaxWidth().padding(start = spacing.xs, end = spacing.xs, top = spacing.lg),
            horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        ) {
            PillButton(
                text = stringResource(R.string.common_cancel),
                onClick = onDismiss,
                translucent = true,
                modifier = Modifier.weight(1f).focusRequester(cancel).focusProperties { up = field },
            )
            PillButton(
                text = confirmLabel,
                onClick = { onConfirm(value.trim()) },
                translucent = true,
                modifier = Modifier.weight(1f).focusRequester(confirm).focusProperties { up = field },
            )
        }
    }
}
