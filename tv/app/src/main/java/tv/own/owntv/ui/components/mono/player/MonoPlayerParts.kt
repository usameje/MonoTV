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
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Constraints
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import tv.own.owntv.ui.components.formatTimestamp
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.VideoChrome

private const val POSITION_TICK_MS = 500L

/**
 * Elapsed time, the bar and the length, left to right in every language like media time itself. While a
 * seek is pending ([targetMs], from [SeekScrubber]) the bar and the elapsed time show the target, and the
 * target time floats above its point on the bar, drawn outside the row so nothing moves.
 */
@Composable
internal fun PlayerSeekRow(playback: MonoPlayback, targetMs: Long?, barModifier: Modifier, onFocused: (Boolean) -> Unit) {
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
    val shownMs = targetMs ?: positionMs
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing.md)) {
            PlayerTime(formatTimestamp(shownMs))
            PlayerSeekBar(shownMs, durationMs, bufferedMs, targetMs != null, onFocused, barModifier.weight(1f))
            PlayerTime(formatTimestamp(durationMs))
        }
    }
}

@Composable
private fun PlayerTime(text: String) {
    MonoText(text.westernDigits(), style = MonoThemeTokens.typography.meta, color = VideoChrome.Ink, maxLines = 1)
}

/** The track: buffered ahead in a soft tint, played in the accent; focused it thickens. Keys are the controls' ([SeekScrubber]). */
@Composable
private fun PlayerSeekBar(positionMs: Long, durationMs: Long, bufferedMs: Long, seeking: Boolean, onFocused: (Boolean) -> Unit, modifier: Modifier) {
    val colors = MonoThemeTokens.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    LaunchedEffect(focused) { onFocused(focused) }
    val played = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val buffered = if (durationMs > 0L) (bufferedMs.toFloat() / durationMs).coerceIn(played, 1f) else played
    Box(
        modifier.height(24.dp).focusable(interactionSource = interaction),
        contentAlignment = Alignment.CenterStart,
    ) {
        val track = Modifier.fillMaxWidth().height(if (focused) 8.dp else 4.dp).clip(CircleShape)
        Box(track.background(VideoChrome.Ink.copy(alpha = if (focused) 0.35f else 0.22f))) {
            Box(Modifier.fillMaxWidth(buffered).fillMaxHeight().background(VideoChrome.Ink.copy(alpha = 0.25f)))
            Box(Modifier.fillMaxWidth(played).fillMaxHeight().background(if (focused) colors.focusFill else colors.accent))
        }
        if (seeking) SeekTargetLabel(formatTimestamp(positionMs).westernDigits(), played, Modifier.matchParentSize())
    }
}

/** The target time in a small box above its point on the bar, kept inside the bar's ends; takes no room. */
@Composable
private fun SeekTargetLabel(text: String, fraction: Float, modifier: Modifier) {
    val spacing = MonoThemeTokens.spacing
    val gap = with(LocalDensity.current) { spacing.sm.roundToPx() }
    Layout(
        content = {
            MonoText(
                text,
                modifier = Modifier.background(VideoChrome.Scrim.copy(alpha = 0.85f), MonoThemeTokens.shapes.small)
                    .padding(horizontal = spacing.sm, vertical = spacing.xs),
                style = MonoThemeTokens.typography.label,
                color = VideoChrome.Ink,
                maxLines = 1,
            )
        },
        modifier = modifier,
    ) { measurables, constraints ->
        val label = measurables.first().measure(Constraints())
        layout(constraints.maxWidth, constraints.maxHeight) {
            val x = (constraints.maxWidth * fraction - label.width / 2f).roundToInt()
                .coerceIn(0, (constraints.maxWidth - label.width).coerceAtLeast(0))
            label.place(x, -label.height - gap)
        }
    }
}
