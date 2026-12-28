package tv.own.owntv.features.settings.page

import android.text.format.DateUtils
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.BuildConfig
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits

// What the page shows while the settings PIN has not been entered, and the rows that came from the old More page.

/** The pages that need no PIN. */
internal val OPEN_SUBS = setOf(SettingsSub.ERROR_LOG, SettingsSub.ABOUT)

/** A place while Settings is locked: the way to the PIN, and the few rows that never asked for it. */
@Composable
internal fun lockedCards(env: SettingsEnv, place: SettingsPlace): List<SettingsCard> {
    val open = when (place) {
        SettingsPlace.PROFILE -> listOfNotNull(avatarRow(env), aboutRow(env))
        SettingsPlace.PLAYLISTS -> listOfNotNull(playlistInUseRow(env))
        SettingsPlace.FIX -> listOf(errorLogRow(env))
        else -> emptyList()
    }
    return listOfNotNull(SettingsCard(null, listOf(unlockRow(env))), open.takeIf { it.isNotEmpty() }?.let { SettingsCard(null, it) })
}

@Composable
private fun unlockRow(env: SettingsEnv) = SettingsRow(
    key = "unlock",
    icon = OwnTVIcon.LOCK,
    title = stringResource(R.string.settings_customize_enter_pin),
    help = stringResource(R.string.settings_help_settings_lock),
    value = stringResource(R.string.settings_lock),
    okHint = R.string.settings_key_open,
    onClick = env.gate.ask,
)

/** Without the PIN the profile's own editor stays shut, and its picture is still the viewer's to choose. */
@Composable
private fun avatarRow(env: SettingsEnv): SettingsRow? {
    val who = env.who ?: return null
    return SettingsRow(
        key = "avatar",
        icon = OwnTVIcon.PERSON,
        title = stringResource(R.string.content_avatar_picker_title),
        help = stringResource(R.string.setup_avatar_line),
        okHint = R.string.settings_key_open,
        onClick = who.onPickAvatar,
    )
}

/** The playlist on show, everywhere in the app. */
@Composable
internal fun playlistInUseRow(env: SettingsEnv): SettingsRow? {
    val playlist = env.who?.playlist ?: return null
    return SettingsRow(
        key = "playlist_in_use",
        icon = OwnTVIcon.LAYERS,
        title = stringResource(R.string.content_playlist_picker_title),
        help = stringResource(R.string.content_playlist_picker_subtitle),
        value = playlist.label,
        onClick = playlist.onOpen,
    )
}

@Composable
internal fun aboutRow(env: SettingsEnv) = SettingsRow(
    key = "about",
    icon = OwnTVIcon.INFO,
    title = stringResource(R.string.settings_about),
    help = stringResource(R.string.more_about_description),
    value = stringResource(R.string.settings_about_version, BuildConfig.VERSION_NAME).westernDigits(),
    words = stringResource(R.string.settings_check_updates),
    okHint = R.string.settings_key_open,
    onClick = env.opens(SettingsSub.ABOUT, "about"),
)

@Composable
internal fun errorLogRow(env: SettingsEnv) = SettingsRow(
    key = "error_log",
    icon = OwnTVIcon.WARNING,
    title = stringResource(R.string.settings_playback_error_log),
    help = stringResource(R.string.settings_page_error_log_help),
    okHint = R.string.settings_key_open,
    onClick = env.opens(SettingsSub.ERROR_LOG, "error_log"),
)

/** A copy of everything, and sharing it with another device at home. */
@Composable
internal fun keepSafeRows(env: SettingsEnv): List<SettingsRow> {
    val backup by env.counts.lastBackup.collectAsStateWithLifecycle()
    val sync by env.counts.sync.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "backup",
            icon = OwnTVIcon.DOWNLOADS,
            title = stringResource(R.string.settings_backup_title),
            help = stringResource(R.string.more_backup_now_body),
            value = backup?.at?.let { relativeShort(it).westernDigits() } ?: stringResource(R.string.common_never),
            words = stringResource(R.string.more_pane_last_backup),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.BACKUP, "backup"),
        ),
        SettingsRow(
            key = "local_sync",
            icon = OwnTVIcon.PHONE,
            title = stringResource(R.string.local_sync_title),
            help = stringResource(R.string.more_sync_description),
            value = onOff(sync.listening),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.LOCAL_SYNC, "local_sync"),
        ),
    )
}

/** Only in builds made for trying things out; its texts are for the developer and stay in English. */
@Composable
internal fun developerRow(env: SettingsEnv): SettingsRow? {
    if (!BuildConfig.DEV_TOOLS && !BuildConfig.DEBUG) return null
    return SettingsRow(
        key = "developer",
        icon = OwnTVIcon.CODE,
        title = "Developer",
        help = "DEV",
        okHint = R.string.settings_key_open,
        onClick = env.opens(SettingsSub.DEVELOPER, "developer"),
    )
}

private fun relativeShort(at: Long): String =
    DateUtils.getRelativeTimeSpanString(at, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS).toString()
