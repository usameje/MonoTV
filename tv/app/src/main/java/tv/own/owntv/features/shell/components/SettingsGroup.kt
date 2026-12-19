package tv.own.owntv.features.shell.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.theme.ThemeMode
import tv.own.owntv.features.autostart.AutoStart
import tv.own.owntv.features.pip.PictureInPicture
import tv.own.owntv.features.settings.PROFILE_WATCHING_ROW_COUNT
import tv.own.owntv.features.settings.RECORDING_SEARCH_ROWS
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.VideoGroup
import tv.own.owntv.features.settings.lock.SettingsPinViewModel
import tv.own.owntv.features.settings.profileCount

/**
 * The twelve Settings groups, in the order of More › Settings' cards — a card's index is the
 * group it opens. [video] marks the five groups whose rows are the Video player's.
 */
internal enum class SettingsGroup(val titleRes: Int, val video: VideoGroup? = null) {
    QUICK(R.string.settings_group_quick),
    PROFILE(R.string.settings_group_profile),
    SOURCES(R.string.settings_group_sources),
    APPEARANCE(R.string.settings_group_appearance),
    LAYOUT(R.string.settings_group_layout),
    CONTENT(R.string.settings_group_content_metadata),
    PLAYER(R.string.settings_vp_cat_player, VideoGroup.PLAYER),
    PICTURE(R.string.settings_vp_cat_picture, VideoGroup.PICTURE),
    SOUND(R.string.settings_group_sound_subtitles, VideoGroup.SOUND),
    LIVE(R.string.settings_live_tv, VideoGroup.LIVE),
    WATCHING(R.string.settings_group_watching_recording, VideoGroup.WATCHING),
    APP(R.string.settings_group_app),
    ;

    companion object {
        /** The group a Video player row lives in; Diagnostics sits at the end of App. */
        fun of(group: VideoGroup): SettingsGroup = entries.firstOrNull { it.video == group } ?: APP
    }
}

/** Live visibility flags determining how many rows each [SettingsGroup] displays right now. */
internal data class SettingsGroupCountInputs(
    val quickPinnedCount: Int,
    val profileCount: Int,
    val hasPlaylists: Boolean,
    val showAmbientGlow: Boolean,
    val wakeOffered: Boolean,
    val settingsLockOn: Boolean,
    val tunnelingSupported: Boolean,
    val livePreview: Boolean,
    val timeshift: Boolean,
    val multiview: Boolean,
    val pipSupported: Boolean,
)

/** Unconditional root-row counts owned by `SettingsScreen.kt` (guarded by `MonoSettingsUiTest`). */
internal object SettingsRootRowCounts {
    const val SOURCES_BASE = 7
    const val APPEARANCE_BASE = 11
    const val LAYOUT = 10
    const val CONTENT = 7
    const val APP_BASE = 11
}

/**
 * Exact visible row counts for the 12 sections of `VideoPlayerSettingsScreen.kt`, indexed by
 * `SECTION_*` constant.
 */
internal fun computeVideoSectionCounts(
    hasPlaylists: Boolean,
    tunnelingSupported: Boolean,
    livePreview: Boolean,
    timeshift: Boolean,
    multiview: Boolean,
    pipSupported: Boolean,
): List<Int> = listOf(
    5 + (if (hasPlaylists) 2 else 0),
    6 + (if (tunnelingSupported) 1 else 0),
    4,
    3,
    4 + (if (livePreview) 2 else 0) + (if (timeshift) 2 else 0),
    3 + (if (hasPlaylists) 3 else 0),
    2,
    2 + (if (multiview) 1 else 0) + (if (pipSupported) 1 else 0),
    10,
    3,
    2,
    2,
)

/** Sums visible rows across all sections belonging to [group]. */
internal fun computeVideoGroupCount(group: VideoGroup, sectionCounts: List<Int>): Int =
    group.parts.sumOf { (_, sections) -> sections.sumOf { sectionCounts[it] } }

/** Single source of truth for visible item counts on both More launcher cards and Settings rail. */
internal fun computeSettingsGroupCounts(inputs: SettingsGroupCountInputs): Map<SettingsGroup, Int> {
    val videoCounts = computeVideoSectionCounts(
        hasPlaylists = inputs.hasPlaylists,
        tunnelingSupported = inputs.tunnelingSupported,
        livePreview = inputs.livePreview,
        timeshift = inputs.timeshift,
        multiview = inputs.multiview,
        pipSupported = inputs.pipSupported,
    )
    val diagnostics = computeVideoGroupCount(VideoGroup.DIAGNOSTICS, videoCounts)
    val watchingExtra = RECORDING_SEARCH_ROWS.size + PROFILE_WATCHING_ROW_COUNT
    return mapOf(
        SettingsGroup.QUICK to inputs.quickPinnedCount,
        SettingsGroup.PROFILE to inputs.profileCount,
        SettingsGroup.SOURCES to SettingsRootRowCounts.SOURCES_BASE + (if (inputs.hasPlaylists) 1 else 0),
        SettingsGroup.APPEARANCE to SettingsRootRowCounts.APPEARANCE_BASE + (if (inputs.showAmbientGlow) 1 else 0),
        SettingsGroup.LAYOUT to SettingsRootRowCounts.LAYOUT,
        SettingsGroup.CONTENT to SettingsRootRowCounts.CONTENT,
        SettingsGroup.PLAYER to computeVideoGroupCount(VideoGroup.PLAYER, videoCounts),
        SettingsGroup.PICTURE to computeVideoGroupCount(VideoGroup.PICTURE, videoCounts),
        SettingsGroup.SOUND to computeVideoGroupCount(VideoGroup.SOUND, videoCounts),
        SettingsGroup.LIVE to computeVideoGroupCount(VideoGroup.LIVE, videoCounts),
        SettingsGroup.WATCHING to computeVideoGroupCount(VideoGroup.WATCHING, videoCounts) + watchingExtra,
        SettingsGroup.APP to SettingsRootRowCounts.APP_BASE +
            (if (inputs.wakeOffered) 1 else 0) +
            (if (inputs.settingsLockOn) 1 else 0) +
            diagnostics,
    )
}

/** Collects live settings state to supply accurate row counts to `More › Settings` category cards. */
@Composable
internal fun rememberSettingsGroupCounts(
    settingsVm: SettingsViewModel,
    pinVm: SettingsPinViewModel,
): Map<SettingsGroup, Int> {
    val pinned by settingsVm.quickPinnedKeys.collectAsStateWithLifecycle()
    val profiles = profileCount()
    val sources by settingsVm.sources.collectAsStateWithLifecycle()
    val themeMode by settingsVm.themeMode.collectAsStateWithLifecycle()
    val glassConfig by settingsVm.glassConfig.collectAsStateWithLifecycle()
    val pinLock by pinVm.lock.collectAsStateWithLifecycle()
    val livePreview by settingsVm.livePreviewEnabled.collectAsStateWithLifecycle()
    val timeshift by settingsVm.timeshiftEnabled.collectAsStateWithLifecycle()
    val multiview by settingsVm.multiviewEnabled.collectAsStateWithLifecycle()
    val context = LocalContext.current
    return computeSettingsGroupCounts(
        SettingsGroupCountInputs(
            quickPinnedCount = pinned.size,
            profileCount = profiles,
            hasPlaylists = sources.isNotEmpty(),
            showAmbientGlow = themeMode == ThemeMode.DARK && !glassConfig.enabled,
            wakeOffered = AutoStart.isTelevision(context),
            settingsLockOn = pinLock.on,
            tunnelingSupported = settingsVm.tunnelingSupported,
            livePreview = livePreview,
            timeshift = timeshift,
            multiview = multiview,
            pipSupported = PictureInPicture.supported(),
        ),
    )
}
