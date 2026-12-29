package tv.own.owntv.features.profiles

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoActionPanel
import tv.own.owntv.ui.components.mono.MonoPanelNote
import tv.own.owntv.ui.components.mono.MonoPinPanel
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.mono.MonoSwitchRow
import tv.own.owntv.ui.components.mono.MonoTextInputPanel
import tv.own.owntv.ui.components.mono.MonoWindowButton
import tv.own.owntv.ui.components.rememberDialogFocusRestore
import java.io.File

/** Everything the profile editor is holding until Save. */
@Stable
internal class ProfileDraft(initial: ProfileEntity? = null) {
    var name by mutableStateOf(initial?.name.orEmpty())
    var avatarId by mutableIntStateOf(initial?.avatarId ?: -1)
    var isKids by mutableStateOf(initial?.isKids ?: false)
    var pin by mutableStateOf("")
    private var removingPin by mutableStateOf(false)
    var removePin: Boolean
        get() = removingPin
        set(value) {
            removingPin = value
            if (value) pin = ""
        }
    var pendingPicture by mutableStateOf<File?>(null)

    /** A drawn avatar was chosen in place of the stored picture, which goes only on Save. */
    var dropPicture by mutableStateOf(false)

    fun nameTaken(takenNames: Set<String>): Boolean {
        val trimmed = name.trim()
        return trimmed.isNotEmpty() && trimmed.lowercase() in takenNames
    }

    /** null keeps the stored PIN, "" removes it, digits set a new one. */
    fun pinResult(): String? = when {
        removePin -> ""
        pin.isNotBlank() -> pin
        else -> null
    }
}

/**
 * Create / edit a profile: name, avatar, kids flag and an optional PIN. [initial] non-null = edit.
 * [onConfirm]'s dropPicture: the stored own picture gives way to the chosen avatar.
 */
@Composable
internal fun ProfileEditorDialog(
    initial: ProfileEntity?,
    onConfirm: (name: String, avatarId: Int, isKids: Boolean, pin: String?, picture: File?, dropPicture: Boolean) -> Unit,
    onDismiss: () -> Unit,
    takenNames: Set<String> = emptySet(),
    customPath: String = "",
    onPickPicture: ((File) -> Unit)? = null,
    onClearPicture: (() -> Unit)? = null,
) {
    val draft = remember { ProfileDraft(initial) }
    var window by remember { mutableStateOf<ProfileWindow?>(null) }
    val nameFocus = remember { FocusRequester() }
    val avatarFocus = remember { FocusRequester() }
    val pinFocus = remember { FocusRequester() }
    val dialogFocus = rememberDialogFocusRestore(window != null)
    val picturePath = draft.pendingPicture?.absolutePath ?: customPath.takeUnless { draft.dropPicture }.orEmpty()
    val nameTaken = draft.nameTaken(takenNames)
    val hasStoredPin = initial?.pinHash != null
    val saveEnabled = draft.name.isNotBlank() && !nameTaken &&
        (draft.removePin || draft.pin.isEmpty() || draft.pin.length >= 4)
    fun open(next: ProfileWindow, focus: FocusRequester) {
        dialogFocus.value = focus
        window = next
    }

    MonoActionPanel(
        icon = OwnTVIcon.PERSON,
        title = stringResource(if (initial == null) R.string.profiles_new else R.string.profiles_edit),
        line = null,
        onDismiss = onDismiss,
        first = nameFocus,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
            MonoWindowButton(
                stringResource(R.string.common_save),
                onClick = {
                    onConfirm(draft.name, draft.avatarId, draft.isKids, draft.pinResult(), draft.pendingPicture, draft.dropPicture)
                },
                enabled = saveEnabled,
            ),
        ),
    ) {
        ProfileForm(
            draft = draft,
            nameTaken = nameTaken,
            hasStoredPin = hasStoredPin,
            picturePath = picturePath,
            nameFocus = nameFocus,
            avatarFocus = avatarFocus,
            pinFocus = pinFocus,
            onOpenName = { open(ProfileWindow.NAME, nameFocus) },
            onOpenAvatar = { open(ProfileWindow.AVATAR, avatarFocus) },
            onOpenPin = { open(ProfileWindow.PIN, pinFocus) },
        )
    }
    ProfileEditorWindows(
        window = window,
        initial = initial,
        draft = draft,
        picturePath = picturePath,
        onPickPicture = onPickPicture,
        onClearPicture = onClearPicture,
        onWindow = { window = it },
    )
}

private enum class ProfileWindow { NAME, AVATAR, PICTURE, PIN }

@Composable
private fun ProfileEditorWindows(
    window: ProfileWindow?,
    initial: ProfileEntity?,
    draft: ProfileDraft,
    picturePath: String,
    onPickPicture: ((File) -> Unit)?,
    onClearPicture: (() -> Unit)?,
    onWindow: (ProfileWindow?) -> Unit,
) {
    when (window) {
        ProfileWindow.NAME -> ProfileNameWindow(draft) { onWindow(null) }
        ProfileWindow.AVATAR -> ProfileAvatarWindow(
            draft = draft,
            picturePath = picturePath,
            onOwnPicture = { onWindow(ProfileWindow.PICTURE) },
            onDismiss = { onWindow(null) },
        )
        ProfileWindow.PICTURE -> ProfilePictureWindow(
            isNew = initial == null,
            draft = draft,
            picturePath = picturePath,
            onPickPicture = onPickPicture,
            onClearPicture = onClearPicture,
            onDismiss = { onWindow(null) },
        )
        ProfileWindow.PIN -> ProfilePinWindow(draft) { onWindow(null) }
        null -> Unit
    }
}

@Composable
private fun ProfileForm(
    draft: ProfileDraft,
    nameTaken: Boolean,
    hasStoredPin: Boolean,
    picturePath: String,
    nameFocus: FocusRequester,
    avatarFocus: FocusRequester,
    pinFocus: FocusRequester,
    onOpenName: () -> Unit,
    onOpenAvatar: () -> Unit,
    onOpenPin: () -> Unit,
) {
    val nameHint = stringResource(R.string.profiles_name_hint)
    MonoSidePanelItem(
        text = stringResource(R.string.profiles_name),
        icon = OwnTVIcon.PENCIL,
        value = draft.name.ifBlank { nameHint },
        onClick = onOpenName,
        modifier = Modifier.focusRequester(nameFocus),
    )
    if (nameTaken) {
        MonoPanelNote(stringResource(R.string.profiles_name_taken), error = true)
    }
    MonoSidePanelItem(
        text = stringResource(R.string.profiles_avatar),
        leadingContent = { _, _ ->
            ProfilePortrait(
                avatarId = draft.avatarId,
                name = draft.name,
                picturePath = picturePath,
                modifier = Modifier.size(28.dp),
            )
        },
        opens = true,
        onClick = onOpenAvatar,
        modifier = Modifier.focusRequester(avatarFocus),
    )
    ProfileSwitches(draft, hasStoredPin, pinFocus, onOpenPin)
}

@Composable
private fun ProfileSwitches(
    draft: ProfileDraft,
    hasStoredPin: Boolean,
    pinFocus: FocusRequester,
    onOpenPin: () -> Unit,
) {
    MonoSwitchRow(
        text = stringResource(R.string.profiles_kids),
        subtitle = stringResource(R.string.profiles_kids_description),
        on = draft.isKids,
        onToggle = { draft.isKids = !draft.isKids },
    )
    if (!draft.removePin) {
        MonoSidePanelItem(
            text = stringResource(if (hasStoredPin) R.string.settings_lock_change_pin else R.string.profiles_optional_pin),
            icon = OwnTVIcon.LOCK,
            subtitle = stringResource(if (draft.pin.isNotBlank()) R.string.profiles_locked_tag else R.string.profiles_pin_digits),
            onClick = onOpenPin,
            modifier = Modifier.focusRequester(pinFocus),
        )
    }
    if (hasStoredPin) {
        MonoSwitchRow(
            text = stringResource(R.string.profiles_remove_pin),
            subtitle = stringResource(R.string.profiles_no_pin),
            on = draft.removePin,
            onToggle = { draft.removePin = !draft.removePin },
        )
    }
}

@Composable
private fun ProfileNameWindow(draft: ProfileDraft, onDismiss: () -> Unit) {
    MonoTextInputPanel(
        title = stringResource(R.string.profiles_name),
        initial = draft.name,
        confirmLabel = stringResource(R.string.common_ok),
        onConfirm = {
            draft.name = it
            onDismiss()
        },
        onDismiss = onDismiss,
        placeholder = stringResource(R.string.profiles_name_hint),
        icon = OwnTVIcon.PENCIL,
        capitalise = true,
    )
}

@Composable
private fun ProfileAvatarWindow(
    draft: ProfileDraft,
    picturePath: String,
    onOwnPicture: () -> Unit,
    onDismiss: () -> Unit,
) {
    ProfileAvatarPanel(
        selectedId = draft.avatarId,
        name = draft.name,
        picturePath = picturePath,
        onSelect = { id ->
            draft.avatarId = id
            draft.pendingPicture = null
            draft.dropPicture = true
            onDismiss()
        },
        onOwnPicture = onOwnPicture,
        onDismiss = onDismiss,
    )
}

@Composable
private fun ProfilePictureWindow(
    isNew: Boolean,
    draft: ProfileDraft,
    picturePath: String,
    onPickPicture: ((File) -> Unit)?,
    onClearPicture: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    ProfilePictureChooser(
        hasImage = picturePath.isNotBlank(),
        onPicked = { file ->
            draft.dropPicture = false
            if (isNew) draft.pendingPicture = file else onPickPicture?.invoke(file)
            onDismiss()
        },
        onClear = {
            if (isNew) draft.pendingPicture = null else onClearPicture?.invoke()
            onDismiss()
        },
        onDismiss = onDismiss,
    )
}

@Composable
private fun ProfilePinWindow(draft: ProfileDraft, onDone: () -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var mismatch by remember { mutableStateOf(false) }
    MonoPinPanel(
        title = stringResource(
            if (first == null) R.string.settings_customize_new_pin else R.string.settings_customize_confirm_pin,
        ),
        line = stringResource(R.string.profiles_pin_digits),
        error = if (mismatch) stringResource(R.string.settings_customize_pin_mismatch) else null,
        onSubmit = { entered ->
            val pending = first
            when {
                pending == null -> {
                    first = entered
                    mismatch = false
                }
                entered == pending -> {
                    draft.pin = entered
                    onDone()
                }
                else -> mismatch = true
            }
        },
        onDismiss = onDone,
    )
}
