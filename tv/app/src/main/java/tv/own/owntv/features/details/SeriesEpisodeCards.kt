package tv.own.owntv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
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
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.monoFocusBorder
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.format.rememberAirDateFormatter
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

internal const val EPISODE_STILL_GRID_SIZE = "w780"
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

/** 16:9 episode tile with still image, episode badge, watched checkmark, and progress bar. */
@Composable
internal fun EpisodeLandscapeCard(
    episodeNumber: Int,
    title: String,
    metaLine: String,
    stillUrl: String?,
    watched: Boolean,
    progress: Float?,
    width: Dp,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val artworkHeight = width * (9f / 16f)
    FocusableCard(
        onClick = onClick,
        width = width,
        artworkHeight = artworkHeight,
        modifier = modifier,
        onLongClick = onLongClick,
        caption = { focused ->
            Spacer(Modifier.height(spacing.sm))
            MonoText(
                text = title,
                style = typography.cardTitle,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (metaLine.isNotBlank()) {
                MonoText(
                    text = metaLine,
                    style = typography.meta,
                    color = colors.onSurfaceMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        },
    ) {
        EpisodeStillArtwork(episodeNumber, stillUrl, watched, progress)
    }
}

/** Full-width Mono episode list row with 16:9 still, numbered title, metadata, and plot. */
@Composable
internal fun EpisodeListCard(
    episodeNumber: Int,
    title: String,
    metaLine: String,
    plot: String?,
    stillUrl: String?,
    watched: Boolean,
    progress: Float?,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    val typography = MonoThemeTokens.typography
    val numbered = stringResource(
        R.string.content_episode_numbered,
        localizedInteger(episodeNumber, grouping = false),
        title,
    )
    Row(
        modifier
            .fillMaxWidth()
            .zIndex(if (focused) 1f else 0f)
            .background(if (focused) colors.surfaceVariant else colors.surface, shapes.card)
            .monoFocusBorder(focused, shapes.card, colors.accent)
            .combinedClickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
                onLongClick = onLongClick,
            )
            .padding(spacing.md),
        horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(192.dp, 108.dp).clip(shapes.medium)) {
            EpisodeStillArtwork(episodeNumber, stillUrl, watched, progress)
        }
        EpisodeListTextBlock(numbered, metaLine, plot, Modifier.weight(1f))
    }
}

@Composable
private fun EpisodeListTextBlock(
    numbered: String,
    metaLine: String,
    plot: String?,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(modifier, verticalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.xs)) {
        MonoText(
            text = numbered, style = typography.heading, color = colors.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        if (metaLine.isNotBlank()) {
            MonoText(
                text = metaLine, style = typography.meta, color = colors.onSurfaceMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        if (!plot.isNullOrBlank()) {
            MonoText(
                text = plot, style = typography.body, color = colors.onSurfaceMuted,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun EpisodeStillArtwork(
    episodeNumber: Int,
    stillUrl: String?,
    watched: Boolean,
    progress: Float?,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    var imageFailed by remember(stillUrl) { mutableStateOf(false) }
    Box(Modifier.fillMaxSize().clip(shapes.card).background(colors.surfaceVariant)) {
        if (!stillUrl.isNullOrBlank() && !imageFailed) {
            AsyncImage(
                model = stillUrl, contentDescription = null, contentScale = ContentScale.Crop,
                onError = { imageFailed = true }, modifier = Modifier.fillMaxSize(),
            )
        } else {
            OwnTVIcon(OwnTVIcon.SERIES, colors.onSurfaceMuted, Modifier.size(32.dp).align(Alignment.Center))
        }
        EpisodeStillOverlays(episodeNumber, watched, progress)
    }
}

@Composable
private fun BoxScope.EpisodeStillOverlays(
    episodeNumber: Int,
    watched: Boolean,
    progress: Float?,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val shapes = MonoThemeTokens.shapes
    Box(
        Modifier.align(Alignment.TopStart).padding(spacing.xs)
            .background(colors.scrim, shapes.small).padding(horizontal = spacing.sm, vertical = 2.dp),
    ) {
        MonoText(
            text = localizedInteger(episodeNumber, grouping = false).westernDigits(),
            style = MonoThemeTokens.typography.meta, color = colors.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
    if (watched) {
        Box(
            Modifier.align(Alignment.TopEnd).padding(spacing.xs).size(22.dp)
                .background(colors.accent, shapes.pill),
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
