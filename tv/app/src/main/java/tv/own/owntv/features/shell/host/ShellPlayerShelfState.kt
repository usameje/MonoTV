package tv.own.owntv.features.shell.host

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.util.Calendar
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.EpgNowNext
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.epg.EpgViewModel
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.player.HudEpisodeItem
import tv.own.owntv.player.HudLiveChannelItem
import tv.own.owntv.player.HudLiveEpgShelfData
import tv.own.owntv.player.HudScheduleItem
import tv.own.owntv.player.MediaMeta
import tv.own.owntv.player.cleanEpisodeDisplayTitle
import tv.own.owntv.player.cleanEpgProgrammeTitle
import tv.own.owntv.player.cleanHudTitle
import tv.own.owntv.ui.format.rememberMinuteClock
import tv.own.owntv.ui.shared.epg.programmeProgress

private const val SCHEDULE_DAY_MS = 24L * 60 * 60 * 1000L
private const val SCHEDULE_LOOKAHEAD_MS = 6L * 60 * 60 * 1000L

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

internal fun episodeProgressFraction(p: PlaybackProgressEntity?): Float? {
    if (p == null || p.durationMs <= 0L || p.positionMs <= 0L) return null
    return (p.positionMs.toFloat() / p.durationMs).coerceIn(0f, 1f)
}

/** Progress fraction in `[0f, 1f)` while [entry] is actively airing at [nowMs], else `null`. */
internal fun activeLiveProgrammeProgress(entry: XtEpgEntry?, nowMs: Long): Float? {
    if (entry == null || entry.stopMs <= entry.startMs) return null
    if (nowMs !in entry.startMs until entry.stopMs) return null
    return programmeProgress(entry.startMs, entry.stopMs, nowMs)
}

/**
 * Projects existing [LiveViewModel.zapChannels], shared [nowPlaying] EPG titles, [nowProgrammes],
 * and the active channel's live [playingNowNext] into lightweight [HudLiveChannelItem] cards for
 * the Live TV `On now` shelf, with live minute-level progress updates.
 */
@Composable
internal fun rememberHudLiveChannels(
    isLive: Boolean,
    zapChannels: List<ChannelEntity>,
    playingChannel: ChannelEntity?,
    nowPlaying: Map<Long, String>,
    nowProgrammes: Map<Long, XtEpgEntry>,
    playingNowNext: EpgNowNext?,
): Pair<List<HudLiveChannelItem>, Map<Long, ChannelEntity>> {
    if (!isLive) return emptyList<HudLiveChannelItem>() to emptyMap()
    val channels = remember(zapChannels, playingChannel) {
        if (zapChannels.isNotEmpty()) zapChannels else listOfNotNull(playingChannel)
    }
    if (channels.isEmpty()) return emptyList<HudLiveChannelItem>() to emptyMap()
    val names = LocalChannelNames.current
    val nowMs = rememberMinuteClock()
    val playingId = playingChannel?.id
    return remember(channels, playingId, nowPlaying, nowProgrammes, playingNowNext, names, nowMs) {
        val byId = channels.associateBy { it.id }
        val items = channels.map { ch ->
            val liveNow = playingNowNext?.now?.takeIf { ch.id == playingId }
            val entry = liveNow?.takeIf { activeLiveProgrammeProgress(it, nowMs) != null }
                ?: nowProgrammes[ch.id]
                ?: liveNow
            val rawTitle = entry?.title ?: nowPlaying[ch.id]
            val progTitle = rawTitle?.let(::cleanEpgProgrammeTitle)?.takeIf { it.isNotBlank() }
            val progFrac = activeLiveProgrammeProgress(entry, nowMs)
            val shown = names.of(ch)
            HudLiveChannelItem(
                id = ch.id,
                name = shown.name,
                label = shown.label,
                logoUrl = ch.displayLogoUrl,
                programmeTitle = progTitle,
                progressFraction = progFrac,
                playing = ch.id == playingId,
            )
        }
        items to byId
    }
}

/**
 * Lazily loads today's EPG schedule and wires `Info` / `Schedule` / `On now` focus warming for
 * the Apple TV+ Live TV bottom shelf using existing [LiveViewModel] and [EpgViewModel] read paths.
 */
@Composable
internal fun rememberHudLiveEpgShelfData(
    isLive: Boolean,
    playingChannel: ChannelEntity?,
    zapChannels: List<ChannelEntity>,
    liveChannelsById: Map<Long, ChannelEntity>,
    liveVm: LiveViewModel,
    epgVm: EpgViewModel,
    nowNext: EpgNowNext?,
): HudLiveEpgShelfData? {
    if (!isLive || playingChannel == null) return null
    val names = LocalChannelNames.current
    var loadNonce by remember(playingChannel.id) { mutableIntStateOf(0) }
    var rawSchedule by remember(playingChannel.id) { mutableStateOf<List<EpgProgrammeEntity>>(emptyList()) }
    var loading by remember(playingChannel.id) { mutableStateOf(false) }

    val nowMs = rememberMinuteClock()
    // The day is a key: a shelf left open over midnight reads the new day.
    LaunchedEffect(playingChannel.id, loadNonce, todayScheduleWindow(nowMs).first) {
        if (loadNonce == 0) return@LaunchedEffect
        if (zapChannels.isNotEmpty()) liveVm.refreshNowPlaying(zapChannels)
        loading = true
        val (startMs, endMs) = todayScheduleWindow(System.currentTimeMillis())
        rawSchedule = runCatching { epgVm.dayProgrammes(playingChannel, startMs, endMs) }.getOrDefault(emptyList())
        loading = false
    }

    val programmes = remember(rawSchedule, nowNext, playingChannel.id) { scheduleWithNowNext(rawSchedule, nowNext, playingChannel) }
    val scheduleItems = remember(programmes, playingChannel.id, playingChannel.catchup, playingChannel.catchupDays, nowMs) {
        programmes.map { prog ->
            HudScheduleItem(
                id = prog.id,
                title = prog.title,
                description = prog.description,
                startMs = prog.startMs,
                stopMs = prog.stopMs,
                canCatchup = epgVm.canCatchup(playingChannel, prog, nowMs),
            )
        }
    }
    val rawById = remember(programmes) { programmes.associateBy { it.id } }

    return remember(playingChannel, names, nowNext, scheduleItems, loading, liveChannelsById, rawById) {
        HudLiveEpgShelfData(
            channelName = names.of(playingChannel).name,
            channelLogoUrl = playingChannel.displayLogoUrl,
            nowNext = nowNext,
            channelId = playingChannel.id,
            schedule = scheduleItems,
            scheduleLoading = loading,
            onLoadSchedule = { loadNonce++ },
            onFocusChannel = { chId -> liveChannelsById[chId]?.let(liveVm::ensureChannelNowPlaying) },
            onPickScheduleCatchup = if (playingChannel.catchup) {
                { progId -> rawById[progId]?.let { liveVm.playCatchupProgramme(playingChannel, it) } }
            } else null,
            onGoToLive = liveVm::goToLive,
        )
    }
}

/**
 * The day's [programmes] with what [nowNext] names and they lack, so Schedule never says "no guide"
 * while Info names a programme. An entry that overlaps a programme of the day is left out.
 */
internal fun scheduleWithNowNext(
    programmes: List<EpgProgrammeEntity>,
    nowNext: EpgNowNext?,
    channel: ChannelEntity,
): List<EpgProgrammeEntity> {
    val named = nowNext?.let { listOfNotNull(it.now, it.next) + it.upcoming }.orEmpty()
        .filter { entry -> programmes.none { it.startMs < entry.stopMs && entry.startMs < it.stopMs } }
        .distinctBy { it.startMs }
    if (named.isEmpty()) return programmes
    val rows = named.map {
        // Not in the database, so with a negative id, as the reader's own provider rows have.
        EpgProgrammeEntity(
            id = -it.startMs, sourceId = channel.sourceId, epgChannelId = channel.epgChannelId.orEmpty(),
            startMs = it.startMs, stopMs = it.stopMs, title = it.title, description = it.description,
        )
    }
    return (programmes + rows).sortedBy { it.startMs }
}

private fun todayScheduleWindow(nowMs: Long): Pair<Long, Long> {
    val cal = Calendar.getInstance().apply {
        timeInMillis = nowMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val start = cal.timeInMillis
    val end = maxOf(start + SCHEDULE_DAY_MS, nowMs + SCHEDULE_LOOKAHEAD_MS)
    return start to end
}
