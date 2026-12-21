package tv.own.owntv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import tv.own.owntv.R
import tv.own.owntv.core.content.AirDate
import tv.own.owntv.core.content.EpisodeTitles
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.format.rememberAirDateFormatter
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val EPISODE_STILL_STRIP_SIZE = "w780"
internal const val EPISODE_STILL_LIST_SIZE = "w300"

internal fun episodeStillUrl(
    ep: EpisodeEntity,
    meta: MetadataCacheEntity?,
    series: SeriesEntity,
    size: String,
): String? = MetadataImages.backdrop(meta?.backdropPath, size = size)
    ?: ep.imageUrl?.takeIf { it.isNotBlank() }
    ?: series.backdropUrl?.takeIf { it.isNotBlank() }
    ?: series.posterUrl?.takeIf { it.isNotBlank() }

internal fun cleanEpisodeTitle(
    ep: EpisodeEntity,
    series: SeriesEntity,
    meta: MetadataCacheEntity?,
    tmdbWins: Boolean,
    fallbackTitle: String,
): String {
    val tmdb = meta?.title?.takeIf { it.isNotBlank() }
    val own = EpisodeTitles.clean(ep.name, series.name)?.takeIf { it.isNotBlank() }
    return (if (tmdbWins) tmdb ?: own else own ?: tmdb) ?: fallbackTitle
}

@Composable
internal fun rememberEpisodeAirDate(ep: EpisodeEntity, meta: MetadataCacheEntity?): String? {
    val formatter = rememberAirDateFormatter()
    val ms = AirDate.of(ep.airDateMs, meta?.airDate)
    return ms?.let(formatter)
}

@Composable
internal fun episodeMetaLine(
    aired: String?,
    durationSecs: Int?,
    secondsLeft: Int?,
    watched: Boolean,
): String {
    val sep = stringResource(R.string.content_epg_bits_separator)
    return listOfNotNull(
        aired,
        durationSecs?.let { vodRuntime(it) },
        secondsLeft?.let { stringResource(R.string.home_time_left, vodRuntime(it)) },
        if (watched) stringResource(R.string.content_episode_watched) else null,
    ).joinToString(sep).westernDigits()
}

/**
 * Clean Prime Video 16:9 episode thumbnail card showing only artwork, RTL-safe `S# E#` badge,
 * watched check mark, and playback progress bar.
 */
@Composable
internal fun EpisodeStripCard(
    seasonNumber: Int,
    episodeNumber: Int,
    stillUrl: String?,
    watched: Boolean,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
    /** Shown when there is no [stillUrl] or it does not load. */
    fallbackUrl: String? = null,
) {
    FocusableCard(
        onClick = onClick,
        width = CardSizes.landscapeWidth,
        artworkHeight = CardSizes.landscapeHeight,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = {},
    ) {
        EpisodeStillArtwork(seasonNumber, episodeNumber, listOfNotNull(stillUrl, fallbackUrl).filter { it.isNotBlank() }, watched, progress)
    }
}

@Composable
private fun EpisodeStillArtwork(
    seasonNumber: Int,
    episodeNumber: Int,
    pictures: List<String>,
    watched: Boolean,
    progress: Float?,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    var failed by remember(pictures) { mutableIntStateOf(0) }
    val picture = pictures.getOrNull(failed)
    Box(Modifier.fillMaxSize().clip(shapes.medium).background(colors.surfaceVariant)) {
        if (picture != null) {
            AsyncImage(
                model = picture,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                onError = { failed++ },
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            OwnTVIcon(OwnTVIcon.SERIES, colors.onSurfaceMuted, Modifier.size(32.dp).align(Alignment.Center))
        }
        EpisodeStillOverlays(seasonNumber, episodeNumber, watched, progress)
    }
}

@Composable
private fun BoxScope.EpisodeStillOverlays(
    seasonNumber: Int,
    episodeNumber: Int,
    watched: Boolean,
    progress: Float?,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Box(
        Modifier.align(Alignment.TopStart).padding(spacing.xs)
            .background(colors.scrim, shapes.small)
            .padding(horizontal = spacing.sm, vertical = 2.dp),
    ) {
        MonoText(
            text = formatSeasonEpisodeBadge(seasonNumber, episodeNumber),
            style = MonoThemeTokens.typography.meta,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
    if (watched) {
        Box(
            Modifier.align(Alignment.TopEnd).padding(spacing.xs).size(22.dp)
                .background(colors.accent, shapes.circle),
            contentAlignment = Alignment.Center,
        ) {
            OwnTVIcon(OwnTVIcon.CHECK, colors.onAccent, Modifier.size(14.dp))
        }
    } else if (progress != null && progress > 0f) {
        DetailsProgressBar(
            progress = progress,
            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth()
                .padding(horizontal = spacing.sm, vertical = spacing.xs),
        )
    }
}
