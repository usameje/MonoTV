package tv.own.owntv.player

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.displayLabel
import tv.own.owntv.ui.components.mono.player.SubtitleSetting
import tv.own.owntv.ui.components.mono.player.options
import tv.own.owntv.ui.components.mono.player.rememberSubtitleLook
import tv.own.owntv.ui.components.mono.player.valueLabel
import tv.own.owntv.ui.shared.format.westernDigits

private const val TRACK_POLL_INTERVAL_MS = 300L
private const val AUDIO_DELAY_STEP_MS = 25
private const val AUDIO_DELAY_MAX_MS = 5_000
private const val SUB_DELAY_STEP_MS = 100
private const val SUB_DELAY_MAX_MS = 60_000

/** Where a subtitle that is not in the stream can come from; null where it does not apply. */
internal class AddSubtitles(val search: (() -> Unit)?, val localFile: (() -> Unit)?, val folder: (() -> Unit)?)

/** The engine's own track list, kept current while the panel is open: a late list, the next episode, a new channel. */
@Composable
private fun rememberTracks(player: PlaybackEngine, read: PlaybackEngine.() -> List<TrackOption>): MutableState<List<TrackOption>> {
    val tracks = remember(player) { mutableStateOf(player.read()) }
    LaunchedEffect(player) {
        while (true) {
            delay(TRACK_POLL_INTERVAL_MS)
            tracks.value = player.read()
        }
    }
    return tracks
}

/** Audio and subtitles in one small panel: Subtitles · Audio · Style · Sync, each with its list above it. */
@Composable
internal fun PlayerTracksPanel(
    player: PlaybackEngine,
    addSubtitles: AddSubtitles,
    onDismiss: () -> Unit,
    startOpen: PlayerPill? = null,
) {
    var subTracks by rememberTracks(player) { textTracks() }
    var audioTracks by rememberTracks(player) { audioTracks() }
    val subtitle = subTracks.firstOrNull { it.selected }
    val audio = audioTracks.firstOrNull { it.selected }
    val look = rememberSubtitleLook(koinInject())
    val pills = buildList {
        add(
            PanelPill(
                id = PlayerPill.SUBTITLES,
                label = stringResource(R.string.player_tool_subtitles),
                value = subtitle?.let { trackName(it) } ?: stringResource(R.string.common_off),
                icon = OwnTVIcon.SUBTITLE,
                list = { close ->
                    SubtitleList(
                        tracks = subTracks,
                        addSubtitles = addSubtitles,
                        onPick = { track ->
                            if (track == null) player.disableSubtitles() else player.selectSubtitle(track.id)
                            subTracks = player.textTracks()
                            close()
                        },
                        onLeavePanel = onDismiss,
                        onBack = close,
                    )
                },
            ),
        )
        add(
            PanelPill(
                id = PlayerPill.AUDIO,
                label = stringResource(R.string.player_tool_audio),
                value = audio?.let { trackName(it) } ?: stringResource(R.string.player_no_tracks),
                icon = OwnTVIcon.AUDIO,
                list = { close ->
                    AudioList(
                        tracks = audioTracks,
                        onPick = { player.selectAudio(it.id); audioTracks = player.audioTracks(); close() },
                        onBack = close,
                    )
                },
            ),
        )
        add(
            PanelPill(
                id = PlayerPill.STYLE,
                label = stringResource(R.string.player_subtitle_style),
                value = stringResource(look.valueLabel(SubtitleSetting.SIZE)),
                icon = OwnTVIcon.TEXT_SIZE,
                list = { close -> SubtitleStyleList(onBack = close) },
            ),
        )
        syncPill(player)?.let { add(it) }
    }
    PlayerPillPanel(pills, onDismiss = onDismiss, startOpen = startOpen) { openId ->
        if (openId == PlayerPill.STYLE) {
            Box(Modifier.fillMaxWidth().padding(bottom = 4.dp), contentAlignment = Alignment.Center) { LiveSubtitlePreview(enabled = true) }
        }
    }
}

@Composable
private fun trackName(track: TrackOption): String =
    (if (track.image) stringResource(R.string.player_image_track, track.displayLabel()) else track.displayLabel()).westernDigits()

/** Off, the stream's own subtitles, then the ways to add one. */
@Composable
private fun SubtitleList(
    tracks: List<TrackOption>,
    addSubtitles: AddSubtitles,
    onPick: (TrackOption?) -> Unit,
    onLeavePanel: () -> Unit,
    onBack: () -> Unit,
) {
    val first = remember { FocusRequester() }
    val focusId = remember { tracks.firstOrNull { it.selected }?.id }
    UpwardTrackPopover(stringResource(R.string.player_tool_subtitles), first, onDismiss = onBack) {
        PopoverOptionRow(
            text = stringResource(R.string.common_off),
            checked = tracks.none { it.selected },
            onClick = { onPick(null) },
            modifier = if (focusId == null) Modifier.focusRequester(first) else Modifier,
        )
        tracks.forEach { track ->
            PopoverOptionRow(
                text = trackName(track),
                checked = track.selected,
                onClick = { onPick(track) },
                modifier = if (track.id == focusId) Modifier.focusRequester(first) else Modifier,
            )
        }
        listOf(
            Triple(R.string.player_search_subtitles, OwnTVIcon.SEARCH, addSubtitles.search),
            Triple(R.string.player_select_local_subtitle, OwnTVIcon.FOLDER, addSubtitles.localFile),
            Triple(R.string.player_subtitle_find_in_folder, OwnTVIcon.FOLDER, addSubtitles.folder),
        ).forEach { (label, icon, open) ->
            if (open != null) {
                PopoverOptionRow(text = stringResource(label), checked = false, icon = icon, onClick = { onLeavePanel(); open() })
            }
        }
    }
}

/** The sound tracks, then what the app does to the sound of everything it plays. The toggles leave the list open. */
@Composable
private fun AudioList(tracks: List<TrackOption>, onPick: (TrackOption) -> Unit, onBack: () -> Unit) {
    val first = remember { FocusRequester() }
    val focusId = remember { (tracks.firstOrNull { it.selected } ?: tracks.firstOrNull())?.id }
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val night by settings.nightMode.collectAsStateWithLifecycle(false)
    val level by settings.volumeLevelling.collectAsStateWithLifecycle(false)
    UpwardTrackPopover(stringResource(R.string.player_audio_languages), first, onDismiss = onBack) {
        tracks.forEach { track ->
            PopoverOptionRow(
                text = trackName(track),
                checked = track.selected,
                onClick = { onPick(track) },
                modifier = if (track.id == focusId) Modifier.focusRequester(first) else Modifier,
            )
        }
        // From the stored value: a second press may come before the row shows the first.
        PopoverOptionRow(
            text = stringResource(R.string.settings_night_mode),
            checked = false,
            on = night,
            onClick = { scope.launch { settings.setNightMode(!settings.nightMode.first()) } },
            modifier = if (focusId == null) Modifier.focusRequester(first) else Modifier,
        )
        PopoverOptionRow(
            text = stringResource(R.string.settings_volume_leveling),
            checked = false,
            on = level,
            onClick = { scope.launch { settings.setVolumeLevelling(!settings.volumeLevelling.first()) } },
        )
    }
}

/**
 * The app's one stored subtitle look, the same values as Settings: a row for each setting, whose choices replace
 * the rows. A choice applies at once and turns the look's master switch on; without it nothing would show.
 */
@Composable
private fun SubtitleStyleList(onBack: () -> Unit) {
    val settings = koinInject<SettingsRepository>()
    val scope = rememberCoroutineScope()
    val look = rememberSubtitleLook(settings)
    var open by remember { mutableStateOf<SubtitleSetting?>(null) }
    var last by remember { mutableStateOf(SubtitleSetting.SIZE) }
    val setting = open
    key(setting) {
        val first = remember { FocusRequester() }
        if (setting == null) {
            UpwardTrackPopover(stringResource(R.string.player_subtitle_style), first, onDismiss = onBack) {
                SubtitleSetting.entries.forEach { row ->
                    PopoverOptionRow(
                        text = stringResource(row.title),
                        checked = false,
                        value = stringResource(look.valueLabel(row)),
                        onClick = { last = row; open = row },
                        modifier = if (row == last) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        } else {
            val options = look.options(setting)
            val focusIndex = remember { options.indexOfFirst { it.checked }.coerceAtLeast(0) }
            UpwardTrackPopover(stringResource(setting.title), first, onDismiss = { open = null }) {
                options.forEachIndexed { index, option ->
                    PopoverOptionRow(
                        text = stringResource(option.label),
                        checked = option.checked,
                        onClick = {
                            scope.launch {
                                option.write(settings)
                                settings.setSubtitleStyleEnabled(true)
                            }
                        },
                        modifier = if (index == focusIndex) Modifier.focusRequester(first) else Modifier,
                    )
                }
            }
        }
    }
}

/** The delays of the subtitles and of the sound, or null when this engine can move neither. */
@Composable
private fun syncPill(player: PlaybackEngine): PanelPill? {
    val subDelayMs by player.subDelayMs.collectAsStateWithLifecycle()
    val audioDelayMs by player.audioDelayMs.collectAsStateWithLifecycle()
    val tunneled by player.audioDelayTunneled.collectAsStateWithLifecycle()
    val subtitles = player.subtitleTimingAvailable()
    val sound = !tunneled && player.audioDelayAvailable()
    if (!subtitles && !sound) return null
    val showSound = sound && (!subtitles || (subDelayMs == 0 && audioDelayMs != 0))
    return PanelPill(
        id = PlayerPill.SYNC,
        label = stringResource(R.string.player_sync),
        value = (if (showSound) formatAudioDelay(audioDelayMs) else formatMonoSubDelay(subDelayMs)).westernDigits(),
        icon = OwnTVIcon.CLOCK,
        list = { close -> SyncList(player, subtitles = subtitles, sound = sound, tunneled = tunneled, onBack = close) },
    )
}

@Composable
private fun SyncList(player: PlaybackEngine, subtitles: Boolean, sound: Boolean, tunneled: Boolean, onBack: () -> Unit) {
    val subDelayMs by player.subDelayMs.collectAsStateWithLifecycle()
    val audioDelayMs by player.audioDelayMs.collectAsStateWithLifecycle()
    val remembered by player.audioDelayRemembered.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    UpwardTrackPopover(stringResource(R.string.player_sync), first, onDismiss = onBack) {
        if (subtitles) {
            PopoverStepperRow(
                text = stringResource(R.string.player_subtitle_timing),
                value = formatMonoSubDelay(subDelayMs).westernDigits(),
                onStep = { forward ->
                    val next = steppedDelay(subDelayMs, if (forward) SUB_DELAY_STEP_MS else -SUB_DELAY_STEP_MS, SUB_DELAY_MAX_MS)
                    if (next != subDelayMs) player.adjustSubtitleDelay(next - subDelayMs)
                },
                onReset = { player.resetSubtitleDelay() },
                modifier = Modifier.focusRequester(first),
            )
        }
        if (sound) {
            PopoverStepperRow(
                text = stringResource(R.string.player_audio_sync),
                value = formatAudioDelay(audioDelayMs).westernDigits(),
                onStep = { forward ->
                    val next = steppedDelay(audioDelayMs, if (forward) AUDIO_DELAY_STEP_MS else -AUDIO_DELAY_STEP_MS, AUDIO_DELAY_MAX_MS)
                    if (next != audioDelayMs) player.adjustAudioDelay(next - audioDelayMs)
                },
                onReset = { player.adjustAudioDelay(-audioDelayMs) },
                modifier = if (subtitles) Modifier else Modifier.focusRequester(first),
            )
            PopoverOptionRow(
                text = stringResource(R.string.player_av_sync_remember),
                checked = remembered,
                onClick = { player.toggleRememberAudioDelay() },
            )
        } else if (tunneled && (remembered || audioDelayMs != 0)) {
            Box(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                PopoverQuietText(
                    stringResource(R.string.player_av_sync_tunneled, formatAudioDelay(audioDelayMs)).westernDigits(),
                    focused = false,
                    maxLines = 3,
                )
            }
        }
    }
}

@Composable
internal fun formatMonoSubDelay(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_subtitle_delay_zero)
    ms > 0 -> stringResource(R.string.player_subtitle_delay_positive, ms / 1000.0)
    else -> stringResource(R.string.player_subtitle_delay_negative, -ms / 1000.0)
}

@Composable
private fun formatAudioDelay(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_delay_zero)
    ms > 0 -> stringResource(R.string.player_delay_positive, ms)
    else -> stringResource(R.string.player_delay_negative, ms)
}
