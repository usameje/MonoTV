package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.profiles.ProfilesViewModel
import tv.own.owntv.features.settings.LanguageSettingsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.lock.SettingsGate
import tv.own.owntv.features.settings.lock.SettingsLockState
import tv.own.owntv.features.settings.lock.SettingsPinViewModel
import tv.own.owntv.features.settings.lock.rememberSettingsLockState
import tv.own.owntv.features.shell.components.AutoStartSettingsState
import tv.own.owntv.features.shell.components.rememberAutoStartSettingsState

/** What the rows of Settings read and change. */
@Stable
internal class SettingsEnv(
    val state: SettingsPageState,
    val vm: SettingsViewModel,
    val profilesVm: ProfilesViewModel,
    val languageVm: LanguageSettingsViewModel,
    val lockVm: SettingsPinViewModel,
    val lock: SettingsLockState,
    val autoStart: AutoStartSettingsState,
    val profiles: ProfileSheets,
    val services: ServiceCheckViewModel,
    /** Library's downloads, where space can be made. */
    val openDownloads: () -> Unit,
    /** The last backup and what is being shared. */
    val counts: MoreCountsViewModel,
    val who: SettingsWho?,
    val gate: SettingsGate,
) {
    /** The row [key] opens [sheet]. */
    fun opens(sheet: SettingsSheet, key: String): () -> Unit = { state.open(sheet, key) }

    /** The row [key] opens the page [sub]. */
    fun opens(sub: SettingsSub, key: String): () -> Unit = { state.open(sub, key) }
}

@Composable
internal fun rememberSettingsEnv(state: SettingsPageState, who: SettingsWho?, gate: SettingsGate, openDownloads: () -> Unit): SettingsEnv {
    val vm: SettingsViewModel = koinViewModel()
    val profilesVm: ProfilesViewModel = koinViewModel()
    val languageVm: LanguageSettingsViewModel = koinViewModel()
    val lockVm: SettingsPinViewModel = koinViewModel()
    val services: ServiceCheckViewModel = koinViewModel()
    val counts: MoreCountsViewModel = koinViewModel()
    val downloads by rememberUpdatedState(openDownloads)
    val sheets = remember { ProfileSheets() }
    val lock = rememberSettingsLockState()
    val autoStart = rememberAutoStartSettingsState()
    return remember(state, vm, profilesVm, languageVm, lockVm, lock, autoStart, services, counts, who, gate) {
        SettingsEnv(state, vm, profilesVm, languageVm, lockVm, lock, autoStart, sheets, services, { downloads() }, counts, who, gate)
    }
}

/** The rows of one place, for its page and for the search. */
@Composable
internal fun settingsCards(env: SettingsEnv, place: SettingsPlace, uiZoomPercent: Int): List<SettingsCard> = when (place) {
    SettingsPlace.SEARCH -> emptyList()
    SettingsPlace.PROFILE -> profileCards(env)
    SettingsPlace.PLAYLISTS -> playlistCards(env)
    SettingsPlace.LOOK -> lookCards(env, uiZoomPercent)
    SettingsPlace.WATCHING -> watchingCards(env)
    SettingsPlace.APP -> appCards(env)
    SettingsPlace.FIX -> fixCards(env)
    SettingsPlace.ABOUT -> aboutCards(env)
}
