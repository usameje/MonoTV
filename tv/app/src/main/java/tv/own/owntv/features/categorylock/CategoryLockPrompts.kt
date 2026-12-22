package tv.own.owntv.features.categorylock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.ui.components.mono.MonoPinPanel
import tv.own.owntv.core.categorylock.CategoryLockPrompt
import tv.own.owntv.core.categorylock.CategoryLockUi
import tv.own.owntv.core.categorylock.SealedCategoryAction

/**
 * The category-lock PIN popups of section [type], in the shared PIN panel; [nameOf] is the
 * category's name as its list shows it. [onClosed]
 * hears every popup that goes away, with whether its PIN opened the category, so the screen can move
 * focus on to the items or back to the category. A popup asked for by a long-press action instead runs
 * that action through [onAction] once the PIN opens the category, and focus stays on the rail.
 */
@Composable
fun CategoryLockPrompts(
    type: MediaType,
    nameOf: (key: LiveKey) -> String?,
    onAction: (key: LiveKey, action: SealedCategoryAction) -> Unit,
    onClosed: (key: LiveKey, opened: Boolean) -> Unit,
) {
    val vm: CategoryLockViewModel = koinViewModel()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val latestOnAction by rememberUpdatedState(onAction)
    val latestOnClosed by rememberUpdatedState(onClosed)
    LaunchedEffect(vm, type) {
        vm.closed.collect {
            if (it.type != type) return@collect
            val then = it.then
            if (it.opened && then != null) latestOnAction(it.key, then)
            latestOnClosed(it.key, it.opened && then == null)
        }
    }
    val prompt = ui.prompt?.takeIf { it.type == type } ?: return
    CategoryPinPanel(prompt, ui, nameOf(prompt.key), vm::submit, vm::dismiss)
}

@Composable
private fun CategoryPinPanel(prompt: CategoryLockPrompt, ui: CategoryLockUi, name: String?, onSubmit: (String) -> Unit, onDismiss: () -> Unit) {
    if (prompt is CategoryLockPrompt.CreatePin) {
        MonoPinPanel(
            title = stringResource(if (prompt.firstPin == null) R.string.settings_customize_new_pin else R.string.settings_customize_confirm_pin),
            line = stringResource(R.string.profiles_pin_digits),
            error = if (prompt.mismatch) stringResource(R.string.settings_customize_pin_mismatch) else null,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    } else {
        MonoPinPanel(
            title = stringResource(R.string.settings_customize_enter_pin),
            line = name?.let { stringResource(R.string.content_pin_unlocks, it) } ?: stringResource(R.string.settings_customize_pin_locked),
            error = if (ui.wrong) stringResource(R.string.settings_customize_wrong_pin) else null,
            waitSeconds = ui.waitSeconds,
            onSubmit = onSubmit,
            onDismiss = onDismiss,
        )
    }
}
