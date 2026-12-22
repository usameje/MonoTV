package tv.own.owntv.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.features.live.mono.LivePreviewPolicy
import tv.own.owntv.features.live.mono.PreviewNote
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** A live channel that does not play: the reason, and what can be pressed. */
internal class LiveFailure(val note: PreviewNote, val conflict: RecordingConflict?) {
    val button = LiveFailurePolicy.button(note, conflict != null)
}

/** The failure on screen, or null: not live, or no [failure]. */
@Composable
internal fun rememberLiveFailure(live: Boolean, failure: PlaybackFailure?, reason: PlayerFailureReason?): LiveFailure? {
    if (!live || failure == null) return null
    return LiveFailure(LivePreviewPolicy.failed(failure, reason), rememberRecordingConflict(failure))
}

/**
 * Why a live channel shows no picture in full screen, with the preview's own reason texts; the engine's
 * technical words stay in the error log, where they can also name the channel. White on the player's black,
 * whatever the theme. The keys are [PlayerHud]'s.
 */
@Composable
internal fun LiveFailureMessage(
    failure: LiveFailure,
    keysHint: Int?,
    buttonFocus: FocusRequester,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.72f)), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            OwnTVIcon(OwnTVIcon.WARNING, MonoThemeTokens.colors.error, Modifier.size(48.dp))
            Spacer(Modifier.height(spacing.md))
            Line(stringResource(failure.note.text), typography.title.copy(fontWeight = FontWeight.Normal), Color.White)
            Spacer(Modifier.height(spacing.xs))
            val advice = if (failure.conflict != null) R.string.player_recording_conflict else LiveFailurePolicy.advice(failure.note)
            Line(stringResource(advice), typography.body, muted)
            if (keysHint != null) {
                Spacer(Modifier.height(spacing.md))
                Line(stringResource(keysHint), typography.meta, muted)
            }
            FailureButtons(failure, buttonFocus, onRetry, onClose)
        }
    }
}

@Composable
private fun FailureButtons(failure: LiveFailure, focus: FocusRequester, onRetry: () -> Unit, onClose: () -> Unit) {
    if (failure.button == FailureButton.NONE) return
    Spacer(Modifier.height(MonoThemeTokens.spacing.lg))
    val conflict = failure.conflict
    if (conflict == null) {
        PillButton(stringResource(R.string.common_retry), onRetry, Modifier.focusRequester(focus))
        return
    }
    // The recording is kept unless the first button, which says so, is pressed.
    Row(horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.md)) {
        PillButton(stringResource(R.string.player_keep_watching_stop_recording), { conflict.stopAndRetry() }, Modifier.focusRequester(focus))
        PillButton(stringResource(R.string.settings_close), onClose)
    }
}

@Composable
private fun Line(text: String, style: TextStyle, color: Color) = MonoText(
    text = text,
    style = style,
    color = color,
    maxLines = 2,
    overflow = TextOverflow.Ellipsis,
    textAlign = TextAlign.Center,
    modifier = Modifier.fillMaxWidth(0.8f),
)

private val muted = Color.White.copy(alpha = 0.7f)
