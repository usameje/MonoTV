package tv.own.owntv.player

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.core.settings.SubtitleStyle
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.OwnTVPopup
import tv.own.owntv.ui.components.displayLabel
import tv.own.owntv.ui.components.longPressMenuGuard
import tv.own.owntv.ui.components.mono.player.SubtitleSetting
import tv.own.owntv.ui.components.mono.player.nearestSubtitleSize
import tv.own.owntv.ui.components.trapAllFocusExit
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private const val TRACK_POLL_INTERVAL_MS = 300L
private const val TRACK_POLL_LIMIT = 20

/**
 * Prime-style horizontal Subtitles Bottom Bar with centered live subtitle preview over video.
 * Pills: Subtitles (On/Off) · Languages (N) · Style · Timing · Search.
 */
@Composable
internal fun SubtitlesBottomBar(
    player: PlaybackEngine,
    onOpenSubtitleStyle: () -> Unit,
    onOpenTimingSync: () -> Unit,
    onOpenAddSubtitles: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var subTracks by remember { mutableStateOf(player.textTracks()) }
    var lastSelectedId by remember { mutableStateOf(subTracks.firstOrNull { it.selected }?.id) }
    var languagesOpen by remember { mutableStateOf(false) }
    val subDelayMs by player.subDelayMs.collectAsStateWithLifecycle()
    val settings = koinInject<SettingsRepository>()
    val styleOn by settings.subtitleStyleEnabled.collectAsStateWithLifecycle(initialValue = false)
    val scale by settings.subtitleScaleExo.collectAsStateWithLifecycle(initialValue = SubtitleStyle.SCALE_DEFAULT)

    LaunchedEffect(Unit) {
        repeat(TRACK_POLL_LIMIT) {
            if (subTracks.isNotEmpty()) return@LaunchedEffect
            delay(TRACK_POLL_INTERVAL_MS)
            subTracks = player.textTracks()
            if (lastSelectedId == null) lastSelectedId = subTracks.firstOrNull { it.selected }?.id
        }
    }

    val activeTrack = subTracks.firstOrNull { it.selected }
    val subsOn = activeTrack != null
    val initialFocus = remember { FocusRequester() }
    val popoverFocus = remember { FocusRequester() }
    LaunchedEffect(languagesOpen) {
        if (!languagesOpen) {
            repeat(6) {
                withFrameNanos { }
                if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                delay(30)
            }
        }
    }

    BackHandler { if (languagesOpen) languagesOpen = false else onDismiss() }
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    val sizeLabelRes = remember(styleOn, scale) { subtitleSizeLabelRes(styleOn, scale) }

    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        Box(Modifier.fillMaxSize().longPressMenuGuard()) {
            LiveSubtitlePreview(enabled = subsOn, modifier = Modifier.align(Alignment.Center))
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(shelfBottomScrimBrush(palette))
                    .padding(start = spacing.tvSafeHorizontal, end = spacing.tvSafeHorizontal, top = 40.dp, bottom = spacing.tvSafeVertical),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (languagesOpen) {
                    SubtitleLanguagesPopover(
                        tracks = subTracks,
                        initialFocus = popoverFocus,
                        onOff = { player.disableSubtitles(); subTracks = player.textTracks(); languagesOpen = false },
                        onPick = { track ->
                            lastSelectedId = track.id
                            player.selectSubtitle(track.id)
                            subTracks = player.textTracks()
                            languagesOpen = false
                        },
                        onDismiss = { languagesOpen = false },
                    )
                }
                SubtitlesPillRow(
                    subsOn = subsOn,
                    activeTrack = activeTrack,
                    trackCount = subTracks.size,
                    languagesOpen = languagesOpen,
                    sizeLabelRes = sizeLabelRes,
                    timingAvailable = player.subtitleTimingAvailable(),
                    subDelayMs = subDelayMs,
                    initialFocus = initialFocus,
                    onToggleSubs = {
                        if (subsOn) {
                            lastSelectedId = activeTrack.id
                            player.disableSubtitles()
                        } else {
                            val target = subTracks.firstOrNull { it.id == lastSelectedId } ?: subTracks.firstOrNull()
                            if (target != null) player.selectSubtitle(target.id)
                        }
                        subTracks = player.textTracks()
                    },
                    onToggleLanguages = { languagesOpen = !languagesOpen },
                    onOpenSubtitleStyle = onOpenSubtitleStyle,
                    onOpenTimingSync = onOpenTimingSync,
                    onOpenAddSubtitles = onOpenAddSubtitles,
                )
            }
        }
    }
}

private fun subtitleSizeLabelRes(styleOn: Boolean, scale: Float): Int =
    if (!styleOn) R.string.settings_subtitle_default
    else tv.own.owntv.features.settings.SUB_SIZES
        .firstOrNull { it.first == nearestSubtitleSize(scale) }?.second
        ?: R.string.settings_subtitle_default

@Composable
private fun SubtitlesPillRow(
    subsOn: Boolean,
    activeTrack: TrackOption?,
    trackCount: Int,
    languagesOpen: Boolean,
    sizeLabelRes: Int,
    timingAvailable: Boolean,
    subDelayMs: Int,
    initialFocus: FocusRequester,
    onToggleSubs: () -> Unit,
    onToggleLanguages: () -> Unit,
    onOpenSubtitleStyle: () -> Unit,
    onOpenTimingSync: () -> Unit,
    onOpenAddSubtitles: (() -> Unit)?,
) {
    Row(
        modifier = Modifier.fillMaxWidth().trapAllFocusExit().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomBarSelectorPill(
            label = stringResource(R.string.player_tool_subtitles),
            value = stringResource(if (subsOn) R.string.common_on else R.string.common_off),
            icon = OwnTVIcon.SUBTITLE,
            modifier = Modifier.focusRequester(initialFocus),
            onClick = onToggleSubs,
        )
        BottomBarSelectorPill(
            label = stringResource(R.string.player_languages_count, trackCount).westernDigits(),
            value = activeTrack?.displayLabel()?.westernDigits() ?: stringResource(R.string.common_off),
            expanded = languagesOpen,
            onClick = onToggleLanguages,
        )
        BottomBarSelectorPill(
            label = stringResource(SubtitleSetting.SIZE.title),
            value = stringResource(sizeLabelRes),
            icon = OwnTVIcon.TEXT_SIZE,
            onClick = onOpenSubtitleStyle,
        )
        if (timingAvailable) {
            BottomBarSelectorPill(
                label = stringResource(R.string.player_subtitle_timing),
                value = formatMonoSubDelay(subDelayMs).westernDigits(),
                icon = OwnTVIcon.CLOCK,
                onClick = onOpenTimingSync,
            )
        }
        if (onOpenAddSubtitles != null) {
            BottomBarSelectorPill(
                label = stringResource(R.string.player_search_subtitles),
                value = stringResource(R.string.player_add_subtitles),
                icon = OwnTVIcon.SEARCH,
                onClick = onOpenAddSubtitles,
            )
        }
    }
}

@Composable
private fun SubtitleLanguagesPopover(
    tracks: List<TrackOption>,
    initialFocus: FocusRequester,
    onOff: () -> Unit,
    onPick: (TrackOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedIdx = tracks.indexOfFirst { it.selected }
    UpwardTrackPopover(
        title = stringResource(R.string.player_tool_subtitles).uppercase(),
        initialFocus = initialFocus,
        onDismiss = onDismiss,
    ) {
        PopoverOptionRow(
            text = stringResource(R.string.common_off),
            checked = selectedIdx < 0,
            onClick = onOff,
            modifier = if (selectedIdx < 0) Modifier.focusRequester(initialFocus) else Modifier,
        )
        tracks.forEachIndexed { idx, track ->
            val label = if (!track.image) track.displayLabel()
            else stringResource(R.string.player_image_track, track.displayLabel())
            PopoverOptionRow(
                text = label.westernDigits(),
                checked = track.selected,
                onClick = { onPick(track) },
                modifier = if (idx == selectedIdx) Modifier.focusRequester(initialFocus) else Modifier,
            )
        }
    }
}

/**
 * Prime-style horizontal Audio Bottom Bar.
 * Pills: Audio languages · Volume · Audio sync (when available).
 */
@Composable
internal fun AudioBottomBar(
    player: PlaybackEngine,
    volume: Int,
    audioDelayMs: Int,
    tunneled: Boolean,
    onOpenVolume: () -> Unit,
    onOpenTimingSync: () -> Unit,
    onDismiss: () -> Unit,
) {
    var audioTracks by remember { mutableStateOf(player.audioTracks()) }
    var languagesOpen by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        repeat(TRACK_POLL_LIMIT) {
            if (audioTracks.isNotEmpty()) return@LaunchedEffect
            delay(TRACK_POLL_INTERVAL_MS)
            audioTracks = player.audioTracks()
        }
    }

    val activeTrack = audioTracks.firstOrNull { it.selected }
    val initialFocus = remember { FocusRequester() }
    val popoverFocus = remember { FocusRequester() }
    LaunchedEffect(languagesOpen) {
        if (!languagesOpen) {
            repeat(6) {
                withFrameNanos { }
                if (runCatching { initialFocus.requestFocus() }.getOrDefault(false)) return@LaunchedEffect
                delay(30)
            }
        }
    }

    BackHandler { if (languagesOpen) languagesOpen = false else onDismiss() }
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing

    OwnTVPopup(onDismissRequest = onDismiss, stageLayout = true, stageScaled = false) {
        Box(Modifier.fillMaxSize().longPressMenuGuard()) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .background(shelfBottomScrimBrush(palette))
                    .padding(
                        start = spacing.tvSafeHorizontal,
                        end = spacing.tvSafeHorizontal,
                        top = 40.dp,
                        bottom = spacing.tvSafeVertical,
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (languagesOpen) {
                    AudioLanguagesPopover(
                        tracks = audioTracks,
                        initialFocus = popoverFocus,
                        onPick = { track ->
                            player.selectAudio(track.id)
                            audioTracks = player.audioTracks()
                            languagesOpen = false
                        },
                        onDismiss = { languagesOpen = false },
                    )
                }
                AudioPillRow(
                    activeTrack = activeTrack,
                    languagesOpen = languagesOpen,
                    volume = volume,
                    showAudioSync = !tunneled && player.audioDelayAvailable(),
                    audioDelayMs = audioDelayMs,
                    initialFocus = initialFocus,
                    onToggleLanguages = { if (audioTracks.isNotEmpty()) languagesOpen = !languagesOpen },
                    onOpenVolume = onOpenVolume,
                    onOpenTimingSync = onOpenTimingSync,
                )
            }
        }
    }
}

@Composable
private fun AudioPillRow(
    activeTrack: TrackOption?,
    languagesOpen: Boolean,
    volume: Int,
    showAudioSync: Boolean,
    audioDelayMs: Int,
    initialFocus: FocusRequester,
    onToggleLanguages: () -> Unit,
    onOpenVolume: () -> Unit,
    onOpenTimingSync: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().trapAllFocusExit().focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BottomBarSelectorPill(
            label = stringResource(R.string.player_audio_languages),
            value = activeTrack?.displayLabel()?.westernDigits()
                ?: stringResource(R.string.player_no_tracks),
            icon = OwnTVIcon.AUDIO,
            expanded = languagesOpen,
            modifier = Modifier.focusRequester(initialFocus),
            onClick = onToggleLanguages,
        )
        BottomBarSelectorPill(
            label = stringResource(R.string.player_tool_volume),
            value = stringResource(R.string.player_percent, volume).westernDigits(),
            icon = volumeIcon(volume),
            onClick = onOpenVolume,
        )
        if (showAudioSync) {
            BottomBarSelectorPill(
                label = stringResource(R.string.player_audio_sync),
                value = formatMonoAudioDelayLabel(audioDelayMs).westernDigits(),
                icon = OwnTVIcon.CLOCK,
                onClick = onOpenTimingSync,
            )
        }
    }
}

@Composable
private fun AudioLanguagesPopover(
    tracks: List<TrackOption>,
    initialFocus: FocusRequester,
    onPick: (TrackOption) -> Unit,
    onDismiss: () -> Unit,
) {
    val selectedIdx = tracks.indexOfFirst { it.selected }.coerceAtLeast(0)
    UpwardTrackPopover(
        title = stringResource(R.string.player_audio_languages).uppercase(),
        initialFocus = initialFocus,
        onDismiss = onDismiss,
    ) {
        tracks.forEachIndexed { idx, track ->
            PopoverOptionRow(
                text = track.displayLabel().westernDigits(),
                checked = track.selected,
                onClick = { onPick(track) },
                modifier = if (idx == selectedIdx) Modifier.focusRequester(initialFocus) else Modifier,
            )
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
private fun formatMonoAudioDelayLabel(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_delay_zero)
    ms > 0 -> stringResource(R.string.player_delay_positive, ms)
    else -> stringResource(R.string.player_delay_negative, ms)
}
