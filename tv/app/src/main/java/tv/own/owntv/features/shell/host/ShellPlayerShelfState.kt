package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.player.HudEpisodeItem
import tv.own.owntv.player.HudLiveChannelItem
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.cleanEpisodeDisplayTitle
import tv.own.owntv.player.cleanHudTitle
import tv.own.owntv.ui.shared.epg.programmeProgress

/**
 * Projects [SeriesViewModel.playingEpisodes] + [SeriesViewModel.playingEpisodeProgress] into
 * lightweight [HudEpisodeItem] cards for the VOD Episodes shelf. Triggers a lightweight ensure-load
 * whenever a series episode plays from Continue Watching, Hero, Search, or Auto-Next.
 */
@Composable
internal fun rememberHudEpisodes(
    isSeries: Boolean,
    seriesVm: SeriesViewModel,
    currentMeta: MediaMeta,
): Pair<List<HudEpisodeItem>, Map<Long, EpisodeEntity>> {
    val playingSeries by seriesVm.playingSeries.collectAsStateWithLifecycle()
    val openedSeries by seriesVm.openedSeries.collectAsStateWithLifecycle()
    val rawEpisodes by seriesVm.playingEpisodes.collectAsStateWithLifecycle()
    val progress by seriesVm.playingEpisodeProgress.collectAsStateWithLifecycle()
    val activeSeries = playingSeries ?: openedSeries

    LaunchedEffect(isSeries, activeSeries?.id, currentMeta.seasonNumber, currentMeta.episodeNumber) {
        if (isSeries) seriesVm.ensurePlayingEpisodesLoaded()
    }

    if (!isSeries) return emptyList<HudEpisodeItem>() to emptyMap()

    val fallbackArt = activeSeries?.backdropUrl ?: activeSeries?.posterUrl
    val seriesName = cleanHudTitle(activeSeries?.name ?: currentMeta.subtitle)
    return remember(rawEpisodes, progress, currentMeta.seasonNumber, currentMeta.episodeNumber, fallbackArt, seriesName) {
        val sorted = rawEpisodes.sortedWith(EpisodeOrder.episodes)
        val byId = sorted.associateBy { it.id }
        val items = sorted.map { ep ->
            val playing = ep.seasonNumber == currentMeta.seasonNumber && ep.episodeNumber == currentMeta.episodeNumber
            HudEpisodeItem(
                id = ep.id,
                seasonNumber = ep.seasonNumber,
                episodeNumber = ep.episodeNumber,
                title = cleanEpisodeDisplayTitle(ep.name, seriesName, ep.seasonNumber, ep.episodeNumber),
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
 * Projects existing [LiveViewModel.zapChannels], shared [nowPlaying] EPG titles, and [nowProgrammes]
 * timestamps into lightweight [HudLiveChannelItem] cards for the Live TV `On now` shelf.
 */
@Composable
internal fun rememberHudLiveChannels(
    isLive: Boolean,
    zapChannels: List<ChannelEntity>,
    playingChannelId: Long?,
    nowPlaying: Map<Long, String>,
    nowProgrammes: Map<Long, XtEpgEntry>,
): Pair<List<HudLiveChannelItem>, Map<Long, ChannelEntity>> {
    if (!isLive || zapChannels.size <= 1) return emptyList<HudLiveChannelItem>() to emptyMap()
    val names = LocalChannelNames.current
    val nowMinuteBucket = System.currentTimeMillis() / 60_000L
    return remember(zapChannels, playingChannelId, nowPlaying, nowProgrammes, names, nowMinuteBucket) {
        val nowMs = System.currentTimeMillis()
        val byId = zapChannels.associateBy { it.id }
        val items = zapChannels.map { ch ->
            val entry = nowProgrammes[ch.id]
            val progTitle = nowPlaying[ch.id] ?: entry?.title
            val progFrac = entry?.let { programmeProgress(it.startMs, it.stopMs, nowMs) }
            HudLiveChannelItem(
                id = ch.id,
                name = names.of(ch).name,
                logoUrl = ch.logoUrl,
                programmeTitle = progTitle,
                progressFraction = progFrac,
                playing = ch.id == playingChannelId,
            )
        }
        items to byId
    }
}
