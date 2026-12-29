package tv.own.owntv.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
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
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.shared.components.LocalSettledPanel
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import java.io.File

private val EditorAvatarSize = 96.dp

internal enum class ProfileError { NAME_EMPTY, NAME_TAKEN, PIN_SHORT }

/** First validation problem blocking save, or null when the draft can be saved. */
internal fun validateProfileDraft(draft: ProfileDraft, takenNames: Set<String>): ProfileError? = when {
    draft.name.isBlank() -> ProfileError.NAME_EMPTY
    draft.nameTaken(takenNames) -> ProfileError.NAME_TAKEN
    !draft.removePin && draft.pin.isNotEmpty() && draft.pin.length < 4 -> ProfileError.PIN_SHORT
    else -> null
}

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
    var returnTo by remember { mutableStateOf<ProfileWindow?>(null) }
    var error by remember { mutableStateOf<ProfileError?>(null) }
    val nameFocus = remember { FocusRequester() }
    val avatarFocus = remember { FocusRequester() }
    val pinFocus = remember { FocusRequester() }
    val picturePath = draft.pendingPicture?.absolutePath ?: customPath.takeUnless { draft.dropPicture }.orEmpty()
    val nameTaken = draft.nameTaken(takenNames)
    val hasStoredPin = initial?.pinHash != null
    LaunchedEffect(draft.name, draft.pin, draft.removePin) { error = null }
    fun open(next: ProfileWindow) {
        returnTo = next
        window = next
    }
    fun trySave() {
        val problem = validateProfileDraft(draft, takenNames)
        if (problem != null) {
            error = problem
            val target = if (problem == ProfileError.PIN_SHORT) pinFocus else nameFocus
            runCatching { target.requestFocus() }
            return
        }
        error = null
        onConfirm(draft.name, draft.avatarId, draft.isKids, draft.pinResult(), draft.pendingPicture, draft.dropPicture)
    }

    CompositionLocalProvider(LocalSettledPanel provides true) {
        // Draw either the form or the next step so panels never stack; draft stays here across steps.
        if (window == null) {
            ProfileEditorFormPanel(
                isNew = initial == null,
                draft = draft,
                returnTo = returnTo,
                nameTaken = nameTaken,
                error = error,
                hasStoredPin = hasStoredPin,
                picturePath = picturePath,
                nameFocus = nameFocus,
                avatarFocus = avatarFocus,
                pinFocus = pinFocus,
                onOpen = ::open,
                onSave = ::trySave,
                onDismiss = onDismiss,
            )
        } else {
            ProfileEditorWindows(window, initial, draft, picturePath, onPickPicture, onClearPicture) { window = it }
        }
    }
}

@Composable
private fun ProfileEditorFormPanel(
    isNew: Boolean,
    draft: ProfileDraft,
    returnTo: ProfileWindow?,
    nameTaken: Boolean,
    error: ProfileError?,
    hasStoredPin: Boolean,
    picturePath: String,
    nameFocus: FocusRequester,
    avatarFocus: FocusRequester,
    pinFocus: FocusRequester,
    onOpen: (ProfileWindow) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
) {
    val firstFocus = when (returnTo) {
        ProfileWindow.AVATAR, ProfileWindow.PICTURE -> avatarFocus
        ProfileWindow.PIN -> pinFocus
        ProfileWindow.NAME, null -> nameFocus
    }
    MonoActionPanel(
        icon = OwnTVIcon.PERSON,
        title = stringResource(if (isNew) R.string.profiles_new else R.string.profiles_edit),
        line = null,
        onDismiss = onDismiss,
        first = firstFocus,
        focusKey = returnTo,
        buttons = listOf(
            MonoWindowButton(stringResource(R.string.common_save), onClick = onSave, primary = true),
            MonoWindowButton(stringResource(R.string.common_cancel), onDismiss),
        ),
    ) {
        ProfileForm(
            draft = draft,
            nameTaken = nameTaken,
            error = error,
            hasStoredPin = hasStoredPin,
            picturePath = picturePath,
            nameFocus = nameFocus,
            avatarFocus = avatarFocus,
            pinFocus = pinFocus,
            onOpenName = { onOpen(ProfileWindow.NAME) },
            onOpenAvatar = { onOpen(ProfileWindow.AVATAR) },
            onOpenPin = { onOpen(ProfileWindow.PIN) },
        )
    }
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
            onDone = { onWindow(null) },
            onDismiss = { onWindow(ProfileWindow.AVATAR) },
        )
        ProfileWindow.PIN -> ProfilePinWindow(draft) { onWindow(null) }
        null -> Unit
    }
}

@Composable
private fun ProfileForm(
    draft: ProfileDraft,
    nameTaken: Boolean,
    error: ProfileError?,
    hasStoredPin: Boolean,
    picturePath: String,
    nameFocus: FocusRequester,
    avatarFocus: FocusRequester,
    pinFocus: FocusRequester,
    onOpenName: () -> Unit,
    onOpenAvatar: () -> Unit,
    onOpenPin: () -> Unit,
) {
    ProfileAvatarHeader(
        avatarId = draft.avatarId,
        name = draft.name,
        picturePath = picturePath,
        onClick = onOpenAvatar,
        modifier = Modifier.focusRequester(avatarFocus),
    )
    val nameHint = stringResource(R.string.profiles_name_hint)
    MonoSidePanelItem(
        text = stringResource(R.string.profiles_name),
        icon = OwnTVIcon.PENCIL,
        value = draft.name.ifBlank { nameHint },
        onClick = onOpenName,
        modifier = Modifier.focusRequester(nameFocus),
    )
    val nameError = when {
        nameTaken || error == ProfileError.NAME_TAKEN -> R.string.profiles_name_taken
        error == ProfileError.NAME_EMPTY -> R.string.profiles_name_hint
        else -> null
    }
    if (nameError != null) {
        MonoPanelNote(stringResource(nameError), error = true)
    }
    ProfileSwitches(draft, error == ProfileError.PIN_SHORT, hasStoredPin, pinFocus, onOpenPin)
}

@Composable
private fun ProfileAvatarHeader(
    avatarId: Int,
    name: String,
    picturePath: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Column(
        modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 12.dp)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            Modifier
                .size(EditorAvatarSize)
                .monoFocusScale(focused)
                .monoFocusBorder(focused, CircleShape, colors.accent),
            contentAlignment = Alignment.Center,
        ) {
            ProfilePortrait(avatarId = avatarId, name = name, picturePath = picturePath, modifier = Modifier.fillMaxSize())
        }
        Row(
            Modifier
                .padding(top = 10.dp)
                .background(if (focused) colors.focusFill else Color.Transparent, MonoThemeTokens.shapes.small)
                .padding(horizontal = 10.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val ink = if (focused) colors.onFocus else colors.onSurfaceMuted
            OwnTVIcon(OwnTVIcon.PENCIL, ink, Modifier.size(14.dp))
            MonoText(
                text = stringResource(R.string.profiles_avatar),
                style = MonoThemeTokens.typography.meta,
                color = ink,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun ProfileSwitches(
    draft: ProfileDraft,
    pinError: Boolean,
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
        if (pinError) {
            MonoPanelNote(stringResource(R.string.profiles_pin_digits), error = true)
        }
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
    onDone: () -> Unit,
    onDismiss: () -> Unit,
) {
    ProfilePictureChooser(
        hasImage = picturePath.isNotBlank(),
        onPicked = { file ->
            draft.dropPicture = false
            if (isNew) draft.pendingPicture = file else onPickPicture?.invoke(file)
            onDone()
        },
        onClear = {
            if (isNew) draft.pendingPicture = null else onClearPicture?.invoke()
            onDone()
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
