package tv.own.owntv.player

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.ui.shared.components.MonoFailureMark
import tv.own.owntv.ui.shared.components.MonoQuietChannelName
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/**
 * Why a film or an episode does not play: its title, one headline, one line with the reason and what to do, and
 * Retry, in the card of a live channel's failure. The engine's technical words are only in the error log.
 */
@Composable
internal fun VodFailureMessage(
    player: PlaybackEngine,
    failure: PlaybackFailure,
    reason: PlayerFailureReason?,
    buttonFocus: FocusRequester,
    onRetry: () -> Unit,
    onClose: () -> Unit,
) {
    val meta by player.currentMeta.collectAsStateWithLifecycle()
    val conflict = rememberRecordingConflict(failure)
    val texts = VodFailurePolicy.texts(failure, reason, conflict != null)
    val setting = texts.setting?.let { stringResource(it) }
    FailurePage {
        MonoFailureMark()
        FailedTitle(meta)
        FailureText(
            stringResource(texts.headline),
            if (setting == null) stringResource(texts.line) else stringResource(texts.line, setting),
        )
        FailureButtons(conflict, buttonFocus, onRetry, onClose)
    }
}

/** A film's name; for an episode the show's, and the episode's under it. */
@Composable
private fun ColumnScope.FailedTitle(meta: MediaMeta) {
    val season = meta.seasonNumber
    val number = meta.episodeNumber
    val title = meta.title?.takeIf { it.isNotBlank() } ?: number?.let { stringResource(R.string.player_episode_number, it) } ?: return
    val spacing = MonoThemeTokens.spacing
    Spacer(Modifier.height(spacing.ml))
    if (season == null || number == null) {
        MonoQuietChannelName(title, null)
        return
    }
    meta.subtitle?.takeIf { it.isNotBlank() }?.let {
        MonoQuietChannelName(it, null)
        Spacer(Modifier.height(spacing.xs))
    }
    val style = MonoThemeTokens.typography.meta
    val muted = MonoThemeTokens.colors.onSurfaceMuted
    // Three texts, as in EpisodeTitleLine: in one string the dot goes to the wrong side of the code in Arabic.
    Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        MonoText(formatSeasonEpisodeBadge(season, number), style = style, color = muted, maxLines = 1, textDirection = TextDirection.Ltr)
        MonoText("·", style = style, color = muted, maxLines = 1)
        MonoText(
            title, Modifier.weight(1f, fill = false), style = style, color = muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textDirection = TextDirection.Content,
        )
    }
}
