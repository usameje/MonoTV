package tv.own.owntv.player

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelSection
import tv.own.owntv.ui.shared.format.westernDigits

/** Callbacks and live state for the grouped `More Options` side panel (100% IPTV/VOD parity). */
internal data class MorePanelArgs(
    val player: PlaybackEngine,
    val zoomMode: ZoomMode,
    val speed: Double,
    val volume: Int,
    val hasSources: Boolean,
    val backendToggleLabel: String?,
    val backendToggleActive: Boolean,
    val infoOn: Boolean,
    val favorite: Boolean,
    val recordingThis: Boolean,
    val otherChannelsCount: Int,
    val onToggleBackend: (() -> Unit)?,
    val onOpenDialog: (HudDialog) -> Unit,
    val onPip: (() -> Unit)?,
    val onAudioMode: (() -> Unit)?,
    val onMultiview: (() -> Unit)?,
    val onRecordThis: (() -> Unit)?,
    val onToggleFavorite: (() -> Unit)?,
    val onPreviousChannel: (() -> Unit)?,
    val onOtherChannels: (() -> Unit)?,
    val onToggleInfo: () -> Unit,
    val onReport: () -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * End-anchored `More Options` MonoSidePanel cleanly grouped into Picture & Sound, Playback Modes,
 * and Diagnostics — including the temporary live A/B `HUD layout` switcher.
 */
@Composable
internal fun PlayerMorePanel(args: MorePanelArgs) {
    val firstFocus = remember { FocusRequester() }
    val qualities by args.player.videoQualities.collectAsStateWithLifecycle()
    val qualityPick by args.player.videoQualityPick.collectAsStateWithLifecycle()
    val sleepTimer = koinInject<SleepTimer>()
    val sleepLeft by sleepTimer.remainingMs.collectAsStateWithLifecycle()
    val layout = PlayerHudSessionLayout.current

    MonoSidePanelHost(
        title = stringResource(R.string.browse_more_options),
        onBack = args.onDismiss,
        initialFocus = firstFocus,
    ) {
        MonoSidePanelSection(stringResource(R.string.player_more_picture_sound).uppercase())
        var assignedFirst = false
        fun firstMod(): Modifier = if (!assignedFirst) { assignedFirst = true; Modifier.focusRequester(firstFocus) } else Modifier

        if (qualities.isNotEmpty()) {
            val qualValue = qualityPick?.let { stringResource(R.string.settings_video_quality_lines, it) }
                ?: stringResource(R.string.settings_auto)
            MonoSidePanelItem(
                text = stringResource(R.string.player_tool_quality),
                icon = OwnTVIcon.QUALITY,
                value = qualValue.westernDigits(),
                opens = true,
                modifier = firstMod(),
                onClick = { args.onOpenDialog(HudDialog.QUALITY) },
            )
        }
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_aspect),
            icon = OwnTVIcon.ASPECT,
            value = stringResource(args.zoomMode.labelRes).westernDigits(),
            opens = true,
            modifier = firstMod(),
            onClick = { args.onOpenDialog(HudDialog.ZOOM) },
        )
        if (args.onToggleBackend != null && args.backendToggleLabel != null) {
            MonoSidePanelItem(
                text = stringResource(R.string.player_tool_engine),
                icon = OwnTVIcon.SWAP,
                value = args.backendToggleLabel,
                modifier = firstMod(),
                onClick = { args.onToggleBackend.invoke(); args.onDismiss() },
            )
        }
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_speed),
            icon = OwnTVIcon.CLOCK,
            value = formatSpeed(args.speed).westernDigits(),
            opens = true,
            onClick = { args.onOpenDialog(HudDialog.SPEED) },
        )
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_volume),
            icon = volumeIcon(args.volume),
            value = stringResource(R.string.player_percent, args.volume).westernDigits(),
            opens = true,
            onClick = { args.onOpenDialog(HudDialog.VOLUME) },
        )

        MorePlaybackModesSection(args, sleepLeft)
        MoreDiagnosticsSection(args, layout)
    }
}

@Composable
private fun MorePlaybackModesSection(args: MorePanelArgs, sleepLeftMs: Long?) {
    MonoSidePanelSection(stringResource(R.string.player_more_playback).uppercase())
    val sleepValue = sleepLeftMs?.let {
        stringResource(R.string.player_duration_minutes, SleepTimer.minutesLeft(it)).westernDigits()
    } ?: stringResource(R.string.common_off)
    MonoSidePanelItem(
        text = stringResource(R.string.player_sleep_timer),
        icon = OwnTVIcon.BEDTIME,
        value = sleepValue,
        opens = true,
        onClick = { args.onOpenDialog(HudDialog.SLEEP_TIMER) },
    )
    if (args.onAudioMode != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_audio_only),
            icon = OwnTVIcon.HEADPHONES,
            onClick = { args.onDismiss(); args.onAudioMode.invoke() },
        )
    }
    if (args.onPip != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_mini),
            icon = OwnTVIcon.PIP,
            onClick = { args.onDismiss(); args.onPip.invoke() },
        )
    }
    if (args.hasSources) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_sources),
            icon = OwnTVIcon.PLAYLIST,
            opens = true,
            onClick = { args.onOpenDialog(HudDialog.SOURCES) },
        )
    }
    if (args.onPreviousChannel != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_previous_channel),
            icon = OwnTVIcon.HISTORY,
            onClick = { args.onDismiss(); args.onPreviousChannel.invoke() },
        )
    }
    if (args.onOtherChannels != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.sports_other_channels_count, args.otherChannelsCount).westernDigits(),
            icon = OwnTVIcon.LIST,
            onClick = { args.onDismiss(); args.onOtherChannels.invoke() },
        )
    }
    if (args.onMultiview != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.multiview_button),
            icon = OwnTVIcon.MULTIVIEW,
            onClick = { args.onDismiss(); args.onMultiview.invoke() },
        )
    }
    if (args.onRecordThis != null) {
        MonoSidePanelItem(
            text = stringResource(if (args.recordingThis) R.string.recording_stop else R.string.recording_record),
            icon = if (args.recordingThis) OwnTVIcon.REC_STOP else OwnTVIcon.REC,
            onClick = { args.onDismiss(); args.onRecordThis.invoke() },
        )
    }
    if (args.onToggleFavorite != null) {
        MonoSidePanelItem(
            text = stringResource(R.string.player_tool_favorite),
            icon = OwnTVIcon.FAVORITE,
            iconFilled = args.favorite,
            checked = args.favorite,
            onClick = { args.onToggleFavorite.invoke() },
        )
    }
}

@Composable
private fun MoreDiagnosticsSection(args: MorePanelArgs, layout: PlayerHudLayout) {
    MonoSidePanelSection(stringResource(R.string.player_more_diagnostics).uppercase())
    MonoSidePanelItem(
        text = stringResource(R.string.player_stream_info),
        icon = OwnTVIcon.INFO,
        value = stringResource(if (args.infoOn) R.string.common_on else R.string.common_off),
        checked = args.infoOn,
        onClick = { args.onToggleInfo() },
    )
    MonoSidePanelItem(
        text = stringResource(R.string.player_tool_report),
        icon = OwnTVIcon.SHARE,
        onClick = { args.onReport(); args.onDismiss() },
    )
    val layoutLabel = stringResource(
        if (layout == PlayerHudLayout.DIRECTION_A) R.string.player_hud_layout_a else R.string.player_hud_layout_b,
    )
    MonoSidePanelItem(
        text = stringResource(R.string.player_hud_layout),
        icon = OwnTVIcon.LAYERS,
        value = layoutLabel,
        onClick = { PlayerHudSessionLayout.toggle() },
    )
}
