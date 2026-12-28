package tv.own.owntv.features.settings.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.os.Build
import tv.own.owntv.R
import tv.own.owntv.core.player.AudioOutputWatch
import tv.own.owntv.core.player.FfmpegAudioSetting
import tv.own.owntv.core.settings.SettingsRepository.ExternalPlayerSection
import tv.own.owntv.features.settings.DNS_SEARCH_ROWS
import tv.own.owntv.features.settings.PROXY_SEARCH_ROWS
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.settings.engineLabel
import tv.own.owntv.features.settings.videoQualityLabel
import tv.own.owntv.features.shell.components.surroundModeLabel
import tv.own.owntv.ui.components.OwnTVIcon

// The rows of "Fix problems", named after what the user sees or hears.

@Composable
internal fun fixCards(env: SettingsEnv): List<SettingsCard> = listOf(
    serviceCard(env),
    SettingsCard(stringResource(R.string.settings_vp_cat_picture), pictureRows(env)),
    SettingsCard(stringResource(R.string.settings_page_sound), soundRows(env)),
    SettingsCard(stringResource(R.string.settings_vp_cat_player), playerRows(env)),
    SettingsCard(stringResource(R.string.settings_group_network), networkRows(env)),
    SettingsCard(stringResource(R.string.settings_playback_error_log), logRows(env)),
    SettingsCard(stringResource(R.string.settings_page_engine), engineRows(env) + decoderRows(env)),
)

@Composable
private fun pictureRows(env: SettingsEnv): List<SettingsRow> {
    val vm = env.vm
    val smooth by vm.autoFrameRateFilms.collectAsStateWithLifecycle()
    val sdr by vm.preferSdr.collectAsStateWithLifecycle()
    val height by vm.maxVideoHeight.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "frame_rate",
            icon = OwnTVIcon.MOTION,
            title = stringResource(R.string.settings_page_motion),
            help = stringResource(R.string.settings_page_motion_help),
            on = smooth,
            words = stringResource(R.string.settings_search_keywords_afr) + " " + stringResource(R.string.settings_vp_cat_frame_rate),
            onClick = {
                // Before Android 12 the TV cannot be asked which rates it reaches without going black.
                if (!smooth && Build.VERSION.SDK_INT < Build.VERSION_CODES.S) env.state.open(SettingsSheet.FRAME_RATE_WARNING, "frame_rate")
                else vm.setFrameRateMatching(!smooth)
            },
        ),
        SettingsRow(
            key = "prefer_sdr",
            icon = OwnTVIcon.SUN,
            title = stringResource(R.string.settings_page_hdr),
            help = stringResource(R.string.settings_page_hdr_help),
            on = sdr,
            words = stringResource(R.string.settings_search_keywords_prefer_sdr) + " " + stringResource(R.string.settings_quick_prefer_sdr),
            onClick = { vm.setPreferSdr(!sdr) },
        ),
        SettingsRow(
            key = "max_quality",
            icon = OwnTVIcon.QUALITY,
            title = stringResource(R.string.settings_max_video_quality),
            help = stringResource(R.string.settings_max_video_quality_description),
            value = videoQualityLabel(height),
            onClick = env.opens(SettingsSheet.QUALITY, "max_quality"),
        ),
    )
}

/** Both kinds of picture follow one switch. */
internal fun SettingsViewModel.setFrameRateMatching(on: Boolean) {
    setAutoFrameRate(live = false, enabled = on)
    setAutoFrameRate(live = true, enabled = on)
}

@Composable
private fun soundRows(env: SettingsEnv): List<SettingsRow> {
    val vm = env.vm
    val surround by vm.surroundMode.collectAsStateWithLifecycle()
    val output by AudioOutputWatch.current(LocalContext.current).collectAsStateWithLifecycle()
    val delays by vm.outputAudioDelays.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "surround",
            icon = OwnTVIcon.AUDIO,
            title = stringResource(R.string.settings_surround_sound),
            help = stringResource(R.string.settings_page_surround_help),
            value = surroundModeLabel(surround),
            words = stringResource(R.string.settings_search_keywords_surround),
            onClick = env.opens(SettingsSheet.SURROUND, "surround"),
        ),
        SettingsRow(
            key = "audio_delay",
            icon = OwnTVIcon.CLOCK,
            title = stringResource(R.string.settings_page_sound_late),
            help = stringResource(R.string.settings_page_sound_late_help),
            value = outputDelayLabel(output, delays.offsetFor(output)),
            words = stringResource(R.string.settings_search_keywords_audio) + " " + stringResource(R.string.settings_audio_sync),
            onClick = env.opens(SettingsSheet.OUTPUT_DELAY, "audio_delay"),
        ),
    )
}

@Composable
private fun playerRows(env: SettingsEnv): List<SettingsRow> = listOf(
    SettingsRow(
        key = "external_player",
        icon = OwnTVIcon.EXTERNAL,
        title = stringResource(R.string.settings_external_player),
        help = stringResource(R.string.settings_external_player_row_description),
        value = partsLabel(externalPlayerSwitches(env).map { it.label to it.on }),
        words = "VLC MX Player",
        onClick = env.opens(SettingsSheet.EXTERNAL_PLAYER, "external_player"),
    ),
    SettingsRow(
        key = "clear_choices",
        icon = OwnTVIcon.REFRESH,
        title = stringResource(R.string.settings_page_clear_choices),
        help = stringResource(R.string.settings_page_clear_choices_help),
        value = savedLabel(savedChoices(env.vm)),
        words = stringResource(R.string.settings_reset_player_choices),
        okHint = R.string.common_clear,
        onClick = env.opens(SettingsSheet.CLEAR_CHOICES, "clear_choices"),
    ),
)

@Composable
internal fun externalPlayerSwitches(env: SettingsEnv): List<SettingsSwitch> {
    val live by env.vm.externalPlayerLive.collectAsStateWithLifecycle()
    val films by env.vm.externalPlayerMovies.collectAsStateWithLifecycle()
    val series by env.vm.externalPlayerSeries.collectAsStateWithLifecycle()
    return listOf(
        SettingsSwitch(stringResource(R.string.common_nav_live_tv), live) { env.vm.setExternalPlayer(ExternalPlayerSection.LIVE_TV, !live) },
        SettingsSwitch(stringResource(R.string.common_nav_movies), films) { env.vm.setExternalPlayer(ExternalPlayerSection.MOVIES, !films) },
        SettingsSwitch(stringResource(R.string.common_nav_series), series) { env.vm.setExternalPlayer(ExternalPlayerSection.SERIES, !series) },
    )
}

/** How many channels, films and episodes keep something the user changed in the player. */
@Composable
private fun savedChoices(vm: SettingsViewModel): Int {
    val counts = listOf(vm.vodEnginePinCount, vm.livePinCount, vm.savedZoomCount, vm.savedVolumeCount, vm.savedAudioDelayCount)
    return counts.sumOf { count ->
        val n by count.collectAsStateWithLifecycle()
        n
    }
}

internal fun SettingsViewModel.clearSavedChoices() {
    clearVodEnginePins()
    clearLivePins()
    clearSavedZoom()
    clearSavedVolume()
    clearSavedAudioDelay()
}

@Composable
private fun networkRows(env: SettingsEnv): List<SettingsRow> {
    val proxy by env.vm.proxyConfig.collectAsStateWithLifecycle()
    val dns by env.vm.dnsConfig.collectAsStateWithLifecycle()
    val key by env.vm.tmdbApiKey.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "proxy",
            icon = OwnTVIcon.NETWORK,
            title = stringResource(R.string.common_proxy),
            help = stringResource(R.string.settings_proxy_description),
            value = onOff(proxy.enabled),
            words = (PROXY_SEARCH_ROWS + R.string.settings_search_keywords_proxy).map { stringResource(it) }.joinToString(" "),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.PROXY, "proxy"),
        ),
        SettingsRow(
            key = "dns",
            icon = OwnTVIcon.DNS,
            title = stringResource(R.string.settings_dns),
            help = stringResource(R.string.settings_help_dns),
            value = onOff(dns.enabled),
            words = (DNS_SEARCH_ROWS + R.string.settings_search_keywords_dns).map { stringResource(it) }.joinToString(" "),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.DNS, "dns"),
        ),
        SettingsRow(
            key = "tmdb_key",
            icon = OwnTVIcon.IMAGE,
            title = stringResource(R.string.settings_page_tmdb_key),
            help = stringResource(R.string.settings_metadata_own_key_description),
            value = onOff(key.isNotBlank()),
            words = stringResource(R.string.settings_search_keywords_metadata) + " " + stringResource(R.string.settings_metadata),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.TMDB, "tmdb_key"),
        ),
    )
}

@Composable
private fun logRows(env: SettingsEnv): List<SettingsRow> {
    val detailed by env.vm.detailedDiagnostics.collectAsStateWithLifecycle()
    return listOf(
        SettingsRow(
            key = "error_log",
            icon = OwnTVIcon.INFO,
            title = stringResource(R.string.settings_playback_error_log),
            help = stringResource(R.string.settings_page_error_log_help),
            okHint = R.string.settings_key_open,
            onClick = env.opens(SettingsSub.ERROR_LOG, "error_log"),
        ),
        SettingsRow(
            key = "detailed_log",
            icon = OwnTVIcon.CODE,
            title = stringResource(R.string.settings_detailed_playback_logging),
            help = stringResource(R.string.settings_detailed_playback_logging_description),
            on = detailed,
            words = stringResource(R.string.settings_search_keywords_detailed_logging),
            onClick = { env.vm.setDetailedDiagnostics(!detailed) },
        ),
    )
}

/** Which engine plays what. These rows go once the player picks for itself on the owner's channels. */
@Composable
private fun engineRows(env: SettingsEnv): List<SettingsRow> {
    val live by env.vm.liveEnginePreference.collectAsStateWithLifecycle()
    val films by env.vm.vodEnginePreference.collectAsStateWithLifecycle()
    val sources by env.vm.sources.collectAsStateWithLifecycle()

    @Composable
    fun own(count: Int) = if (count == 0) onOff(false) else pluralStringResource(R.plurals.settings_live_preroll_overrides, count, count)
    val general = listOf(
        SettingsRow(
            key = "live_engine",
            icon = OwnTVIcon.LIVE_TV,
            title = stringResource(R.string.settings_live_tv_player),
            help = stringResource(R.string.settings_live_player_description),
            value = engineLabel(live),
            onClick = env.opens(SettingsSheet.LIVE_ENGINE, "live_engine"),
        ),
        SettingsRow(
            key = "film_engine",
            icon = OwnTVIcon.MOVIES,
            title = stringResource(R.string.settings_movies_series_player),
            help = stringResource(R.string.settings_movies_player_description),
            value = engineLabel(films),
            onClick = env.opens(SettingsSheet.FILM_ENGINE, "film_engine"),
        ),
    )
    if (sources.isEmpty()) return general
    return general + listOf(
        SettingsRow(
            key = "live_engine_playlist",
            icon = OwnTVIcon.LIVE_TV,
            title = stringResource(R.string.settings_live_engine_per_playlist),
            help = stringResource(R.string.settings_live_engine_per_playlist_description),
            value = own(sources.count { it.liveEnginePreference != null }),
            onClick = env.opens(SettingsSheet.LIVE_ENGINE_PLAYLIST, "live_engine_playlist"),
        ),
        SettingsRow(
            key = "film_engine_playlist",
            icon = OwnTVIcon.MOVIES,
            title = stringResource(R.string.settings_vod_engine_per_playlist),
            help = stringResource(R.string.settings_vod_engine_per_playlist_description),
            value = own(sources.count { it.vodEnginePreference != null }),
            onClick = env.opens(SettingsSheet.FILM_ENGINE_PLAYLIST, "film_engine_playlist"),
        ),
    )
}

@Composable
private fun decoderRows(env: SettingsEnv): List<SettingsRow> {
    val vm = env.vm
    val hardware by vm.hwDecoding.collectAsStateWithLifecycle()
    val software by vm.softwareDecodeAbove1080p.collectAsStateWithLifecycle()
    val passthrough by vm.audioPassthrough.collectAsStateWithLifecycle()
    fun toggle(key: String, icon: OwnTVIcon, title: String, help: String, on: Boolean, change: () -> Unit) =
        SettingsRow(key = key, icon = icon, title = title, help = help, on = on, onClick = change)
    return listOfNotNull(
        toggle(
            "hardware_decoding", OwnTVIcon.VIDEO, stringResource(R.string.settings_hardware_decoding),
            stringResource(R.string.settings_help_hw), hardware,
        ) { vm.setHwDecoding(!hardware) },
        toggle(
            "software_above_1080p", OwnTVIcon.VIDEO, stringResource(R.string.settings_software_decode_above_1080p),
            stringResource(R.string.settings_software_decode_above_1080p_description), software,
        ) { vm.setSoftwareDecodeAbove1080p(!software) },
        if (vm.tunnelingSupported) tunnelRow(vm) else null,
        toggle(
            "ffmpeg_audio", OwnTVIcon.AUDIO, stringResource(R.string.settings_ffmpeg_audio),
            stringResource(R.string.settings_ffmpeg_audio_description), FfmpegAudioSetting.active,
            env.opens(SettingsSheet.FFMPEG, "ffmpeg_audio"),
        ),
        toggle(
            "passthrough", OwnTVIcon.AUDIO, stringResource(R.string.settings_audio_passthrough),
            stringResource(R.string.settings_audio_passthrough_description), passthrough,
        ) { vm.setAudioPassthrough(!passthrough) },
    )
}

/** Only where a decoder can do it; after a failure the explanation says why it is off. */
@Composable
private fun tunnelRow(vm: SettingsViewModel): SettingsRow {
    val on by vm.tunneledPlayback.collectAsStateWithLifecycle()
    val failed by vm.tunnelingFailed.collectAsStateWithLifecycle()
    return SettingsRow(
        key = "tunneled",
        icon = OwnTVIcon.VIDEO,
        title = stringResource(R.string.settings_tunneled_playback),
        help = stringResource(R.string.settings_tunneled_playback_description) +
            if (failed && !on) " " + stringResource(R.string.settings_tunneled_playback_failed) else "",
        on = on,
        onClick = { vm.setTunneledPlayback(!on) },
    )
}
