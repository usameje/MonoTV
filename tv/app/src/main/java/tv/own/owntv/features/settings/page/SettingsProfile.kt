package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ProfileEntity
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.profiles.ProfileEditorDialog
import tv.own.owntv.features.profiles.ProfileGateSessionViewModel
import tv.own.owntv.features.profiles.ProtectedProfilePinDialog
import tv.own.owntv.features.settings.ConfirmDialog
import tv.own.owntv.features.settings.lock.SettingsLockDialogHost
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.longPressMenuGuard

/** What is open over the profile rows. */
@Stable
internal class ProfileSheets {
    var editing by mutableStateOf<ProfileEntity?>(null)
    var creating by mutableStateOf(false)
    var deleting by mutableStateOf<ProfileEntity?>(null)

    /** A protected profile asks one of its PINs first: the profile, and what opens once it is right. */
    var pinFirst by mutableStateOf<Pair<ProfileEntity, () -> Unit>?>(null)
    val open: Boolean get() = editing != null || creating || deleting != null || pinFirst != null
}

@Composable
internal fun profileCards(env: SettingsEnv): List<SettingsCard> = listOfNotNull(
    SettingsCard(stringResource(R.string.profiles_title), profileRows(env)),
    keepsRows(env)?.let { SettingsCard(stringResource(R.string.settings_page_profile_in_use), it) },
    SettingsCard(stringResource(R.string.settings_lock), lockRows(env)),
    SettingsCard(null, listOf(aboutRow(env))),
)

/** The profiles, then a new one. OK edits; a held OK deletes while more than one is left. */
@Composable
private fun profileRows(env: SettingsEnv): List<SettingsRow> {
    val vm = env.profilesVm
    val sheets = env.profiles
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val active by vm.activeProfileId.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val guarded: (ProfileEntity, () -> Unit) -> Unit = { profile, open ->
        scope.launch { if (vm.changeNeedsPin(profile, active)) sheets.pinFirst = profile to open else open() }
    }
    val help = stringResource(R.string.settings_help_profiles)
    val words = stringResource(R.string.settings_search_keywords_profiles)
    val separator = stringResource(R.string.content_epg_bits_separator)
    val rows = profiles.map { profile ->
        SettingsRow(
            key = "profile_${profile.id}",
            icon = OwnTVIcon.PERSON,
            title = profile.name,
            help = help,
            value = profileLine(profile, inUse = profile.id == active).joinToString(separator),
            words = words,
            okHint = R.string.common_edit,
            holdHint = R.string.common_delete.takeIf { profiles.size > 1 },
            onHold = if (profiles.size > 1) ({ guarded(profile) { sheets.deleting = profile } }) else null,
            onClick = { guarded(profile) { sheets.editing = profile } },
        )
    }
    return rows + SettingsRow(
        key = "profile_add",
        icon = OwnTVIcon.ADD,
        title = stringResource(R.string.settings_profile_add),
        help = help,
        value = stringResource(R.string.settings_profile_add_line),
        words = words,
        okHint = R.string.settings_key_open,
        onClick = { sheets.creating = true },
    )
}

@Composable
private fun profileLine(profile: ProfileEntity, inUse: Boolean): List<String> = listOfNotNull(
    if (inUse) stringResource(R.string.settings_profile_in_use) else null,
    if (profile.isKids) stringResource(R.string.settings_profile_kids) else null,
    stringResource(if (profile.pinHash != null) R.string.settings_profile_pin_lock else R.string.settings_profile_no_lock),
)

/** What the profile in use keeps and may do. */
@Composable
private fun keepsRows(env: SettingsEnv): List<SettingsRow>? {
    val vm = env.profilesVm
    val profile by vm.activeProfileId.collectAsStateWithLifecycle()
    if (profile < 0) return null
    val downloads by remember(profile) { vm.downloadsAllowed(profile) }.collectAsStateWithLifecycle(true)
    return listOf(
        SettingsRow(
            key = "profile_history",
            icon = OwnTVIcon.HISTORY,
            title = stringResource(R.string.profiles_save_history),
            help = stringResource(R.string.profiles_save_history_description),
            value = partsLabel(historySwitches(env, profile).map { it.label to it.on }),
            onClick = env.opens(SettingsSheet.HISTORY, "profile_history"),
        ),
        SettingsRow(
            key = "profile_downloads",
            icon = OwnTVIcon.DOWNLOADS,
            title = stringResource(R.string.profiles_allow_downloads),
            help = stringResource(R.string.profiles_allow_downloads_description),
            on = downloads,
            onClick = { vm.setDownloadsAllowed(profile, !downloads) },
        ),
    )
}

/** Whether the profile's history keeps live TV, films and series. */
@Composable
internal fun historySwitches(env: SettingsEnv, profile: Long): List<SettingsSwitch> {
    val vm = env.profilesVm
    return listOf(
        MediaType.LIVE to R.string.settings_history_live,
        MediaType.MOVIE to R.string.settings_history_movies,
        MediaType.SERIES to R.string.settings_history_series,
    ).map { (type, label) ->
        val on by remember(profile, type) { vm.historyEnabled(profile, type) }.collectAsStateWithLifecycle(true)
        SettingsSwitch(stringResource(label), on) { vm.setHistoryEnabled(profile, type, !on) }
    }
}

@Composable
private fun lockRows(env: SettingsEnv): List<SettingsRow> {
    val lock by env.lockVm.lock.collectAsStateWithLifecycle()
    val words = stringResource(R.string.settings_search_keywords_settings_lock)
    return listOfNotNull(
        SettingsRow(
            key = "settings_lock",
            icon = OwnTVIcon.LOCK,
            title = stringResource(R.string.settings_lock),
            help = stringResource(R.string.settings_help_settings_lock),
            value = onOff(lock.on),
            words = words,
            onClick = { env.lock.start(lock.on) },
        ),
        SettingsRow(
            key = "settings_lock_menus",
            icon = OwnTVIcon.LOCK,
            title = stringResource(R.string.settings_lock_menus),
            help = stringResource(R.string.settings_help_settings_lock_menus),
            on = lock.lockMenus,
            words = words,
            onClick = { env.lockVm.setLockMenus(!lock.lockMenus) },
        ).takeIf { lock.on },
    )
}

/** The windows of the profile rows and of the lock. Each one gives the focus back to its row. */
@Composable
internal fun ProfileSheetsHost(env: SettingsEnv) {
    SettingsLockDialogHost(env.lock, env.lockVm)
    ReturnWhenClosed(env.state, env.lock.open)
    val sheets = env.profiles
    ReturnWhenClosed(env.state, sheets.open)
    ProfileEditors(env)
    sheets.pinFirst?.let { (profile, open) ->
        ProtectedProfilePinDialog(
            profileName = profile.name,
            body = stringResource(R.string.profiles_protected_edit),
            verify = { pin -> env.profilesVm.verifyProtected(profile, pin) },
            onUnlocked = { sheets.pinFirst = null; open() },
            onDismiss = { sheets.pinFirst = null },
        )
    }
    sheets.deleting?.let { profile ->
        val gateSession: ProfileGateSessionViewModel = koinViewModel()
        val active by env.profilesVm.activeProfileId.collectAsStateWithLifecycle()
        ConfirmDialog(
            title = stringResource(R.string.profiles_delete_title, profile.name),
            message = stringResource(R.string.profiles_delete_message),
            onConfirm = {
                // Only deleting the profile in use changes who this session let in.
                gateSession.invalidateIfDeletingActiveProfile(profile.id, active)
                env.profilesVm.delete(profile)
                sheets.deleting = null
            },
            onDismiss = { sheets.deleting = null },
            // Opened by a held OK, whose repeats would press Cancel at once.
            modifier = Modifier.longPressMenuGuard(),
        )
    }
}

@Composable
private fun ProfileEditors(env: SettingsEnv) {
    val vm = env.profilesVm
    val sheets = env.profiles
    val profiles by vm.profiles.collectAsStateWithLifecycle()
    val defaultName = stringResource(R.string.profiles_default_name)
    // Names stay unique: a backup finds its profile by name.
    fun taken(except: Long?) = profiles.filter { it.id != except }.map { it.name.trim().lowercase() }.toSet()
    if (sheets.creating) {
        ProfileEditorDialog(
            initial = null,
            onConfirm = { name, avatarId, isKids, pin, picture ->
                vm.create(name, avatarId, isKids, pin, defaultName, picture)
                sheets.creating = false
            },
            onDismiss = { sheets.creating = false },
            takenNames = taken(null),
        )
    }
    sheets.editing?.let { profile ->
        ProfileEditorDialog(
            initial = profile,
            onConfirm = { name, avatarId, isKids, pin, _ ->
                vm.edit(profile, name, avatarId, isKids, pin)
                sheets.editing = null
            },
            onDismiss = { sheets.editing = null },
            takenNames = taken(profile.id),
            // From the live list: a picture chosen in the editor applies at once.
            customPath = profiles.firstOrNull { it.id == profile.id }?.avatarPath.orEmpty(),
            onPickPicture = { file -> vm.setPicture(profile.id, file) },
            onClearPicture = { vm.clearPicture(profile.id) },
        )
    }
}

@Composable
private fun ReturnWhenClosed(state: SettingsPageState, open: Boolean) {
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open) wasOpen = true
        else if (wasOpen) { wasOpen = false; state.close() }
    }
}
