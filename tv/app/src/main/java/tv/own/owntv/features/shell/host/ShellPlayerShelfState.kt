package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.player.HudEpisodeItem
import tv.own.owntv.player.HudLiveChannelItem
import tv.own.owntv.player.MediaMeta

/**
 * Projects existing [SeriesViewModel.episodes] + [SeriesViewModel.episodeProgress] into
 * lightweight [HudEpisodeItem] cards for the VOD bottom peek & expanded shelf (zero new DB queries).
 */
@Composable
internal fun rememberHudEpisodes(
    isSeries: Boolean,
    seriesVm: SeriesViewModel,
    currentMeta: MediaMeta,
): Pair<List<HudEpisodeItem>, Map<Long, EpisodeEntity>> {
    if (!isSeries) return emptyList<HudEpisodeItem>() to emptyMap()
    val rawEpisodes by seriesVm.episodes.collectAsStateWithLifecycle()
    val progress by seriesVm.episodeProgress.collectAsStateWithLifecycle()
    val openedSeries by seriesVm.openedSeries.collectAsStateWithLifecycle()
    val fallbackArt = openedSeries?.backdropUrl ?: openedSeries?.posterUrl
    return remember(rawEpisodes, progress, currentMeta.seasonNumber, currentMeta.episodeNumber, fallbackArt) {
        val byId = rawEpisodes.associateBy { it.id }
        val items = rawEpisodes.map { ep ->
            val playing = ep.seasonNumber == currentMeta.seasonNumber && ep.episodeNumber == currentMeta.episodeNumber
            HudEpisodeItem(
                id = ep.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                title = ep.name,
                artworkUrl = ep.imageUrl ?: fallbackArt,
                progressFraction = episodeProgressFraction(progress[ep.id]),
                playing = playing,
            )
        }
        items to byId
    }
}

private fun episodeProgressFraction(p: PlaybackProgressEntity?): Float? {
    if (p == null || p.durationMs <= 0L) return null
    return (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f)
}

/**
 * Projects existing [LiveViewModel.zapChannels] + shared [nowPlaying] EPG cache into lightweight
 * [HudLiveChannelItem] cards for the Live TV `On now` bottom peek & expanded shelf.
 */
@Composable
internal fun rememberHudLiveChannels(
    isLive: Boolean,
    zapChannels: List<ChannelEntity>,
    playingChannelId: Long?,
    nowPlaying: Map<Long, String>,
): Pair<List<HudLiveChannelItem>, Map<Long, ChannelEntity>> {
    if (!isLive || zapChannels.size <= 1) return emptyList<HudLiveChannelItem>() to emptyMap()
    val names = LocalChannelNames.current
    return remember(zapChannels, playingChannelId, nowPlaying, names) {
        val byId = zapChannels.associateBy { it.id }
        val items = zapChannels.map { ch ->
            HudLiveChannelItem(
                id = ch.id,
                name = names.of(ch).name,
                logoUrl = ch.logoUrl,
                programmeTitle = nowPlaying[ch.id],
                playing = ch.id == playingChannelId,
            )
        }
        items to byId
    }
}
