package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.brand.AppRestarter
import tv.own.owntv.core.i18n.SupportedLocales
import tv.own.owntv.core.player.AudioOutputWatch
import tv.own.owntv.core.player.EnginePreference
import tv.own.owntv.core.player.FfmpegAudioSetting
import tv.own.owntv.core.player.SurroundMode
import tv.own.owntv.core.reminder.ReminderSchedule
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.StartupMode
import tv.own.owntv.core.timeshift.TimeshiftRules
import tv.own.owntv.core.theme.UiZoom
import tv.own.owntv.core.skip.SkipKind
import tv.own.owntv.core.skip.SkipMode
import tv.own.owntv.core.ui.findActivity
import tv.own.owntv.features.live.liveEpgShiftLabel
import tv.own.owntv.features.live.reminderLeadText
import tv.own.owntv.features.settings.TMDB_LANGUAGE_CODES
import tv.own.owntv.features.settings.engineLabel
import tv.own.owntv.features.settings.mono.MonoThemeIconPreview
import tv.own.owntv.features.settings.mono.monoThemeLabelRes
import tv.own.owntv.features.settings.tmdbLangName
import tv.own.owntv.features.settings.videoQualityLabel
import tv.own.owntv.features.shell.components.AutoFrameRateWarningDialog
import tv.own.owntv.features.shell.components.StartupChannelPickerHost
import tv.own.owntv.features.shell.components.startupLabel
import tv.own.owntv.features.shell.components.surroundModeLabel
import tv.own.owntv.features.shell.mono.LocalMonoThemeId
import tv.own.owntv.features.shell.mono.MONO_TV_DEFAULT_ZOOM
import tv.own.owntv.features.shell.mono.MONO_TV_LOW_RAM_ZOOM
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoConfirmDialog
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.settings.MonoThemePreviews
import java.util.Locale

private const val EPG_SHIFT_STEP = 30
private const val AUDIO_DELAY_STEP = 25
private const val AUDIO_DELAY_LIMIT = 5000

/** The panel, list or question that is open over the page. */
@Composable
internal fun SettingsSheetHost(env: SettingsEnv, uiZoomPercent: Int, onSetZoom: (Int) -> Unit) {
    val close = env.state::close
    when (env.state.sheet ?: return) {
        SettingsSheet.HISTORY -> HistorySheet(env)
        SettingsSheet.EPG_SHIFT -> EpgShiftSheet(env)
        SettingsSheet.THEME -> ThemeSheet(env)
        SettingsSheet.ZOOM -> ZoomSheet(uiZoomPercent, onSetZoom, close)
        SettingsSheet.SKIP -> SkipSheet(env)
        SettingsSheet.PREVIEW -> PreviewSheet(env)
        SettingsSheet.TIMESHIFT -> TimeshiftSheet(env)
        SettingsSheet.AUDIO_LANGUAGE -> AudioLanguageSheet(env)
        SettingsSheet.SUBTITLE_LANGUAGE -> SubtitleLanguageSheet(env)
        SettingsSheet.REMINDER -> ReminderSheet(env)
        SettingsSheet.REMINDER_LEAD -> ReminderLeadSheet(env)
        SettingsSheet.LANGUAGE -> LanguageSheet(env)
        SettingsSheet.INFO_LANGUAGE -> InfoLanguageSheet(env)
        SettingsSheet.STARTUP -> StartupSheet(env)
        SettingsSheet.STARTUP_CHANNEL -> {
            val channel by env.vm.startupChannel.collectAsStateWithLifecycle()
            StartupChannelPickerHost(env.vm, channel, close)
        }
        SettingsSheet.TABS -> TabsSheet(env)
        SettingsSheet.FRAME_RATE_WARNING -> AutoFrameRateWarningDialog(onEnable = { env.vm.setFrameRateMatching(true); close() }, onDismiss = close)
        SettingsSheet.QUALITY -> QualitySheet(env)
        SettingsSheet.SURROUND -> SurroundSheet(env)
        SettingsSheet.OUTPUT_DELAY -> OutputDelaySheet(env)
        SettingsSheet.EXTERNAL_PLAYER -> SettingsSwitches(
            OwnTVIcon.EXTERNAL, stringResource(R.string.settings_external_player), stringResource(R.string.settings_external_player_description),
            externalPlayerSwitches(env), close,
        )
        SettingsSheet.CLEAR_CHOICES -> ClearChoicesSheet(env)
        SettingsSheet.LIVE_ENGINE -> EngineSheet(env, live = true)
        SettingsSheet.FILM_ENGINE -> EngineSheet(env, live = false)
        SettingsSheet.LIVE_ENGINE_PLAYLIST -> PlaylistEngineSheet(env, live = true)
        SettingsSheet.FILM_ENGINE_PLAYLIST -> PlaylistEngineSheet(env, live = false)
        SettingsSheet.FFMPEG -> FfmpegSheet(close)
    }
}

@Composable
private fun HistorySheet(env: SettingsEnv) {
    val profile by env.profilesVm.activeProfileId.collectAsStateWithLifecycle()
    SettingsSwitches(
        OwnTVIcon.HISTORY, stringResource(R.string.profiles_save_history), stringResource(R.string.profiles_save_history_description),
        historySwitches(env, profile), env.state::close,
    )
}

@Composable
private fun EpgShiftSheet(env: SettingsEnv) {
    val shift by env.vm.epgOffsetMinutes.collectAsStateWithLifecycle()
    SettingsStepper(
        icon = OwnTVIcon.CLOCK,
        title = stringResource(R.string.content_epg_time_offset),
        line = stringResource(R.string.settings_line_epg_offset),
        label = stringResource(R.string.settings_page_shift),
        value = liveEpgShiftLabel(shift),
        onStep = { env.vm.adjustEpgOffset(it * EPG_SHIFT_STEP) },
        onReset = { env.vm.setEpgOffsetMinutes(0) },
        onClose = env.state::close,
    )
}

@Composable
private fun ThemeSheet(env: SettingsEnv) = SettingsChoices(
    icon = OwnTVIcon.PALETTE,
    title = stringResource(R.string.settings_mono_theme),
    line = stringResource(R.string.settings_mono_theme_description),
    choices = MonoThemePreviews.all.map { SettingsChoice(it.id, stringResource(monoThemeLabelRes(it.id))) },
    chosen = LocalMonoThemeId.current,
    onChoose = { env.vm.setMonoTheme(it.slug) },
    onClose = env.state::close,
    leading = { id, _, _ -> MonoThemeIconPreview(MonoThemePreviews.of(id), size = 30.dp) },
)

/** Below [MONO_TV_LOW_RAM_ZOOM] a TV with little memory can run out of it, so the first step there asks. */
@Composable
private fun ZoomSheet(current: Int, onSet: (Int) -> Unit, onClose: () -> Unit) {
    var accepted by remember { mutableStateOf(current < MONO_TV_LOW_RAM_ZOOM) }
    var asking by remember { mutableStateOf<Int?>(null) }
    SettingsStepper(
        icon = OwnTVIcon.TEXT_SIZE,
        title = stringResource(R.string.settings_page_display_size),
        line = stringResource(R.string.settings_ui_zoom_range, UiZoom.MIN, UiZoom.MAX),
        label = stringResource(R.string.settings_page_size),
        value = stringResource(R.string.common_percent, current),
        onStep = { direction ->
            val next = UiZoom.clamp(current + direction * UiZoom.STEP)
            if (direction < 0 && next < MONO_TV_LOW_RAM_ZOOM && !accepted) asking = next else onSet(next)
        },
        onReset = { onSet(MONO_TV_DEFAULT_ZOOM) },
        onClose = onClose,
    )
    asking?.let { target ->
        MonoConfirmDialog(
            icon = OwnTVIcon.WARNING,
            title = stringResource(R.string.settings_low_zoom_warning_title),
            body = stringResource(R.string.settings_low_zoom_warning, MONO_TV_LOW_RAM_ZOOM, MONO_TV_LOW_RAM_ZOOM),
            confirmLabel = stringResource(R.string.settings_low_zoom_accept),
            onConfirm = { accepted = true; asking = null; onSet(target) },
            onCancel = { asking = null },
            focusCancel = true,
        )
    }
}

@Composable
private fun SkipSheet(env: SettingsEnv) {
    val skip by env.vm.skipChoices.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.SKIP_NEXT,
        title = stringResource(R.string.settings_skip_group),
        line = stringResource(R.string.settings_page_skip_help),
        choices = SkipMode.entries.map { SettingsChoice(it, skipLabel(it)) },
        chosen = skip.modeOf(SkipKind.INTRO),
        onChoose = { mode -> SkipKind.entries.forEach { env.vm.setSkipMode(it, mode) } },
        onClose = env.state::close,
    )
}

@Composable
private fun PreviewSheet(env: SettingsEnv) {
    val on by env.vm.livePreviewEnabled.collectAsStateWithLifecycle()
    val sound by env.vm.livePreviewAudio.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.LIVE_TV,
        title = stringResource(R.string.settings_page_preview),
        line = stringResource(R.string.settings_live_preview_description),
        choices = PreviewMode.entries.map { SettingsChoice(it, previewLabel(it)) },
        chosen = previewMode(on, sound),
        onChoose = { mode ->
            env.vm.setLivePreviewEnabled(mode != PreviewMode.OFF)
            env.vm.setLivePreviewAudio(mode == PreviewMode.SOUND)
        },
        onClose = env.state::close,
    )
}

@Composable
private fun TimeshiftSheet(env: SettingsEnv) {
    val on by env.vm.timeshiftEnabled.collectAsStateWithLifecycle()
    val length by env.vm.timeshiftWindowMinutes.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.REWIND,
        title = stringResource(R.string.settings_timeshift),
        line = stringResource(R.string.settings_help_timeshift_window),
        choices = listOf(SettingsChoice(0, onOff(false))) +
            TimeshiftRules.WINDOW_CHOICES_MINUTES.map { SettingsChoice(it, stringResource(R.string.player_duration_minutes, it)) },
        chosen = if (on) length else 0,
        onChoose = { minutes ->
            if (minutes > 0) env.vm.setTimeshiftWindowMinutes(minutes)
            env.vm.setTimeshiftEnabled(minutes > 0)
        },
        onClose = env.state::close,
    )
}

@Composable
private fun AudioLanguageSheet(env: SettingsEnv) {
    val chosen by env.vm.preferredAudioLang.collectAsStateWithLifecycle()
    SettingsLongList(
        OwnTVIcon.AUDIO, stringResource(R.string.settings_preferred_audio_language),
        stringResource(R.string.settings_preferred_audio_language_description),
        trackLanguageChoices(withOriginal = true), chosen, env.vm::setPreferredAudioLang, env.state::close,
    )
}

@Composable
private fun SubtitleLanguageSheet(env: SettingsEnv) {
    val chosen by env.vm.preferredSubLang.collectAsStateWithLifecycle()
    SettingsLongList(
        OwnTVIcon.SUBTITLE, stringResource(R.string.settings_preferred_subtitle_language),
        stringResource(R.string.settings_help_sub_lang),
        trackLanguageChoices(withOriginal = false), chosen, env.vm::setPreferredSubLang, env.state::close,
    )
}

@Composable
private fun ReminderSheet(env: SettingsEnv) {
    val mode by env.vm.reminderMode.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.BELL,
        title = stringResource(R.string.settings_reminders),
        line = stringResource(R.string.settings_reminders_description),
        choices = SettingsRepository.ReminderMode.entries.map { SettingsChoice(it, reminderLabel(it)) },
        chosen = mode,
        onChoose = env.vm::setReminderMode,
        onClose = env.state::close,
    )
}

@Composable
private fun ReminderLeadSheet(env: SettingsEnv) {
    val lead by env.vm.reminderLeadMinutes.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.CLOCK,
        title = stringResource(R.string.settings_reminder_lead),
        line = stringResource(R.string.settings_reminder_lead_description),
        choices = ReminderSchedule.LEAD_CHOICES.map { SettingsChoice(it, reminderLeadText(it)) },
        chosen = lead,
        onChoose = env.vm::setReminderLeadMinutes,
        onClose = env.state::close,
    )
}

/** The app's languages by their own names, each with its name in the language the app speaks now. */
@Composable
private fun LanguageSheet(env: SettingsEnv) {
    val tag by env.languageVm.currentTag.collectAsStateWithLifecycle()
    val locale = LocalConfiguration.current.locales[0]
    val system = SettingsChoice(
        SupportedLocales.SYSTEM_DEFAULT_TAG,
        stringResource(R.string.settings_language_system_default),
        stringResource(R.string.settings_language_system_default_description),
    )
    val languages = remember(locale) {
        env.languageVm.pickerRows.map {
            val name = Locale.forLanguageTag(it.languageTag).getDisplayName(locale).replaceFirstChar { c -> c.titlecase(locale) }
            SettingsChoice(it.languageTag, it.endonym, name)
        }
    }
    SettingsLongList(
        OwnTVIcon.LANGUAGE, stringResource(R.string.settings_page_app_language), stringResource(R.string.settings_page_app_language_help),
        listOf(system) + languages, tag, env.languageVm::setLocale, env.state::close,
    )
}

@Composable
private fun InfoLanguageSheet(env: SettingsEnv) {
    val chosen by env.vm.metadataLanguage.collectAsStateWithLifecycle()
    SettingsLongList(
        OwnTVIcon.MOVIES, stringResource(R.string.settings_page_info_language), stringResource(R.string.settings_metadata_language_description),
        TMDB_LANGUAGE_CODES.map { SettingsChoice(it, tmdbLangName(it)) }, chosen, env.vm::setMetadataLanguage, env.state::close,
    )
}

@Composable
private fun StartupSheet(env: SettingsEnv) {
    val mode by env.vm.startupMode.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.HOME,
        title = stringResource(R.string.settings_page_startup),
        line = stringResource(R.string.settings_app_startup_description),
        choices = StartupMode.entries.map { SettingsChoice(it, startupLabel(it)) },
        chosen = mode,
        onChoose = { next ->
            if (next == StartupMode.SPECIFIC_CHANNEL) {
                env.vm.setStartupChannelQuery("")
                env.vm.refreshStartupChannelPicker()
                env.state.swap(SettingsSheet.STARTUP_CHANNEL)
            } else {
                env.vm.setStartupMode(next)
                env.state.close()
            }
        },
        onClose = env.state::close,
        closes = false,
    )
}

@Composable
private fun TabsSheet(env: SettingsEnv) {
    val hidden by env.vm.navMenuHidden.collectAsStateWithLifecycle()
    SettingsSwitches(
        OwnTVIcon.GRID, stringResource(R.string.settings_page_tabs), stringResource(R.string.settings_page_tabs_help),
        MENU_SECTIONS.map { section ->
            val shown = section !in hidden
            SettingsSwitch(stringResource(section.labelRes), shown) { env.vm.setNavSectionHidden(section, shown) }
        },
        env.state::close,
    )
}

@Composable
private fun QualitySheet(env: SettingsEnv) {
    val height by env.vm.maxVideoHeight.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.QUALITY,
        title = stringResource(R.string.settings_max_video_quality),
        line = stringResource(R.string.settings_max_video_quality_description),
        choices = env.vm.maxVideoHeightChoices.map { SettingsChoice(it, videoQualityLabel(it)) },
        chosen = height,
        onChoose = env.vm::setMaxVideoHeight,
        onClose = env.state::close,
    )
}

@Composable
private fun SurroundSheet(env: SettingsEnv) {
    val mode by env.vm.surroundMode.collectAsStateWithLifecycle()
    SettingsChoices(
        icon = OwnTVIcon.AUDIO,
        title = stringResource(R.string.settings_surround_sound),
        line = stringResource(R.string.settings_page_surround_help),
        choices = SurroundMode.entries.map { SettingsChoice(it, surroundModeLabel(it)) },
        chosen = mode,
        onChoose = env.vm::setSurroundMode,
        onClose = env.state::close,
    )
}

@Composable
private fun OutputDelaySheet(env: SettingsEnv) {
    val output by AudioOutputWatch.current(LocalContext.current).collectAsStateWithLifecycle()
    val delays by env.vm.outputAudioDelays.collectAsStateWithLifecycle()
    val ms = delays.offsetFor(output)
    SettingsStepper(
        icon = OwnTVIcon.CLOCK,
        title = stringResource(R.string.settings_page_sound_late),
        line = stringResource(R.string.settings_page_sound_late_help),
        label = stringResource(outputName(output)),
        value = stringResource(R.string.settings_audio_delay_value, ms),
        onStep = { env.vm.setOutputAudioDelay(output, (ms + it * AUDIO_DELAY_STEP).coerceIn(-AUDIO_DELAY_LIMIT, AUDIO_DELAY_LIMIT)) },
        onReset = { env.vm.setOutputAudioDelay(output, 0) },
        onClose = env.state::close,
    )
}

@Composable
private fun ClearChoicesSheet(env: SettingsEnv) = MonoConfirmDialog(
    icon = OwnTVIcon.REFRESH,
    title = stringResource(R.string.settings_page_clear_choices),
    body = stringResource(R.string.settings_page_clear_choices_help) + " " + stringResource(R.string.settings_cannot_undo),
    confirmLabel = stringResource(R.string.common_clear),
    onConfirm = { env.vm.clearSavedChoices(); env.state.close() },
    onCancel = env.state::close,
    focusCancel = true,
)

@Composable
private fun engineChoices(): List<SettingsChoice<EnginePreference?>> = EnginePreference.entries.map { engine ->
    val label = engineLabel(engine)
    SettingsChoice(engine, if (engine == EnginePreference.EXO_FIRST) stringResource(R.string.settings_engine_default, label) else label)
}

@Composable
private fun EngineSheet(env: SettingsEnv, live: Boolean) {
    val chosen by (if (live) env.vm.liveEnginePreference else env.vm.vodEnginePreference).collectAsStateWithLifecycle()
    SettingsChoices(
        icon = if (live) OwnTVIcon.LIVE_TV else OwnTVIcon.MOVIES,
        title = stringResource(if (live) R.string.settings_live_tv_player else R.string.settings_movies_series_player),
        line = null,
        choices = engineChoices(),
        chosen = chosen,
        onChoose = { engine -> engine?.let { if (live) env.vm.setLiveEnginePreference(it) else env.vm.setVodEnginePreference(it) } },
        onClose = env.state::close,
    )
}

/** First the playlist, then its engine; Back from the engine goes to the playlists. */
@Composable
private fun PlaylistEngineSheet(env: SettingsEnv, live: Boolean) {
    val sources by env.vm.sources.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf<Long?>(null) }
    val source = sources.firstOrNull { it.id == open }
    fun stored(name: String?): EnginePreference? = EnginePreference.entries.firstOrNull { it.name == name }
    val follow = stringResource(R.string.settings_live_preroll_follow)
    val icon = if (live) OwnTVIcon.LIVE_TV else OwnTVIcon.MOVIES
    val first = remember { FocusRequester() }
    var last by remember { mutableStateOf<Long?>(null) }
    // One panel for both steps: a second window would not take the focus to its chosen row.
    MonoSidePanelHost(
        title = source?.name ?: stringResource(if (live) R.string.settings_live_engine_per_playlist else R.string.settings_vod_engine_per_playlist),
        onBack = { if (source == null) env.state.close() else open = null },
        icon = icon,
        line = stringResource(
            when {
                source == null -> R.string.settings_live_preroll_playlist_picker
                live -> R.string.settings_live_tv_player
                else -> R.string.settings_movies_series_player
            },
        ),
        initialFocus = first,
        focusKey = open,
    ) {
        if (source == null) {
            val playlists = sources.map { item ->
                val engine = stored(if (live) item.liveEnginePreference else item.vodEnginePreference)
                SettingsChoice(item.id, item.name, engine?.let { engineLabel(it) } ?: follow)
            }
            // No check here: the row that was open only gets the focus back.
            playlists.forEachIndexed { index, playlist ->
                val lands = playlist.value == last || (last == null && index == 0)
                MonoSidePanelItem(
                    text = playlist.label,
                    subtitle = playlist.line,
                    onClick = { last = playlist.value; open = playlist.value },
                    modifier = if (lands) Modifier.focusRequester(first) else Modifier,
                )
            }
        } else {
            SettingsChoiceRows(
                choices = listOf(SettingsChoice<EnginePreference?>(null, follow)) + engineChoices(),
                chosen = stored(if (live) source.liveEnginePreference else source.vodEnginePreference),
                first = first,
            ) {
                if (live) env.vm.setSourceLiveEngine(source.id, it?.name) else env.vm.setSourceVodEngine(source.id, it?.name)
                open = null
            }
        }
    }
}

/** The decoder is chosen when the app starts, so a change starts it again. */
@Composable
private fun FfmpegSheet(onClose: () -> Unit) {
    val activity = LocalContext.current.findActivity()
    MonoConfirmDialog(
        icon = OwnTVIcon.REFRESH,
        title = stringResource(R.string.app_icon_restart_title),
        body = stringResource(R.string.settings_ffmpeg_audio_restart_message),
        confirmLabel = stringResource(R.string.app_icon_restart_now),
        onConfirm = {
            if (activity != null && FfmpegAudioSetting.save(activity, !FfmpegAudioSetting.active)) AppRestarter.restart(activity) else onClose()
        },
        onCancel = onClose,
        focusCancel = true,
    )
}
