package tv.own.owntv.player

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlin.math.abs
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.matchName
import tv.own.owntv.core.live.LiveNames
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.format.localizedDecimal
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val MONO_SPEEDS = listOf(0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0)
private const val MONO_AV_SYNC_STEP_MS = 25
private const val MONO_SUB_DELAY_STEP_MS = 100
private const val MONO_SUB_DELAY_MAX_MS = 60_000

@Composable
internal fun MonoSpeedPanel(current: Double, onSelect: (Double) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val selectedIdx = MONO_SPEEDS.indexOfFirst { abs(it - current) < 0.01 }.coerceAtLeast(0)
    MonoSidePanelHost(title = stringResource(R.string.settings_playback_speed), onBack = onBack, initialFocus = focus) {
        MONO_SPEEDS.forEachIndexed { idx, s ->
            val label = if (s == 1.0) {
                stringResource(R.string.player_speed_normal)
            } else {
                stringResource(R.string.player_speed, localizedDecimal(s))
            }.westernDigits()
            MonoSidePanelItem(
                text = label,
                checked = abs(s - current) < 0.01,
                modifier = if (idx == selectedIdx) Modifier.focusRequester(focus) else Modifier,
                onClick = { onSelect(s) },
            )
        }
    }
}

@Composable
internal fun MonoZoomPanel(current: ZoomMode, onSelect: (ZoomMode) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val selectedIdx = ZoomMode.entries.indexOf(current).coerceAtLeast(0)
    MonoSidePanelHost(title = stringResource(R.string.settings_player_zoom), onBack = onBack, initialFocus = focus) {
        ZoomMode.entries.forEachIndexed { idx, mode ->
            MonoSidePanelItem(
                text = stringResource(mode.labelRes).westernDigits(),
                checked = mode == current,
                modifier = if (idx == selectedIdx) Modifier.focusRequester(focus) else Modifier,
                onClick = { onSelect(mode) },
            )
        }
    }
}

@Composable
internal fun MonoQualityPanel(heights: List<Int>, current: Int?, onSelect: (Int?) -> Unit, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val options: List<Int?> = listOf<Int?>(null) + heights
    val selectedIdx = options.indexOf(current).coerceAtLeast(0)
    MonoSidePanelHost(title = stringResource(R.string.player_tool_quality), onBack = onBack, initialFocus = focus) {
        options.forEachIndexed { idx, h ->
            val label = if (h == null) {
                stringResource(R.string.settings_auto)
            } else {
                stringResource(R.string.settings_video_quality_lines, h).westernDigits()
            }
            MonoSidePanelItem(
                text = label,
                checked = h == current,
                modifier = if (idx == selectedIdx) Modifier.focusRequester(focus) else Modifier,
                onClick = { onSelect(h) },
            )
        }
    }
}

@Composable
internal fun MonoVolumePanel(player: PlaybackEngine, onBack: () -> Unit) {
    val volume by player.volume.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(R.string.player_volume), onBack = onBack, initialFocus = focus) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_volume),
            icon = volumeIcon(volume),
            value = stringResource(R.string.player_percent, volume).westernDigits(),
            modifier = Modifier.focusRequester(focus).onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { if (volume > 0) player.adjustVolumeByUser(-5); true }
                    Key.DirectionRight -> { if (volume < 150) player.adjustVolumeByUser(5); true }
                    else -> false
                }
            },
            onClick = { player.toggleMute() },
        )
        MonoSidePanelItem(
            text = stringResource(if (volume == 0) R.string.player_unmute else R.string.player_mute),
            icon = if (volume == 0) OwnTVIcon.VOLUME_HIGH else OwnTVIcon.VOLUME_MUTE,
            onClick = { player.toggleMute() },
        )
    }
}

@Composable
internal fun MonoSleepTimerPanel(timer: SleepTimer, programmeEndMs: Long?, onBack: () -> Unit) {
    val focus = remember { FocusRequester() }
    val remaining by timer.remainingMs.collectAsStateWithLifecycle()
    val title = remaining?.let {
        stringResource(R.string.player_sleep_timer_remaining, stringResource(R.string.player_duration_minutes, SleepTimer.minutesLeft(it))).westernDigits()
    } ?: stringResource(R.string.player_sleep_timer)
    val running = remember { remaining != null }
    val endKind = remember { timer.itemEndKind() }
    MonoSidePanelHost(title = title, onBack = onBack, initialFocus = focus) {
        if (running) {
            MonoSidePanelItem(
                text = stringResource(R.string.common_off),
                modifier = Modifier.focusRequester(focus),
                onClick = { timer.cancel(); onBack() },
            )
        }
        SleepTimer.CHOICES_MINUTES.forEachIndexed { idx, minutes ->
            MonoSidePanelItem(
                text = stringResource(R.string.player_duration_minutes, minutes).westernDigits(),
                modifier = if (!running && idx == 0) Modifier.focusRequester(focus) else Modifier,
                onClick = { timer.start(minutes * 60_000L); onBack() },
            )
        }
        programmeEndMs?.takeIf { it > System.currentTimeMillis() }?.let { endMs ->
            MonoSidePanelItem(
                text = stringResource(R.string.player_sleep_timer_end_of_programme),
                onClick = { timer.start(endMs - System.currentTimeMillis()); onBack() },
            )
        }
        endKind?.let { kind ->
            val res = if (kind == SleepTimer.EndKind.EPISODE) R.string.player_sleep_timer_end_of_episode else R.string.player_sleep_timer_end_of_movie
            MonoSidePanelItem(text = stringResource(res), onClick = { timer.startUntilItemEnd(); onBack() })
        }
        MonoScreenOffRow()
    }
}

@Composable
private fun MonoScreenOffRow(screenOff: ScreenOff = koinInject()) {
    val toast = rememberInAppToast()
    val unavailable = stringResource(R.string.player_sleep_timer_screen_off_unavailable)
    var allowed by remember { mutableStateOf(screenOff.isAllowed()) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { allowed = screenOff.isAllowed() }
    MonoSidePanelItem(
        text = stringResource(R.string.player_sleep_timer_screen_off),
        checked = allowed,
        onClick = {
            if (allowed) {
                screenOff.revoke()
                allowed = false
            } else {
                runCatching { tv.own.owntv.features.pip.startAsHandOff(screenOff.requestIntent()) { ask.launch(it) } }
                    .onFailure { toast.show(unavailable, kind = ToastKind.ERROR) }
            }
        },
    )
}

@Composable
internal fun MonoSourcesPanel(sources: HudSources, onBack: () -> Unit) {
    val versions by produceState<List<tv.own.owntv.core.live.ChannelVersion>?>(null) { value = sources.load() }
    val list = versions ?: return
    val focus = remember { FocusRequester() }
    val sep = stringResource(R.string.content_epg_bits_separator)
    val focusIdx = list.indexOfFirst { it.channel.id == sources.playingId }.coerceAtLeast(0)
    val names = LocalChannelNames.current
    MonoSidePanelHost(title = stringResource(R.string.player_tool_sources), onBack = onBack, initialFocus = focus) {
        list.forEachIndexed { idx, v ->
            val playing = v.channel.id == sources.playingId
            val sub = listOfNotNull(v.categoryName?.let { LiveNames.read(it).name }, v.playlistName)
                .filter { it.isNotBlank() }.distinct().joinToString(sep).ifEmpty { null }
            val tags = listOfNotNull(v.measured, LiveNames.read(v.channel.matchName).tags.joinToString(sep).ifEmpty { null })
                .joinToString(sep).ifEmpty { null }
            MonoSidePanelItem(
                text = names.of(v.channel).name,
                subtitle = sub,
                value = tags?.westernDigits(),
                checked = playing,
                modifier = if (idx == focusIdx) Modifier.focusRequester(focus) else Modifier,
                onClick = { onBack(); if (!playing) sources.onPick(v.channel) },
            )
        }
        if (list.size <= 1) {
            MonoSidePanelItem(text = stringResource(R.string.player_sources_none), enabled = false, onClick = onBack)
        }
    }
}

@Composable
internal fun MonoTimingSyncPanel(
    player: PlaybackEngine,
    audioDelayMs: Int,
    tunneled: Boolean,
    audioDelayRemembered: Boolean,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    val subDelayMs by player.subDelayMs.collectAsStateWithLifecycle()
    val hasSubTiming = player.subtitleTimingAvailable()
    val hasAudioTiming = !tunneled && player.audioDelayAvailable()
    MonoSidePanelHost(title = stringResource(R.string.player_subtitle_timing), onBack = onBack, initialFocus = focus) {
        var assigned = false
        fun firstMod(): Modifier = if (!assigned) { assigned = true; Modifier.focusRequester(focus) } else Modifier
        if (hasSubTiming) {
            MonoSidePanelSection(stringResource(R.string.player_tool_subtitles).uppercase())
            MonoSidePanelItem(
                text = stringResource(R.string.player_subtitle_timing),
                value = formatMonoSubDelay(subDelayMs).westernDigits(),
                modifier = firstMod().onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val delta = when (e.key) {
                        Key.DirectionLeft -> -MONO_SUB_DELAY_STEP_MS
                        Key.DirectionRight -> MONO_SUB_DELAY_STEP_MS
                        else -> return@onPreviewKeyEvent false
                    }
                    if ((subDelayMs + delta) in -MONO_SUB_DELAY_MAX_MS..MONO_SUB_DELAY_MAX_MS) player.adjustSubtitleDelay(delta)
                    true
                },
                onClick = { player.resetSubtitleDelay() },
            )
        }
        if (tunneled && (audioDelayRemembered || audioDelayMs != 0)) {
            MonoSidePanelSection(stringResource(R.string.player_av_sync).uppercase())
            MonoText(
                text = stringResource(R.string.player_av_sync_tunneled, formatMonoAudioDelay(audioDelayMs)).westernDigits(),
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                textDirection = TextDirection.Content,
            )
        } else if (hasAudioTiming) {
            MonoSidePanelSection(stringResource(R.string.player_av_sync).uppercase())
            MonoSidePanelItem(
                text = stringResource(R.string.player_av_sync),
                value = formatMonoAudioDelay(audioDelayMs).westernDigits(),
                modifier = firstMod().onPreviewKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                    val delta = when (e.key) {
                        Key.DirectionLeft -> -MONO_AV_SYNC_STEP_MS
                        Key.DirectionRight -> MONO_AV_SYNC_STEP_MS
                        else -> return@onPreviewKeyEvent false
                    }
                    if ((audioDelayMs + delta) in -5_000..5_000) player.adjustAudioDelay(delta)
                    true
                },
                onClick = { player.adjustAudioDelay(-audioDelayMs) },
            )
            MonoSidePanelItem(
                text = stringResource(R.string.player_av_sync_remember),
                checked = audioDelayRemembered,
                onClick = { player.toggleRememberAudioDelay() },
            )
        }
    }
}

@Composable
internal fun MonoAddSubtitlesPanel(
    onSearchSubtitles: (() -> Unit)?,
    onSelectLocalSubtitle: (() -> Unit)?,
    onFindSubtitleInFolder: (() -> Unit)?,
    onBack: () -> Unit,
) {
    val focus = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(R.string.player_add_subtitles), onBack = onBack, initialFocus = focus) {
        var assigned = false
        fun firstMod(): Modifier = if (!assigned) { assigned = true; Modifier.focusRequester(focus) } else Modifier
        if (onSearchSubtitles != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.player_search_subtitles),
                icon = OwnTVIcon.SEARCH,
                modifier = firstMod(),
                onClick = onSearchSubtitles,
            )
        }
        if (onSelectLocalSubtitle != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.player_select_local_subtitle),
                icon = OwnTVIcon.FOLDER,
                modifier = firstMod(),
                onClick = onSelectLocalSubtitle,
            )
        }
        if (onFindSubtitleInFolder != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.player_subtitle_find_in_folder),
                icon = OwnTVIcon.FOLDER,
                modifier = firstMod(),
                onClick = onFindSubtitleInFolder,
            )
        }
    }
}

@Composable
private fun formatMonoAudioDelay(ms: Int): String = when {
    ms == 0 -> stringResource(R.string.player_delay_zero)
    ms > 0 -> stringResource(R.string.player_delay_positive, ms)
    else -> stringResource(R.string.player_delay_negative, ms)
}
