package tv.own.owntv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.ui.components.mono.MonoTextInputPanel

/**
 * Types one text with our own keyboard (renaming a channel or category, naming a new one). [onConfirm]
 * receives the trimmed text, possibly empty, which callers treat as "reset to original"; without [allowBlank]
 * an empty text does nothing. [hint] is the line under the title and [label] what stands in the empty field.
 * [onDelete] adds a row that deletes the thing being named. [isName] off types the letters as they are.
 */
@Composable
fun TextInputDialog(
    title: String,
    initial: String = "",
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    label: String? = null,
    confirmLabel: String? = null,
    hint: String? = null,
    onDelete: (() -> Unit)? = null,
    allowBlank: Boolean = true,
    icon: OwnTVIcon = OwnTVIcon.PENCIL,
    isName: Boolean = true,
) {
    MonoTextInputPanel(
        title = title,
        initial = initial,
        confirmLabel = confirmLabel ?: stringResource(R.string.common_save),
        onConfirm = { if (allowBlank || it.isNotEmpty()) onConfirm(it) },
        onDismiss = onDismiss,
        placeholder = label ?: stringResource(R.string.common_name),
        icon = icon,
        line = hint,
        capitalise = isName,
        onDelete = onDelete,
    )
}
