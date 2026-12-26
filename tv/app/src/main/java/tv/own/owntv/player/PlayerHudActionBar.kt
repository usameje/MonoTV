package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private val ACTION_HEIGHT = 44.dp
private val PLAY_BUTTON_SIZE = 46.dp
private val ACTION_ICON_SIZE = 20.dp
private val LIVE_RED = Color(0xFFEF4444)

/**
 * Frameless icon-only action (Play/Pause): completely borderless and transparent when unfocused;
 * lights up as a crisp circular [MonoThemeTokens.colors.focusFill] pill on D-pad focus.
 */
@Composable
internal fun HudIconAction(
    icon: OwnTVIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(PLAY_BUTTON_SIZE)
            .clip(CircleShape)
            .background(if (focused) colors.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (focused) colors.onFocus else VideoChrome.Ink
        OwnTVIcon(icon, tint = ink, filled = filled, modifier = Modifier.size(22.dp))
    }
}

/**
 * Frameless text+icon HUD action: zero background, box, or border when unfocused; ONLY the focused
 * item lights up with crisp high-contrast [MonoThemeTokens.colors.focusFill] / `onFocus`.
 * Zero animated width/padding/layout on focus.
 */
@Composable
internal fun HudTextAction(
    label: String,
    icon: OwnTVIcon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeTint: Color? = null,
    filledIcon: Boolean = false,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = when {
        focused -> colors.onFocus
        activeTint != null -> activeTint
        else -> VideoChrome.Ink.copy(alpha = 0.88f)
    }
    Row(
        modifier = modifier
            .height(ACTION_HEIGHT)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) colors.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        if (icon != null) {
            OwnTVIcon(icon, tint = ink, filled = filledIcon, modifier = Modifier.size(ACTION_ICON_SIZE))
        }
        MonoText(
            text = label,
            style = MonoThemeTokens.typography.button.copy(
                fontWeight = if (focused) FontWeight.SemiBold else FontWeight.Medium,
            ),
            color = ink,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}

/** Non-focusable quiet cue on the right side of the action row (e.g. "⌄ On Now" or Direction B clock). */
@Composable
internal fun HudQuietCue(
    text: String,
    icon: OwnTVIcon? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        if (icon != null) {
            OwnTVIcon(icon, tint = VideoChrome.InkMuted, modifier = Modifier.size(16.dp))
        }
        MonoText(
            text = text,
            style = MonoThemeTokens.typography.label,
            color = VideoChrome.InkMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textDirection = TextDirection.Content,
        )
    }
}

/**
 * VOD primary action row (5–6 D-pad stops):
 * Play/Pause · Episodes (or Start over) · Audio & Subtitles · Speed · [Next Episode] ··· More
 */
@Composable
internal fun VodActionRow(
    isPlaying: Boolean,
    playFocus: FocusRequester,
    isSeries: Boolean,
    hasNextEpisode: Boolean,
    speedLabel: String,
    speedActive: Boolean,
    showBottomClock: Boolean,
    onTogglePlay: () -> Unit,
    onEpisodesOrRestart: () -> Unit,
    onAudioSubtitles: () -> Unit,
    onSpeed: () -> Unit,
    onNextEpisode: () -> Unit,
    onMore: () -> Unit,
) {
    val colors = MonoThemeTokens.colors
    Row(
        modifier = Modifier.fillMaxWidth().focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HudIconAction(
            icon = if (isPlaying) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
            onClick = onTogglePlay,
            modifier = Modifier.focusRequester(playFocus),
        )
        HudTextAction(
            label = stringResource(if (isSeries) R.string.content_episodes else R.string.common_start_over),
            icon = if (isSeries) OwnTVIcon.SERIES else OwnTVIcon.REFRESH,
            onClick = onEpisodesOrRestart,
        )
        HudTextAction(
            label = stringResource(R.string.player_audio_and_subtitles),
            icon = OwnTVIcon.SUBTITLE,
            onClick = onAudioSubtitles,
        )
        HudTextAction(
            label = speedLabel.westernDigits(),
            icon = OwnTVIcon.CLOCK,
            activeTint = colors.accent.takeIf { speedActive },
            onClick = onSpeed,
        )
        if (hasNextEpisode) {
            HudTextAction(
                label = stringResource(R.string.content_action_next_episode),
                icon = OwnTVIcon.SKIP_NEXT,
                onClick = onNextEpisode,
            )
        }
        Spacer(Modifier.weight(1f))
        if (showBottomClock) {
            HudInlineClock()
        }
        HudTextAction(
            label = stringResource(R.string.common_nav_more),
            icon = OwnTVIcon.MORE,
            onClick = onMore,
        )
    }
}

/**
 * Live TV primary action row (5–6 D-pad stops):
 * Play/Pause · [Go Live] · Channels · Guide/Archive · Audio & Subtitles · Record/Multiview · [⌄ On Now] · More
 */
@Composable
internal fun LiveActionRow(
    isPlaying: Boolean,
    playFocus: FocusRequester,
    behindLive: Boolean,
    onTogglePlay: () -> Unit,
    onGoToLive: (() -> Unit)?,
    onChannels: (() -> Unit)?,
    onGuideOrArchive: (() -> Unit)?,
    archiveLabel: Boolean,
    onAudioSubtitles: () -> Unit,
    onRecordThis: (() -> Unit)?,
    recordingThis: Boolean,
    onMultiview: (() -> Unit)?,
    onMore: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth().focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        HudIconAction(
            icon = if (isPlaying) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
            onClick = onTogglePlay,
            modifier = Modifier.focusRequester(playFocus),
        )
        if (behindLive && onGoToLive != null) {
            HudTextAction(
                label = stringResource(R.string.player_go_live),
                icon = OwnTVIcon.LIVE_DOT,
                activeTint = LIVE_RED,
                filledIcon = true,
                onClick = onGoToLive,
            )
        }
        if (onChannels != null) {
            HudTextAction(
                label = stringResource(R.string.content_channel_overlay_title),
                icon = OwnTVIcon.LIST,
                onClick = onChannels,
            )
        }
        if (onGuideOrArchive != null) {
            HudTextAction(
                label = stringResource(if (archiveLabel) R.string.content_channel_archive else R.string.settings_seg_guide),
                icon = if (archiveLabel) OwnTVIcon.CATCHUP else OwnTVIcon.EPG,
                onClick = onGuideOrArchive,
            )
        }
        HudTextAction(
            label = stringResource(R.string.player_audio_and_subtitles),
            icon = OwnTVIcon.SUBTITLE,
            onClick = onAudioSubtitles,
        )
        LiveSecondaryAction(onRecordThis, recordingThis, onMultiview)
        Spacer(Modifier.weight(1f))
        if (onChannels != null) {
            HudQuietCue(text = stringResource(R.string.home_row_on_now), icon = OwnTVIcon.CHEVRON_DOWN)
        }
        HudTextAction(
            label = stringResource(R.string.common_nav_more),
            icon = OwnTVIcon.MORE,
            onClick = onMore,
        )
    }
}

@Composable
private fun LiveSecondaryAction(
    onRecordThis: (() -> Unit)?,
    recordingThis: Boolean,
    onMultiview: (() -> Unit)?,
) {
    when {
        onRecordThis != null -> HudTextAction(
            label = stringResource(if (recordingThis) R.string.recording_stop else R.string.recording_record),
            icon = if (recordingThis) OwnTVIcon.REC_STOP else OwnTVIcon.REC,
            activeTint = LIVE_RED.takeIf { recordingThis },
            onClick = onRecordThis,
        )
        onMultiview != null -> HudTextAction(
            label = stringResource(R.string.multiview_button),
            icon = OwnTVIcon.MULTIVIEW,
            onClick = onMultiview,
        )
    }
}
