package tv.own.owntv.features.profiles

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.features.settings.StageFieldRow
import tv.own.owntv.features.settings.mono.MonoPanelDivider
import tv.own.owntv.features.settings.mono.MonoToggle
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.LocalTvImeMetrics
import tv.own.owntv.ui.components.OwnTVAvatar
import tv.own.owntv.ui.components.OwnTVAvatars
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.components.mono.monoFocusScale
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.PopupFontTheme
import java.io.File

/** Mono modal popup container for Profile PIN & editor dialogs. */
@Composable
internal fun ProfileScrim(
    onDismiss: () -> Unit,
    title: String,
    width: Dp = 520.dp,
    body: String? = null,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) {
    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true) {
        MonoShellTheme {
            val ime = LocalTvImeMetrics.current
            val density = LocalDensity.current
            val colors = MonoThemeTokens.colors
            val spacing = MonoThemeTokens.spacing
            BoxWithConstraints(
                Modifier.fillMaxSize().background(colors.scrim).trapAllFocusExit().focusGroup(),
                contentAlignment = if (ime.visible) Alignment.TopCenter else Alignment.Center,
            ) {
                val edge = spacing.xl
                val room = if (ime.visible) with(density) { ime.keyboardTopPx.toDp() } - edge - spacing.md else maxHeight - edge * 2
                Column(
                    Modifier
                        .padding(top = if (ime.visible) edge else 0.dp)
                        .width(width.coerceAtMost(maxWidth - edge * 2))
                        .heightIn(max = room.coerceAtLeast(120.dp))
                        .background(colors.popupSurface, MonoThemeTokens.shapes.sheet)
                        .border(1.dp, colors.popupBorder, MonoThemeTokens.shapes.sheet)
                        .verticalScroll(rememberScrollState())
                        .padding(spacing.xl),
                ) {
                    MonoText(title, style = MonoThemeTokens.typography.title, color = colors.onBackground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    if (!body.isNullOrBlank()) {
                        MonoText(body, style = MonoThemeTokens.typography.body, color = colors.onSurfaceMuted, modifier = Modifier.padding(top = spacing.xs))
                    }
                    Spacer(Modifier.height(spacing.md))
                    content()
                    Row(
                        Modifier.fillMaxWidth().padding(top = spacing.lg),
                        horizontalArrangement = Arrangement.spacedBy(spacing.sm, Alignment.End),
                        verticalAlignment = Alignment.CenterVertically,
                        content = buttons,
                    )
                }
            }
        }
    }
}

/** Numeric PIN entry. Calls [onSubmit] with the entered digits. */
@Composable
internal fun PinDialog(title: String, onSubmit: (String) -> Unit, onDismiss: () -> Unit, compact: Boolean = false) {
    val dialog: @Composable () -> Unit = { PinDialogBody(title, onSubmit, onDismiss, compact) }
    if (compact) PopupFontTheme(content = dialog) else dialog()
}

@Composable
private fun PinDialogBody(title: String, onSubmit: (String) -> Unit, onDismiss: () -> Unit, compact: Boolean) {
    var pin by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val cancelFocus = remember { FocusRequester() }
    val okFocus = remember { FocusRequester() }
    ProfileScrim(
        onDismiss = onDismiss,
        title = title,
        width = if (compact) 360.dp else 440.dp,
        buttons = {
            PillButton(
                stringResource(R.string.common_cancel),
                onClick = onDismiss,
                modifier = Modifier.focusRequester(cancelFocus).focusProperties { end = okFocus },
                primary = false,
            )
            PillButton(
                stringResource(R.string.common_ok),
                onClick = { onSubmit(pin) },
                modifier = Modifier.focusRequester(okFocus).focusProperties { start = cancelFocus },
                primary = true,
                enabled = pin.length >= 4,
            )
        },
    ) {
        StageFieldRow(
            icon = OwnTVIcon.PENCIL,
            label = stringResource(R.string.profiles_pin),
            value = pin,
            onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            placeholder = stringResource(R.string.profiles_pin_placeholder),
            password = true,
            keyboardType = KeyboardType.NumberPassword,
        )
    }
}

/**
 * Create / edit a profile: name, avatar, kids flag and an optional PIN. [initial] non-null = edit.
 */
@Composable
internal fun ProfileEditorDialog(
    initial: ProfileEntity?,
    onConfirm: (name: String, avatarId: Int, isKids: Boolean, pin: String?, picture: File?) -> Unit,
    onDismiss: () -> Unit,
    takenNames: Set<String> = emptySet(),
    customPath: String = "",
    onPickPicture: ((File) -> Unit)? = null,
    onClearPicture: (() -> Unit)? = null,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var avatarId by remember { mutableIntStateOf(initial?.avatarId ?: -1) }
    var isKids by remember { mutableStateOf(initial?.isKids ?: false) }
    var pin by remember { mutableStateOf("") }
    var removePin by remember { mutableStateOf(false) }
    var pendingPicture by remember { mutableStateOf<File?>(null) }
    var choosingPicture by remember { mutableStateOf(false) }
    val picturePath = pendingPicture?.absolutePath ?: customPath
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    val nameTaken = name.trim().isNotEmpty() && name.trim().lowercase() in takenNames

    ProfileScrim(
        onDismiss = onDismiss,
        title = stringResource(if (initial == null) R.string.profiles_new else R.string.profiles_edit),
        buttons = {
            PillButton(stringResource(R.string.common_cancel), onClick = onDismiss, primary = false)
            PillButton(
                stringResource(if (initial == null) R.string.profiles_create else R.string.profiles_save),
                onClick = { onConfirm(name, avatarId, isKids, if (removePin) "" else pin.takeIf { it.isNotBlank() }, pendingPicture) },
                primary = true,
                enabled = name.isNotBlank() && !nameTaken && (removePin || pin.isEmpty() || pin.length >= 4),
            )
        },
    ) {
        ProfileEditorFields(
            initial = initial,
            name = name,
            onName = { name = it },
            nameTaken = nameTaken,
            avatarId = avatarId,
            onAvatarId = { avatarId = it },
            picturePath = picturePath,
            onChoosePicture = { choosingPicture = true },
            isKids = isKids,
            onKids = { isKids = it },
            removePin = removePin,
            onRemovePin = { removePin = it },
            pin = pin,
            onPin = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
            nameFocus = focus,
        )
    }
    if (choosingPicture) {
        ProfilePictureChooser(
            hasImage = picturePath.isNotBlank(),
            onPicked = { file -> if (onPickPicture != null) onPickPicture(file) else pendingPicture = file; choosingPicture = false },
            onClear = { if (onClearPicture != null) onClearPicture() else pendingPicture = null; choosingPicture = false },
            onDismiss = { choosingPicture = false },
        )
    }
}

@Composable
private fun ProfileEditorFields(
    initial: ProfileEntity?,
    name: String,
    onName: (String) -> Unit,
    nameTaken: Boolean,
    avatarId: Int,
    onAvatarId: (Int) -> Unit,
    picturePath: String,
    onChoosePicture: () -> Unit,
    isKids: Boolean,
    onKids: (Boolean) -> Unit,
    removePin: Boolean,
    onRemovePin: (Boolean) -> Unit,
    pin: String,
    onPin: (String) -> Unit,
    nameFocus: FocusRequester,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    StageFieldRow(
        icon = OwnTVIcon.PENCIL,
        label = stringResource(R.string.profiles_name),
        value = name,
        onValueChange = onName,
        modifier = Modifier.fillMaxWidth().focusRequester(nameFocus),
        placeholder = stringResource(R.string.profiles_name_hint),
    )
    if (nameTaken) {
        MonoText(stringResource(R.string.profiles_name_taken), style = MonoThemeTokens.typography.meta, color = colors.error, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.xs))
    }
    MonoText(stringResource(R.string.profiles_avatar), style = MonoThemeTokens.typography.label, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = spacing.md, bottom = spacing.xs))
    ProfileAvatarStrip(avatarId = avatarId, onSelect = onAvatarId)
    Spacer(Modifier.height(spacing.sm))
    ProfileOwnPictureRow(avatarId = avatarId, picturePath = picturePath, onClick = onChoosePicture)
    MonoPanelDivider()
    ToggleRow(label = stringResource(R.string.profiles_kids), desc = stringResource(R.string.profiles_kids_description), checked = isKids, onToggle = onKids)
    if (initial?.pinHash != null) {
        Spacer(Modifier.height(spacing.xs))
        ToggleRow(label = stringResource(R.string.profiles_remove_pin), desc = stringResource(R.string.profiles_no_pin), checked = removePin, onToggle = onRemovePin)
    }
    if (!removePin) {
        Spacer(Modifier.height(spacing.sm))
        StageFieldRow(
            icon = OwnTVIcon.PENCIL,
            label = if (initial?.pinHash != null) stringResource(R.string.profiles_change_pin) else stringResource(R.string.profiles_optional_pin),
            value = pin,
            onValueChange = onPin,
            modifier = Modifier.fillMaxWidth(),
            placeholder = stringResource(R.string.profiles_pin_digits),
            password = true,
            keyboardType = KeyboardType.NumberPassword,
        )
    }
}

@Composable
private fun ProfileAvatarStrip(avatarId: Int, onSelect: (Int) -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    LazyRow(horizontalArrangement = Arrangement.spacedBy(spacing.sm), contentPadding = PaddingValues(spacing.xs)) {
        items((-1 until OwnTVAvatars.COUNT).toList(), key = { it }, contentType = { "profile_avatar" }) { id ->
            val interaction = remember { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            Box(
                Modifier
                    .zIndex(if (focused) 1f else 0f)
                    .size(56.dp)
                    .monoFocusScale(focused)
                    .monoFocusBorder(focused, CircleShape, colors.accent)
                    .then(if (id == avatarId) Modifier.border(2.dp, colors.accent, CircleShape) else Modifier)
                    .background(colors.surfaceVariant, CircleShape)
                    .combinedClickable(interactionSource = interaction, indication = null) { onSelect(id) },
                contentAlignment = Alignment.Center,
            ) {
                OwnTVAvatar(avatarId = id, modifier = Modifier.size(44.dp))
            }
        }
    }
}

@Composable
private fun ProfileOwnPictureRow(avatarId: Int, picturePath: String, onClick: () -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (picturePath.isNotBlank()) {
            OwnTVAvatar(avatarId = avatarId, imagePath = picturePath, modifier = Modifier.size(28.dp))
        } else {
            OwnTVIcon(OwnTVIcon.IMAGE, if (focused) colors.onFocus else colors.onSurfaceMuted, Modifier.size(20.dp))
        }
        MonoText(
            stringResource(R.string.profiles_avatar_own_picture),
            style = MonoThemeTokens.typography.label,
            color = if (focused) colors.onFocus else colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ToggleRow(label: String, desc: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val fg = if (focused) colors.onFocus else colors.onBackground
    val muted = if (focused) colors.onFocusMuted else colors.onSurfaceMuted
    Row(
        Modifier
            .fillMaxWidth()
            .background(if (focused) colors.focusFill else colors.surfaceVariant, MonoThemeTokens.shapes.medium)
            .combinedClickable(interactionSource = interaction, indication = null) { onToggle(!checked) }
            .padding(horizontal = spacing.md, vertical = spacing.sm),
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            MonoText(label, style = MonoThemeTokens.typography.label, color = fg, maxLines = 1, overflow = TextOverflow.Ellipsis)
            MonoText(desc, style = MonoThemeTokens.typography.meta, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        MonoToggle(checked, onFocusSurface = focused)
    }
}
