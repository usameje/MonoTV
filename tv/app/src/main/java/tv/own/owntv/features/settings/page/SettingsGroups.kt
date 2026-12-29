package tv.own.owntv.features.settings.page

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.core.settings.StartupMode
import tv.own.owntv.core.skip.SkipKind
import tv.own.owntv.features.autostart.AutoStartPolicy
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.features.settings.mono.MonoThemeBannerPreview
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.features.settings.tmdbLangName
import tv.own.owntv.features.shell.components.startupLabel
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.features.shell.mono.MonoTab
import tv.own.owntv.features.shell.mono.label
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.settings.MonoThemePreviews

// The rows of the menu's places, in the order of docs/design/settings-31.md.

@Composable
internal fun playlistCards(env: SettingsEnv): List<SettingsCard> {
    val sources by env.vm.sources.collectAsStateWithLifecycle()
    val shift by env.vm.epgOffsetMinutes.collectAsStateWithLifecycle()
    val guideCount by env.vm.guideCount.collectAsStateWithLifecycle()
    val playlists = SettingsRow(
        key = "playlists",
        icon = OwnTVIcon.PLAYLIST,
        title = stringResource(R.string.settings_playlists),
        help = stringResource(R.string.settings_help_playlists),
        value = pluralStringResource(R.plurals.more_playlist_count, sources.size, sources.size),
        words = stringResource(R.string.settings_search_keywords_playlists),
        okHint = R.string.settings_key_open,
        onClick = env.opens(SettingsSub.PLAYLISTS, "playlists"),
    )
    val guides = SettingsRow(
        key = "guides",
        icon = OwnTVIcon.EPG,
        title = stringResource(R.string.settings_epg_sources),
        help = stringResource(R.string.settings_help_epg_sources),
        value = pluralStringResource(R.plurals.settings_epg_feed_count, guideCount, guideCount),
        words = stringResource(R.string.settings_search_keywords_epg),
        okHint = R.string.settings_key_open,
        onClick = env.opens(SettingsSub.GUIDES, "guides"),
    )
    val offset = SettingsRow(
        key = "guide_time",
        icon = OwnTVIcon.CLOCK,
        title = stringResource(R.string.content_epg_time_offset),
        help = stringResource(R.string.settings_epg_offset_dialog_description),
        value = liveEpgShiftLabel(shift),
        words = stringResource(R.string.settings_search_keywords_epg_offset),
        onClick = env.opens(SettingsSheet.EPG_SHIFT, "guide_time"),
    )
    val categories = SettingsRow(
        key = "categories",
        icon = OwnTVIcon.EYE_OFF,
        title = stringResource(R.string.settings_page_categories),
        help = stringResource(R.string.settings_help_customize),
        value = stringResource(R.string.settings_line_categories),
        words = stringResource(R.string.settings_search_keywords_customize) + " " + stringResource(R.string.settings_customize),
        okHint = R.string.settings_key_open,
        onClick = env.opens(SettingsSub.CATEGORIES, "categories"),
    )
    return listOf(
        SettingsCard(null, listOfNotNull(playlistInUseRow(env), playlists)),
        SettingsCard(stringResource(R.string.settings_page_guide), listOf(guides, offset)),
        SettingsCard(null, listOf(categories)),
    )
}

@Composable
internal fun lookCards(env: SettingsEnv, uiZoomPercent: Int): List<SettingsCard> {
    val theme = LocalMonoThemeId.current
    val weather by env.vm.weatherEnabled.collectAsStateWithLifecycle()
    val city by env.vm.weatherLocation.collectAsStateWithLifecycle()
    return listOf(
        SettingsCard(
            null,
            listOf(
                SettingsRow(
                    key = "theme",
                    icon = OwnTVIcon.PALETTE,
                    title = stringResource(R.string.settings_mono_theme),
                    help = stringResource(R.string.settings_mono_theme_description),
                    value = stringResource(monoThemeLabelRes(theme)),
                    words = stringResource(R.string.settings_search_keywords_accent),
                    preview = { MonoThemeBannerPreview(MonoThemePreviews.of(theme), logoWidth = 96.dp, modifier = Modifier.fillMaxWidth()) },
                    onClick = env.opens(SettingsSheet.THEME, "theme"),
                ),
                SettingsRow(
                    key = "display_size",
                    icon = OwnTVIcon.TEXT_SIZE,
                    title = stringResource(R.string.settings_page_display_size),
                    help = stringResource(R.string.settings_page_display_size_help),
                    value = stringResource(R.string.common_percent, uiZoomPercent),
                    words = listOf(R.string.settings_ui_zoom, R.string.settings_search_keywords_zoom, R.string.settings_search_keywords_fonts)
                        .map { stringResource(it) }.joinToString(" "),
                    onClick = env.opens(SettingsSheet.ZOOM, "display_size"),
                ),
            ),
        ),
        SettingsCard(
            null,
            listOf(
                SettingsRow(
                    key = "weather",
                    icon = OwnTVIcon.WEATHER,
                    title = stringResource(R.string.settings_weather),
                    help = stringResource(R.string.settings_help_weather_manual),
                    value = if (weather && city.isNotBlank()) city else onOff(weather),
                    words = stringResource(R.string.settings_search_keywords_weather),
                    okHint = R.string.settings_key_open,
                    onClick = env.opens(SettingsSub.WEATHER, "weather"),
                ),
            ),
        ),
    )
}

@Composable
internal fun watchingCards(env: SettingsEnv): List<SettingsCard> = listOf(
    SettingsCard(stringResource(R.string.more_fav_movies_series), filmRows(env)),
    SettingsCard(stringResource(R.string.common_nav_live_tv), liveRows(env)),
    SettingsCard(stringResource(R.string.settings_vp_cat_languages), trackRows(env)),
    SettingsCard(stringResource(R.string.settings_reminders), reminderRows(env)),
)

@Composable
private fun filmRows(env: SettingsEnv): List<SettingsRow> {
    val next by env.vm.autoPlayNext.collectAsStateWithLifecycle()
    val skip by env.vm.skipChoices.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "next_episode",
            icon = OwnTVIcon.AUTOPLAY_NEXT,
            title = stringResource(R.string.settings_autoplay_next),
            help = stringResource(R.string.settings_autoplay_next_description),
            on = next,
            words = stringResource(R.string.settings_search_keywords_autoplay),
            onClick = { env.vm.setAutoPlayNext(!next) },
        ),
        SettingsRow(
            key = "skip",
            icon = OwnTVIcon.SKIP_NEXT,
            title = stringResource(R.string.settings_skip_group),
            help = stringResource(R.string.settings_page_skip_help),
            value = skipLabel(skip.modeOf(SkipKind.INTRO)),
            words = "TheIntroDB",
            onClick = env.opens(SettingsSheet.SKIP, "skip"),
        ),
    )
}

@Composable
private fun liveRows(env: SettingsEnv): List<SettingsRow> {
    val preview by env.vm.livePreviewEnabled.collectAsStateWithLifecycle()
    val sound by env.vm.livePreviewAudio.collectAsStateWithLifecycle()
    val timeshift by env.vm.timeshiftEnabled.collectAsStateWithLifecycle()
    val length by env.vm.timeshiftWindowMinutes.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "channel_preview",
            icon = OwnTVIcon.LIVE_TV,
            title = stringResource(R.string.settings_page_preview),
            help = stringResource(R.string.settings_help_live_preview),
            value = previewLabel(previewMode(preview, sound)),
            words = stringResource(R.string.settings_search_keywords_live_preview) + " " + stringResource(R.string.settings_search_keywords_sound),
            onClick = env.opens(SettingsSheet.PREVIEW, "channel_preview"),
        ),
        SettingsRow(
            key = "timeshift",
            icon = OwnTVIcon.REWIND,
            title = stringResource(R.string.settings_timeshift),
            help = stringResource(R.string.settings_timeshift_description),
            value = if (timeshift) stringResource(R.string.player_duration_minutes, length) else onOff(false),
            words = "timeshift",
            onClick = env.opens(SettingsSheet.TIMESHIFT, "timeshift"),
        ),
    )
}

@Composable
private fun trackRows(env: SettingsEnv): List<SettingsRow> {
    val audio by env.vm.preferredAudioLang.collectAsStateWithLifecycle()
    val subtitles by env.vm.preferredSubLang.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "audio_language",
            icon = OwnTVIcon.AUDIO,
            title = stringResource(R.string.settings_preferred_audio_language),
            help = stringResource(R.string.settings_preferred_audio_language_description),
            value = trackLanguageLabel(audio),
            onClick = env.opens(SettingsSheet.AUDIO_LANGUAGE, "audio_language"),
        ),
        SettingsRow(
            key = "subtitle_language",
            icon = OwnTVIcon.SUBTITLE,
            title = stringResource(R.string.settings_preferred_subtitle_language),
            help = stringResource(R.string.settings_help_sub_lang),
            value = trackLanguageLabel(subtitles),
            onClick = env.opens(SettingsSheet.SUBTITLE_LANGUAGE, "subtitle_language"),
        ),
        SettingsRow(
            key = "subtitle_style",
            icon = OwnTVIcon.TEXT_SIZE,
            title = stringResource(R.string.settings_subtitle_appearance),
            help = stringResource(R.string.settings_subtitle_appearance_description),
            words = stringResource(R.string.settings_search_keywords_subtitle_appearance),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.SUBTITLE_STYLE, "subtitle_style"),
        ),
    )
}

@Composable
private fun reminderRows(env: SettingsEnv): List<SettingsRow> {
    val mode by env.vm.reminderMode.collectAsStateWithLifecycle()
    val lead by env.vm.reminderLeadMinutes.collectAsStateWithLifecycle()
    val words = stringResource(R.string.settings_search_keywords_reminders)
    return listOf(
        SettingsRow(
            key = "reminders",
            icon = OwnTVIcon.BELL,
            title = stringResource(R.string.settings_page_reminder),
            help = stringResource(R.string.settings_reminders_description),
            value = reminderLabel(mode),
            words = words,
            onClick = env.opens(SettingsSheet.REMINDER, "reminders"),
        ),
        SettingsRow(
            key = "reminder_lead",
            icon = OwnTVIcon.CLOCK,
            title = stringResource(R.string.settings_reminder_lead),
            help = stringResource(R.string.settings_reminder_lead_description),
            value = reminderLeadText(lead),
            words = words,
            onClick = env.opens(SettingsSheet.REMINDER_LEAD, "reminder_lead"),
        ),
    )
}

@Composable
internal fun appCards(env: SettingsEnv): List<SettingsCard> = listOf(
    SettingsCard(stringResource(R.string.settings_language), languageRows(env)),
    SettingsCard(stringResource(R.string.settings_app_startup), startRows(env)),
    SettingsCard(null, partRows(env)),
    SettingsCard(stringResource(R.string.more_group_keep_safe), keepSafeRows(env)),
)

@Composable
private fun languageRows(env: SettingsEnv): List<SettingsRow> {
    val tag by env.languageVm.currentTag.collectAsStateWithLifecycle()
    val info by env.vm.metadataLanguage.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "language",
            icon = OwnTVIcon.LANGUAGE,
            title = stringResource(R.string.settings_page_app_language),
            help = stringResource(R.string.settings_page_app_language_help),
            value = languageLabel(tag),
            words = stringResource(R.string.settings_search_keywords_language),
            onClick = env.opens(SettingsSheet.LANGUAGE, "language"),
        ),
        SettingsRow(
            key = "info_language",
            icon = OwnTVIcon.MOVIES,
            title = stringResource(R.string.settings_page_info_language),
            help = stringResource(R.string.settings_metadata_language_description),
            value = tmdbLangName(info),
            words = stringResource(R.string.settings_metadata_language) + " TMDB",
            onClick = env.opens(SettingsSheet.INFO_LANGUAGE, "info_language"),
        ),
    )
}

@Composable
private fun startRows(env: SettingsEnv): List<SettingsRow> {
    val mode by env.vm.startupMode.collectAsStateWithLifecycle()
    val channel by env.vm.startupChannel.collectAsStateWithLifecycle()
    val auto = env.autoStart
    val words = stringResource(R.string.settings_search_keywords_auto_start)

    // On, but Android does not let the app open by itself yet: the row says what is missing.
    @Composable
    fun missing(on: Boolean) =
        if (AutoStartPolicy.needsOverlayNotice(on, auto.canStartFromBackground)) stringResource(R.string.settings_auto_start_needs_overlay) else null
    return listOfNotNull(
        SettingsRow(
            key = "startup",
            icon = OwnTVIcon.HOME,
            title = stringResource(R.string.settings_page_startup),
            help = stringResource(R.string.settings_help_startup),
            value = channel?.name?.takeIf { mode == StartupMode.SPECIFIC_CHANNEL } ?: startupLabel(mode),
            words = stringResource(R.string.settings_search_keywords_startup),
            onClick = env.opens(SettingsSheet.STARTUP, "startup"),
        ),
        SettingsRow(
            key = "start_on_boot",
            icon = OwnTVIcon.POWER,
            title = stringResource(R.string.settings_auto_start_boot),
            help = stringResource(R.string.settings_help_auto_start_boot),
            value = missing(auto.options.onBoot),
            on = auto.options.onBoot,
            words = words,
            onClick = auto::toggleBoot,
        ),
        SettingsRow(
            key = "start_on_wake",
            icon = OwnTVIcon.POWER,
            title = stringResource(R.string.settings_auto_start_wake),
            help = stringResource(R.string.settings_help_auto_start_wake),
            value = missing(auto.options.onWake),
            on = auto.options.onWake,
            words = words,
            onClick = auto::toggleWake,
        ).takeIf { auto.wakeOffered },
    )
}

@Composable
private fun partRows(env: SettingsEnv): List<SettingsRow> {
    val hidden by env.vm.navMenuHidden.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "tabs",
            icon = OwnTVIcon.GRID,
            title = stringResource(R.string.settings_page_tabs),
            help = stringResource(R.string.settings_page_tabs_help),
            value = partsLabel(VISIBLE_TABS.map { stringResource(it.labelRes) to (it.section !in hidden) }),
            words = stringResource(R.string.settings_navigation) + " " + stringResource(R.string.settings_nav_menu_items),
            onClick = env.opens(SettingsSheet.TABS, "tabs"),
        ),
        SettingsRow(
            key = "sports",
            icon = OwnTVIcon.SPORTS,
            title = stringResource(R.string.sports_title),
            help = stringResource(R.string.settings_page_sports_help),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.SPORTS, "sports"),
        ),
        SettingsRow(
            key = "open_subtitles",
            icon = OwnTVIcon.SUBTITLE,
            title = stringResource(R.string.settings_open_subtitles),
            help = stringResource(R.string.settings_open_subtitles_description),
            words = stringResource(R.string.player_subtitles),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.OPEN_SUBTITLES, "open_subtitles"),
        ),
    )
}

/** One switch in Visible tabs: its stored section key, its bar or Library label and its icon. */
internal data class VisibleTabToggle(
    val section: MainSection,
    val labelRes: Int,
    val icon: OwnTVIcon,
)

/** Top-bar tabs that can be hidden, in bar order. For you and Library always stay. */
internal val VISIBLE_TOP_BAR_TABS: List<VisibleTabToggle> = listOf(
    VisibleTabToggle(MainSection.LIVE_TV, MonoTab.LIVE.label, OwnTVIcon.LIVE_TV),
    VisibleTabToggle(MainSection.EPG, R.string.common_nav_guide, OwnTVIcon.EPG),
    VisibleTabToggle(MainSection.MOVIES, MonoTab.MOVIES.label, OwnTVIcon.MOVIES),
    VisibleTabToggle(MainSection.SERIES, MonoTab.SERIES.label, OwnTVIcon.SERIES),
    VisibleTabToggle(MainSection.SPORTS, MonoTab.SPORTS.label, OwnTVIcon.SPORTS),
)

/** Library pages that can be hidden, in Library menu order. */
internal val VISIBLE_LIBRARY_TABS: List<VisibleTabToggle> = listOf(
    VisibleTabToggle(MainSection.DOWNLOADS, R.string.common_nav_downloads, OwnTVIcon.DOWNLOADS),
    VisibleTabToggle(MainSection.FILES, R.string.files_title, OwnTVIcon.FOLDER),
)

/** Every switch offered in Visible tabs, top bar first and then Library. */
internal val VISIBLE_TABS: List<VisibleTabToggle> = VISIBLE_TOP_BAR_TABS + VISIBLE_LIBRARY_TABS

/** The sections offered by Visible tabs, in the same order. */
internal val MENU_SECTIONS: List<MainSection> = VISIBLE_TABS.map { it.section }

/** Adds or removes [section]'s key without disturbing unknown or unoffered keys in [stored]. */
internal fun toggleHiddenNavSection(stored: Set<String>, section: MainSection, hidden: Boolean): Set<String> =
    if (hidden) stored + section.name else stored - section.name
