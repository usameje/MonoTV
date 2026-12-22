package tv.own.owntv.ui.components.mono

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import tv.own.owntv.R
import tv.own.owntv.ui.shared.components.MonoTechBadge
import tv.own.owntv.ui.shared.components.PictureProgressBar
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** The bar on a card: full once the item is [finished], wherever it stopped; the real [progress] while in progress; none before. */
internal fun watchedBar(finished: Boolean, progress: Float?): Float? = if (finished) 1f else progress?.takeIf { it > 0f }

/** [watchedBar] at the foot of a card's picture. A finished item is also read out as "Watched". */
@Composable
internal fun WatchedProgress(finished: Boolean, progress: Float?) {
    val bar = watchedBar(finished, progress) ?: return
    val watched = stringResource(R.string.content_episode_watched)
    Box(Modifier.fillMaxSize().semantics { if (finished) contentDescription = watched }) { PictureProgressBar(bar) }
}

/** The episode's code ("S1 E2") on a card's picture: the app's one badge, always in its top start corner and left to right. */
@Composable
internal fun BoxScope.EpisodeCodeBadge(season: Int, episode: Int) {
    MonoTechBadge(
        formatSeasonEpisodeBadge(season, episode),
        Modifier.align(Alignment.TopStart).padding(MonoThemeTokens.spacing.xs),
        onPicture = true,
    )
}
