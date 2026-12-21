package tv.own.owntv.ui.components.mono.player

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private const val SEEK_STEP_MS = 10_000L
private const val POSITION_TICK_MS = 500L

/** Elapsed time, the bar and the length, left to right in every language like media time itself. */
@Composable
internal fun PlayerSeekRow(playback: MonoPlayback) {
    val spacing = MonoThemeTokens.spacing
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedMs by remember { mutableLongStateOf(0L) }
    LaunchedEffect(playback) {
        while (true) {
            positionMs = playback.positionMs()
            durationMs = playback.durationMs()
            bufferedMs = playback.bufferedMs()
            delay(POSITION_TICK_MS)
        }
    }
    val seek = { step: Long ->
        val target = (playback.positionMs() + step).coerceIn(0L, (durationMs - 1_000L).coerceAtLeast(0L))
        playback.seekTo(target)
        positionMs = target
    }
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            PlayerTime(formatTimestamp(positionMs))
            PlayerSeekBar(positionMs, durationMs, bufferedMs, seek, Modifier.weight(1f))
            PlayerTime(formatTimestamp(durationMs))
        }
    }
}

@Composable
private fun PlayerTime(text: String) {
    MonoText(text.westernDigits(), style = MonoThemeTokens.typography.meta, color = VideoChrome.Ink, maxLines = 1)
}

/** The track: buffered ahead in a soft tint, played in the accent; focused it thickens and ◀ ▶ seek 10 s. */
@Composable
private fun PlayerSeekBar(positionMs: Long, durationMs: Long, bufferedMs: Long, onSeek: (Long) -> Unit, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val played = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs).coerceIn(played, 1f) else played
    Box(
        modifier.height(24.dp)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionLeft -> { onSeek(-SEEK_STEP_MS); true }
                    Key.DirectionRight -> { onSeek(SEEK_STEP_MS); true }
                    else -> false
                }
            }
            .focusable(interactionSource = interaction),
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = Modifier.fillMaxWidth().height(if (focused) 8.dp else 4.dp).clip(CircleShape)
        Box(track.background(VideoChrome.Ink.copy(alpha = if (focused) 0.35f else 0.22f))) {
            Box(Modifier.fillMaxWidth(buffered).fillMaxHeight().background(VideoChrome.Ink.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxWidth(played).fillMaxHeight().background(if (focused) colors.focusFill else colors.accent))
        }
    }
}

/**
 * One picker as a side panel: its rows, the chosen one checked and focused first. Subtitles start with
 * Off. Choosing calls the host and closes; Back closes. [onClosed] returns focus to the button.
 */
@Composable
internal fun PlayerTrackPanel(panel: PlayerPanel, tracks: MonoPlayerTracks, callbacks: MonoPlayerCallbacks, onClosed: () -> Unit) {
    val choice = when (panel) {
        PlayerPanel.SUBTITLES -> tracks.subtitles
        PlayerPanel.AUDIO -> tracks.audio
        PlayerPanel.QUALITY -> tracks.quality
    } ?: return
    val title = when (panel) {
        PlayerPanel.SUBTITLES -> R.string.player_tool_subtitles
        PlayerPanel.AUDIO -> R.string.player_tool_audio
        PlayerPanel.QUALITY -> R.string.player_tool_quality
    }
    val pick: (String?) -> Unit = { id ->
        when (panel) {
            PlayerPanel.SUBTITLES -> callbacks.onSubtitle(id)
            PlayerPanel.AUDIO -> id?.let(callbacks.onAudio)
            PlayerPanel.QUALITY -> id?.let(callbacks.onQuality)
        }
        onClosed()
    }
    val focusChosen = remember { FocusRequester() }
    MonoSidePanelHost(title = stringResource(title), onBack = onClosed, initialFocus = focusChosen) {
        if (panel == PlayerPanel.SUBTITLES) {
            val off = choice.selectedId == null
            MonoSidePanelItem(
                text = stringResource(R.string.common_off), onClick = { pick(null) }, checked = off,
                modifier = if (off) Modifier.focusRequester(focusChosen) else Modifier,
            )
        }
        choice.options.forEach { option ->
            val chosen = option.id == choice.selectedId
            MonoSidePanelItem(
                text = option.label.westernDigits(),
                onClick = { pick(option.id) },
                value = option.detail,
                checked = chosen,
                modifier = if (chosen) Modifier.focusRequester(focusChosen) else Modifier,
            )
        }
    }
}
