package tv.own.owntv.ui.components.mono

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.unit.dp
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.components.PictureProgressBar
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens
import tv.own.owntv.ui.theme.ownTvTween

/** How strongly the scrim covers a finished item's picture. */
private const val WATCHED_DIM = 0.45f

/** What a card shows of an item's progress. */
internal data class WatchedLook(val dimmed: Boolean, val check: Boolean, val progress: Float?)

/**
 * A finished item: the check, no bar, and a dimmed picture that is bright again while the card has focus. One
 * in progress has its bar and is never dimmed; one not started shows nothing.
 */
internal fun watchedLook(finished: Boolean, progress: Float?, focused: Boolean): WatchedLook =
    if (finished) WatchedLook(dimmed = !focused, check = true, progress = null)
    else WatchedLook(dimmed = false, check = false, progress = progress?.takeIf { it > 0f })

/** The marks of [look] over a card's picture. Draw the card's other badges after it: only the picture is dimmed. */
@Composable
internal fun BoxScope.WatchedMarks(look: WatchedLook) {
    val colors = MonoThemeTokens.colors
    val dim by animateFloatAsState(if (look.dimmed) WATCHED_DIM else 0f, ownTvTween(150))
    if (look.check) {
        Box(Modifier.fillMaxSize().drawBehind { drawRect(colors.scrim.copy(alpha = dim)) })
        Box(
            Modifier.align(Alignment.TopEnd).padding(MonoThemeTokens.spacing.xs).size(22.dp)
                .background(colors.accent, MonoThemeTokens.shapes.circle),
            contentAlignment = Alignment.Center,
        ) {
            OwnTVIcon(OwnTVIcon.CHECK, colors.onAccent, Modifier.size(14.dp))
        }
    }
    look.progress?.let { PictureProgressBar(it) }
}

/** The episode's code ("S1 E2") on a card's picture, always in its top start corner and left to right. */
@Composable
internal fun BoxScope.EpisodeCodeBadge(season: Int, episode: Int) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    MonoText(
        formatSeasonEpisodeBadge(season, episode),
        modifier = Modifier.align(Alignment.TopStart).padding(spacing.xs)
            .background(colors.pictureShade.copy(alpha = 0.66f), MonoThemeTokens.shapes.small)
            .padding(horizontal = spacing.sm, vertical = 2.dp),
        style = MonoThemeTokens.typography.meta,
        color = colors.onPicture,
        maxLines = 1,
    )
}
