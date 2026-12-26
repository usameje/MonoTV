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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PLAY_CIRCLE_SIZE = 52.dp
private val ACTION_CIRCLE_SIZE = 46.dp
private val PLAY_ICON_SIZE = 24.dp
private val ACTION_ICON_SIZE = 21.dp
private val AUDIO_HUD_ACTION_HEIGHT = 44.dp
private val AUDIO_HUD_PLAY_SIZE = 46.dp

/** Frameless icon-only action used by [AudioPlayerHud]. */
@Composable
internal fun HudIconAction(
    icon: OwnTVIcon,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Box(
        modifier = modifier
            .size(AUDIO_HUD_PLAY_SIZE)
            .clip(CircleShape)
            .background(if (focused) palette.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        val ink = if (focused) palette.onFocus else palette.ink
        OwnTVIcon(icon, tint = ink, filled = filled, modifier = Modifier.size(22.dp))
    }
}

/** Frameless text+icon action used by [AudioPlayerHud]. */
@Composable
internal fun HudTextAction(
    label: String,
    icon: OwnTVIcon?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    activeTint: Color? = null,
    filledIcon: Boolean = false,
) {
    val palette = PlayerHudTheme.palette
    val spacing = MonoThemeTokens.spacing
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val ink = when {
        focused -> palette.onFocus
        activeTint != null -> activeTint
        else -> palette.ink.copy(alpha = 0.88f)
    }
    Row(
        modifier = modifier
            .height(AUDIO_HUD_ACTION_HEIGHT)
            .clip(MonoThemeTokens.shapes.medium)
            .background(if (focused) palette.focusFill else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        if (icon != null) {
            OwnTVIcon(icon, tint = ink, filled = filledIcon, modifier = Modifier.size(20.dp))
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

/**
 * Circular HUD button matching `MonoTrailerScreen` / `MonoPlayerControls` 1:1: borderless soft
 * light-translucent circle (`MonoThemeTokens.colors.buttonFill`) when unfocused, switching to
 * solid bright `colors.focusFill` with dark `colors.onFocus` ink on focus.
 * Zero layout shift on focus; reports its [caption] while focused for the shared caption slot.
 */
@Composable
internal fun HudCircleIconAction(
    icon: OwnTVIcon,
    caption: String,
    onFocusedCaption: (String) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = ACTION_CIRCLE_SIZE,
    iconSize: Dp = ACTION_ICON_SIZE,
    filled: Boolean = false,
    activeTint: Color? = null,
) {
    val palette = PlayerHudTheme.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused, caption) {
        if (focused) onFocusedCaption(caption)
    }
    val ink = when {
        focused -> palette.onFocus
        activeTint != null -> activeTint
        else -> palette.ink
    }
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(if (focused) palette.focusFill else palette.hudControlSurface)
            .semantics { contentDescription = caption }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        OwnTVIcon(icon, tint = ink, filled = filled, modifier = Modifier.size(iconSize))
    }
}

/**
 * Circular VOD action row directly below the slim white timeline:
 * `Play/Pause` · `Next Ep` (or `Restart`) · `Subtitles (CC)` · `Audio` · `More ⋯`
 * Pressing Down when a shelf is available hides the HUD and expands the shelf.
 */
@Composable
internal fun VodActionRow(
    isPlaying: Boolean,
    playFocus: FocusRequester,
    hasNextEpisode: Boolean,
    onTogglePlay: () -> Unit,
    onNextOrRestart: () -> Unit,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onMore: () -> Unit,
    onOpenShelf: (() -> Unit)?,
) {
    var focusedCaption by remember { mutableStateOf<String?>(null) }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onShelfDownKey(onOpenShelf)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            HudCircleIconAction(
                icon = if (isPlaying) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
                caption = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                onFocusedCaption = { focusedCaption = it },
                onClick = onTogglePlay,
                size = PLAY_CIRCLE_SIZE,
                iconSize = PLAY_ICON_SIZE,
                filled = true,
                modifier = Modifier.focusRequester(playFocus),
            )
            HudCircleIconAction(
                icon = if (hasNextEpisode) OwnTVIcon.SKIP_NEXT else OwnTVIcon.REFRESH,
                caption = stringResource(if (hasNextEpisode) R.string.content_action_next_episode else R.string.common_start_over),
                onFocusedCaption = { focusedCaption = it },
                onClick = onNextOrRestart,
            )
            HudCircleIconAction(
                icon = OwnTVIcon.SUBTITLE,
                caption = stringResource(R.string.player_tool_subtitles),
                onFocusedCaption = { focusedCaption = it },
                onClick = onSubtitles,
            )
            HudCircleIconAction(
                icon = OwnTVIcon.AUDIO,
                caption = stringResource(R.string.player_tool_audio),
                onFocusedCaption = { focusedCaption = it },
                onClick = onAudio,
            )
            HudCircleIconAction(
                icon = OwnTVIcon.MORE,
                caption = stringResource(R.string.common_nav_more),
                onFocusedCaption = { focusedCaption = it },
                onClick = onMore,
            )
            Spacer(Modifier.weight(1f))
            FocusedActionCaption(focusedCaption)
        }
    }
}

/**
 * Circular Live TV action row directly below the slim white timeline:
 * `[Play/Pause (catch-up/timeshift only)]` · `[Go Live]` · `Subtitles (CC)` · `Audio` ·
 * `Guide / Archive` · `[Record / Multiview]` · `More ⋯`
 */
@Composable
internal fun LiveActionRow(
    isPlaying: Boolean,
    showPlayPause: Boolean,
    playFocus: FocusRequester,
    behindLive: Boolean,
    onTogglePlay: () -> Unit,
    onGoToLive: (() -> Unit)?,
    onSubtitles: () -> Unit,
    onAudio: () -> Unit,
    onGuideOrArchive: (() -> Unit)?,
    archiveLabel: Boolean,
    onRecordThis: (() -> Unit)?,
    recordingThis: Boolean,
    onMultiview: (() -> Unit)?,
    onMore: () -> Unit,
    onOpenShelf: (() -> Unit)?,
) {
    var focusedCaption by remember { mutableStateOf<String?>(null) }
    var assignedFirst = false
    fun firstMod(): Modifier = if (!assignedFirst) { assignedFirst = true; Modifier.focusRequester(playFocus) } else Modifier

    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .onShelfDownKey(onOpenShelf)
                .focusGroup(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (showPlayPause) {
                HudCircleIconAction(
                    icon = if (isPlaying) OwnTVIcon.PAUSE else OwnTVIcon.PLAY,
                    caption = stringResource(if (isPlaying) R.string.player_pause else R.string.player_play),
                    onFocusedCaption = { focusedCaption = it },
                    onClick = onTogglePlay,
                    size = PLAY_CIRCLE_SIZE,
                    iconSize = PLAY_ICON_SIZE,
                    filled = true,
                    modifier = firstMod(),
                )
            }
            if (behindLive && onGoToLive != null) {
                HudCircleIconAction(
                    icon = OwnTVIcon.LIVE_DOT,
                    caption = stringResource(R.string.player_go_live),
                    onFocusedCaption = { focusedCaption = it },
                    onClick = onGoToLive,
                    filled = true,
                    activeTint = PlayerHudAccents.LivePulseRed,
                    modifier = firstMod(),
                )
            }
            HudCircleIconAction(
                icon = OwnTVIcon.SUBTITLE,
                caption = stringResource(R.string.player_tool_subtitles),
                onFocusedCaption = { focusedCaption = it },
                onClick = onSubtitles,
                modifier = firstMod(),
            )
            HudCircleIconAction(
                icon = OwnTVIcon.AUDIO,
                caption = stringResource(R.string.player_tool_audio),
                onFocusedCaption = { focusedCaption = it },
                onClick = onAudio,
            )
            if (onGuideOrArchive != null) {
                HudCircleIconAction(
                    icon = if (archiveLabel) OwnTVIcon.CATCHUP else OwnTVIcon.EPG,
                    caption = stringResource(if (archiveLabel) R.string.content_channel_archive else R.string.settings_seg_guide),
                    onFocusedCaption = { focusedCaption = it },
                    onClick = onGuideOrArchive,
                )
            }
            LiveSecondaryIconAction(onRecordThis, recordingThis, onMultiview) { focusedCaption = it }
            HudCircleIconAction(
                icon = OwnTVIcon.MORE,
                caption = stringResource(R.string.common_nav_more),
                onFocusedCaption = { focusedCaption = it },
                onClick = onMore,
            )
            Spacer(Modifier.weight(1f))
            FocusedActionCaption(focusedCaption)
        }
    }
}

@Composable
private fun LiveSecondaryIconAction(
    onRecordThis: (() -> Unit)?,
    recordingThis: Boolean,
    onMultiview: (() -> Unit)?,
    onFocusedCaption: (String) -> Unit,
) {
    when {
        onRecordThis != null -> HudCircleIconAction(
            icon = if (recordingThis) OwnTVIcon.REC_STOP else OwnTVIcon.REC,
            caption = stringResource(if (recordingThis) R.string.recording_stop else R.string.recording_record),
            onFocusedCaption = onFocusedCaption,
            activeTint = PlayerHudAccents.LivePulseRed.takeIf { recordingThis },
            onClick = onRecordThis,
        )
        onMultiview != null -> HudCircleIconAction(
            icon = OwnTVIcon.MULTIVIEW,
            caption = stringResource(R.string.multiview_button),
            onFocusedCaption = onFocusedCaption,
            onClick = onMultiview,
        )
    }
}

@Composable
private fun FocusedActionCaption(caption: String?) {
    if (caption.isNullOrBlank()) return
    MonoText(
        text = caption,
        style = MonoThemeTokens.typography.label.copy(fontWeight = FontWeight.Medium),
        color = PlayerHudTheme.palette.inkSubtle,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        textDirection = TextDirection.Content,
        modifier = Modifier.padding(horizontal = 6.dp),
    )
}

private fun Modifier.onShelfDownKey(onOpenShelf: (() -> Unit)?): Modifier =
    if (onOpenShelf == null) this else onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionDown) {
            onOpenShelf()
            true
        } else false
    }
