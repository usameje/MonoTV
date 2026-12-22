package tv.own.owntv.player

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import tv.own.owntv.features.live.mono.LivePreviewPolicy
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Why a live channel shows no picture in full screen: the preview's own short line, fixed texts only. The
 * engine's technical words stay in the error log, where they can also name the channel.
 */
@Composable
internal fun LiveFailureLine(failure: PlaybackFailure?, reason: PlayerFailureReason?) {
    MonoText(
        text = stringResource(LivePreviewPolicy.failed(failure, reason).text),
        style = MonoThemeTokens.typography.title,
        // Over the player's black, whatever the theme.
        color = Color.White,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
        textAlign = TextAlign.Center,
        modifier = Modifier.fillMaxWidth(0.8f),
    )
}
