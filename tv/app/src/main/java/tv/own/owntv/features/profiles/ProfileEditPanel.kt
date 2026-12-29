package tv.own.owntv.features.profiles

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ProfileEntity

/** The names a profile may not take. They stay unique: a backup finds its profile by name. */
internal fun takenProfileNames(profiles: List<ProfileEntity>, except: Long? = null): Set<String> =
    profiles.filter { it.id != except }.map { it.name.trim().lowercase() }.toSet()

/** The editor of an existing [profile], as Settings and the start screen open it. */
@Composable
internal fun ProfileEditPanel(vm: ProfilesViewModel, profile: ProfileEntity, onClosed: () -> Unit) {
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    ProfileEditorDialog(
        initial = profile,
        onConfirm = { name, avatarId, isKids, pin, _, dropPicture ->
            vm.edit(profile, name, avatarId, isKids, pin, dropPicture)
            onClosed()
        },
        onDismiss = onClosed,
        takenNames = takenProfileNames(profiles, except = profile.id),
        // From the live list: a picture chosen in the editor applies at once.
        customPath = profiles.firstOrNull { it.id == profile.id }?.avatarPath.orEmpty(),
        onPickPicture = { file -> vm.setPicture(profile.id, file) },
        onClearPicture = { vm.clearPicture(profile.id) },
    )
}
