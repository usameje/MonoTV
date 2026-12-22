package tv.own.owntv.features.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.components.MediaDetailsScreen
import tv.own.owntv.features.shell.components.MediaDetailsUi
import tv.own.owntv.features.subtitles.SubtitleDeletePopup
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.ResumeDialog
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.format.westernDigits

@Stable
internal class SeriesFocusHandles {
    val primary = FocusRequester()
    val trailer = FocusRequester()
    val more = FocusRequester()
    val heroSeasonPicker = FocusRequester()
    val seasonPicker = FocusRequester()
    val sort = FocusRequester()
    val selectedEpisode = FocusRequester()
    val firstEpisode = FocusRequester()
    val retry = FocusRequester()
    val contextEpisode = FocusRequester()
}

internal data class SeriesOverlayState(
    val seriesMenuOpen: Boolean = false,
    val seasonPickerOpen: Boolean = false,
    val seasonPickerFromHero: Boolean = false,
    val showOverview: Boolean = false,
    val showSeriesDetails: Boolean = false,
    val setTmdbName: Boolean = false,
    val showSorting: Boolean = false,
    val trailerVideoKey: String? = null,
    val trailerFromMenu: Boolean = false,
    val contextEpisode: EpisodeEntity? = null,
    val detailsEpisode: EpisodeEntity? = null,
    val showEpisodeDeleteSubs: Boolean = false,
    val resumePrompt: Pair<EpisodeEntity, Long>? = null,
) {
    val anySeriesFlowOpen: Boolean
        get() = seriesMenuOpen || showSeriesDetails || setTmdbName || (trailerVideoKey != null && trailerFromMenu)
}

@Composable
internal fun SeriesDetailsOverlays(
    series: SeriesEntity,
    resolved: ResolvedSeriesHeader,
    categoryName: String?,
    seasons: List<Int>,
    activeSeason: Int,
    episodes: List<EpisodeEntity>,
    seriesMeta: MetadataCacheEntity?,
    selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    downloads: Map<Long, DownloadEntity>,
    completedIds: Set<Long>,
    seriesOrder: SeriesViewModel.SeriesOrder,
    hideWatched: Boolean,
    vm: SeriesViewModel,
    toast: InAppToastState,
    state: SeriesOverlayState,
    onStateChange: (SeriesOverlayState) -> Unit,
    onSeasonSelected: (season: Int, focusStrip: Boolean) -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
    focusHandles: SeriesFocusHandles,
    contextEpisodeId: Long?,
) {
    var contextEpisodeSubs by remember { mutableStateOf<List<LinkedSubtitle>>(emptyList()) }
    var seasonChosen by remember { mutableStateOf(false) }
    LaunchedEffect(state.contextEpisode?.id) {
        contextEpisodeSubs = state.contextEpisode?.let {
            runCatching { vm.downloadedSubtitles(it) }.getOrDefault(emptyList())
        } ?: emptyList()
    }
    SeriesOverlayFocusEffects(state, contextEpisodeId, focusHandles, seasonChosen) { seasonChosen = false }
    if (state.seasonPickerOpen) {
        SeriesSeasonPickerPopup(
            seasons = seasons, activeSeason = activeSeason, episodes = episodes,
            onSelectSeason = { season ->
                val fromHero = state.seasonPickerFromHero
                seasonChosen = !fromHero
                onStateChange(state.copy(seasonPickerOpen = false))
                onSeasonSelected(season, !fromHero)
            },
            onDismiss = { seasonChosen = false; onStateChange(state.copy(seasonPickerOpen = false)) },
        )
    }
    if (state.seriesMenuOpen) {
        SeriesOptionsPopup(
            series, resolved.displayTitle, resolved.posterUrl, resolved.year, categoryName, seriesMeta,
            metadataMode, isFavorite, vm, toast,
            onDismiss = { onStateChange(state.copy(seriesMenuOpen = false)) },
            onTrailer = { key -> onStateChange(state.copy(seriesMenuOpen = false, trailerVideoKey = key, trailerFromMenu = true)) },
            onDetails = { onStateChange(state.copy(seriesMenuOpen = false, showSeriesDetails = true)) },
            onSetTmdb = { onStateChange(state.copy(seriesMenuOpen = false, setTmdbName = true)) },
        )
    }
    state.contextEpisode?.takeIf { !state.showEpisodeDeleteSubs }?.let { ep ->
        SeriesContextEpisodePopup(
            series, resolved.displayTitle, ep, seasonMeta, selectedEpisodeMeta, completedIds, downloads,
            contextEpisodeSubs, metadataMode, vm, toast, state, onStateChange, onPlayFullscreen,
        )
    }
    SeriesExtraDialogs(
        series, resolved, seriesMeta, selectedEpisodeMeta, seasonMeta, metadataMode, seriesOrder, hideWatched,
        contextEpisodeSubs, vm, toast, state, onStateChange, { contextEpisodeSubs = it }, onPlayFullscreen,
    )
}

@Composable
private fun SeriesContextEpisodePopup(
    series: SeriesEntity,
    seriesTitle: String,
    ep: EpisodeEntity,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    completedIds: Set<Long>,
    downloads: Map<Long, DownloadEntity>,
    contextEpisodeSubs: List<LinkedSubtitle>,
    metadataMode: MetadataMode,
    vm: SeriesViewModel,
    toast: InAppToastState,
    state: SeriesOverlayState,
    onStateChange: (SeriesOverlayState) -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
) {
    val fallback = stringResource(R.string.player_episode_number, ep.episodeNumber)
    EpisodeOptionsPopup(
        series = series, seriesTitle = seriesTitle, ep = ep,
        epTitle = cleanEpisodeTitle(ep, series, seasonMeta[ep.id], metadataMode.tmdbWins, fallback),
        stillUrl = episodeStillUrl(ep, seasonMeta[ep.id], series, EPISODE_STILL_LIST_SIZE),
        cacheForEp = selectedEpisodeMeta?.takeIf { it.episodeId == ep.id }?.cache,
        watched = ep.id in completedIds, alreadyDownloaded = downloads[ep.id] != null,
        subs = contextEpisodeSubs, metadataMode = metadataMode, vm = vm, toast = toast,
        onDismiss = { onStateChange(state.copy(contextEpisode = null)) },
        onPlayFullscreen = onPlayFullscreen,
        onDetails = { onStateChange(state.copy(contextEpisode = null, detailsEpisode = ep)) },
        onDeleteSubs = { onStateChange(state.copy(showEpisodeDeleteSubs = true)) },
    )
}

@Composable
private fun SeriesExtraDialogs(
    series: SeriesEntity,
    resolved: ResolvedSeriesHeader,
    seriesMeta: MetadataCacheEntity?,
    selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    metadataMode: MetadataMode,
    seriesOrder: SeriesViewModel.SeriesOrder,
    hideWatched: Boolean,
    contextEpisodeSubs: List<LinkedSubtitle>,
    vm: SeriesViewModel,
    toast: InAppToastState,
    state: SeriesOverlayState,
    onStateChange: (SeriesOverlayState) -> Unit,
    onSubsChanged: (List<LinkedSubtitle>) -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
) {
    if (state.showSorting) {
        SeriesOrderPopup(seriesOrder, hideWatched, vm::setSeriesOrder, { vm.setHideWatched(!hideWatched) }) {
            onStateChange(state.copy(showSorting = false))
        }
    }
    if (state.showOverview && !resolved.plot.isNullOrBlank()) {
        DetailsOverviewDialog(resolved.displayTitle, resolved.plot) { onStateChange(state.copy(showOverview = false)) }
    }
    if (state.showSeriesDetails) {
        MediaDetailsScreen(
            details = buildSeriesReadingDetails(resolved, series, seriesMeta),
            onExit = { onStateChange(state.copy(showSeriesDetails = false)) },
        )
    }
    if (state.setTmdbName) {
        SeriesTmdbOverrideDialog(series, vm, toast) { onStateChange(state.copy(setTmdbName = false)) }
    }
    state.trailerVideoKey?.let { key ->
        TrailerPlayerScreen(videoKey = key, title = resolved.displayTitle) { onStateChange(state.copy(trailerVideoKey = null)) }
    }
    SeriesEpisodeExtraDialogs(
        series = series, selectedEpisodeMeta = selectedEpisodeMeta, seasonMeta = seasonMeta,
        metadataMode = metadataMode, contextEpisodeSubs = contextEpisodeSubs, vm = vm,
        state = state, onStateChange = onStateChange, onSubsChanged = onSubsChanged, onPlayFullscreen = onPlayFullscreen,
    )
}

@Composable
private fun SeriesEpisodeExtraDialogs(
    series: SeriesEntity,
    selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    metadataMode: MetadataMode,
    contextEpisodeSubs: List<LinkedSubtitle>,
    vm: SeriesViewModel,
    state: SeriesOverlayState,
    onStateChange: (SeriesOverlayState) -> Unit,
    onSubsChanged: (List<LinkedSubtitle>) -> Unit,
    onPlayFullscreen: (EpisodeEntity) -> Unit,
) {
    if (state.showEpisodeDeleteSubs) {
        EpisodeDeleteSubtitlesOverlay(
            series = series, ep = state.contextEpisode, subs = contextEpisodeSubs,
            metadataMode = metadataMode, seasonMeta = seasonMeta, vm = vm,
            onSubsChanged = onSubsChanged,
            onClose = { clearEp ->
                onStateChange(state.copy(showEpisodeDeleteSubs = false, contextEpisode = if (clearEp) null else state.contextEpisode))
            },
        )
    }
    state.detailsEpisode?.let { ep ->
        val cache = selectedEpisodeMeta?.takeIf { it.episodeId == ep.id }?.cache
        MediaDetailsScreen(
            details = buildEpisodeReadingDetails(ep, series, cache, metadataMode.tmdbWins),
            onExit = { onStateChange(state.copy(detailsEpisode = null)) },
        )
    }
    state.resumePrompt?.let { (ep, pos) ->
        ResumeDialog(
            positionMs = pos,
            onResume = { onStateChange(state.copy(resumePrompt = null)); vm.playEpisode(ep, pos) { onPlayFullscreen(ep) } },
            onStartOver = { onStateChange(state.copy(resumePrompt = null)); vm.playEpisode(ep, 0) { onPlayFullscreen(ep) } },
            onDismiss = { onStateChange(state.copy(resumePrompt = null)) },
        )
    }
}

@Composable
private fun SeriesOverlayFocusEffects(
    state: SeriesOverlayState,
    contextEpisodeId: Long?,
    focusHandles: SeriesFocusHandles,
    skipSeasonPickerRestore: Boolean,
    onSkipSeasonPickerConsumed: () -> Unit,
) {
    var seriesFlowWasOpen by remember { mutableStateOf(false) }
    var seasonPickerWasOpen by remember { mutableStateOf(false) }
    var overviewWasOpen by remember { mutableStateOf(false) }
    var directTrailerWasOpen by remember { mutableStateOf(false) }
    var sortWasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(state.anySeriesFlowOpen) {
        if (state.anySeriesFlowOpen) seriesFlowWasOpen = true
        else if (seriesFlowWasOpen) { seriesFlowWasOpen = false; withFrameNanos { }; runCatching { focusHandles.more.requestFocus() } }
    }
    LaunchedEffect(state.seasonPickerOpen) {
        if (state.seasonPickerOpen) seasonPickerWasOpen = true
        else if (seasonPickerWasOpen) {
            seasonPickerWasOpen = false
            if (skipSeasonPickerRestore) onSkipSeasonPickerConsumed() else {
                withFrameNanos { }
                runCatching { (if (state.seasonPickerFromHero) focusHandles.heroSeasonPicker else focusHandles.seasonPicker).requestFocus() }
            }
        }
    }
    LaunchedEffect(state.showOverview) {
        if (state.showOverview) overviewWasOpen = true
        else if (overviewWasOpen) { overviewWasOpen = false; withFrameNanos { }; runCatching { focusHandles.primary.requestFocus() } }
    }
    val directTrailer = state.trailerVideoKey != null && !state.trailerFromMenu
    LaunchedEffect(directTrailer) {
        if (directTrailer) directTrailerWasOpen = true
        else if (directTrailerWasOpen) {
            directTrailerWasOpen = false; withFrameNanos { }
            if (!runCatching { focusHandles.trailer.requestFocus() }.getOrDefault(false)) runCatching { focusHandles.primary.requestFocus() }
        }
    }
    LaunchedEffect(state.showSorting) {
        if (state.showSorting) sortWasOpen = true
        else if (sortWasOpen) { sortWasOpen = false; withFrameNanos { }; runCatching { focusHandles.sort.requestFocus() } }
    }
    LaunchedEffect(state.contextEpisode, state.detailsEpisode) {
        if (state.contextEpisode == null && state.detailsEpisode == null && contextEpisodeId != null) {
            withFrameNanos { }; runCatching { focusHandles.contextEpisode.requestFocus() }
        }
    }
}

@Composable
private fun SeriesTmdbOverrideDialog(series: SeriesEntity, vm: SeriesViewModel, toast: InAppToastState, onDismiss: () -> Unit) {
    val researchingMsg = stringResource(R.string.content_researching_tmdb)
    var prefill by remember(series.id) { mutableStateOf<SeriesViewModel.TmdbNamePrefill?>(null) }
    LaunchedEffect(series.id) { prefill = vm.seriesTmdbNamePrefill(series) }
    prefill?.let { p ->
        SetTmdbNameDialog(
            initialTitle = p.title, initialYear = p.year, hasOverride = p.hasOverride,
            onSave = { title, year -> onDismiss(); vm.setSeriesTmdbName(series, title, year); toast.show(researchingMsg) },
            onClear = { onDismiss(); vm.clearSeriesTmdbName(series); toast.show(researchingMsg) },
            onDismiss = onDismiss,
        )
    }
}

@Composable
private fun EpisodeDeleteSubtitlesOverlay(
    series: SeriesEntity,
    ep: EpisodeEntity?,
    subs: List<LinkedSubtitle>,
    metadataMode: MetadataMode,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    vm: SeriesViewModel,
    onSubsChanged: (List<LinkedSubtitle>) -> Unit,
    onClose: (clearEpisode: Boolean) -> Unit,
) {
    if (ep == null || subs.isEmpty()) {
        onClose(false); return
    }
    val fallback = stringResource(R.string.player_episode_number, ep.episodeNumber)
    val epTitle = cleanEpisodeTitle(ep, series, seasonMeta[ep.id], metadataMode.tmdbWins, fallback)
    SubtitleDeletePopup(
        contentTitle = stringResource(R.string.content_season_episode_title, ep.seasonNumber, ep.episodeNumber, epTitle),
        items = subs,
        onDelete = { sub ->
            vm.deleteSubtitle(sub.cacheId)
            val remaining = subs.filterNot { it.cacheId == sub.cacheId }
            onSubsChanged(remaining)
            if (remaining.isEmpty()) onClose(true)
        },
        onDismiss = { onClose(true) },
    )
}

@Composable
private fun buildSeriesReadingDetails(resolved: ResolvedSeriesHeader, series: SeriesEntity, meta: MetadataCacheEntity?): MediaDetailsUi {
    val sep = stringResource(R.string.content_metadata_separator)
    val rating = positiveRatingOrNull(resolved.rating) ?: positiveRatingOrNull(meta?.rating) ?: positiveRatingOrNull(series.rating)
    val metaLine = listOfNotNull(resolved.year, rating?.let { stringResource(R.string.content_rating, it).westernDigits() }).joinToString(sep)
    return MediaDetailsUi(
        title = resolved.displayTitle, backdropUrl = resolved.backdropUrl,
        logoUrl = MetadataImages.logo(meta?.logoPath), posterUrl = resolved.posterUrl,
        metaLine = metaLine, genres = resolved.genres, plot = resolved.plot,
        cast = MetadataCast.parse(meta?.castJson),
    )
}

@Composable
private fun buildEpisodeReadingDetails(ep: EpisodeEntity, series: SeriesEntity, meta: MetadataCacheEntity?, tmdbWins: Boolean): MediaDetailsUi {
    val still = MetadataImages.backdrop(meta?.backdropPath ?: meta?.posterPath) ?: ep.imageUrl?.takeIf { it.isNotBlank() }
    val fallback = stringResource(R.string.player_episode_number, ep.episodeNumber)
    val title = cleanEpisodeTitle(ep, series, meta, tmdbWins, fallback)
    val plot = if (tmdbWins) meta?.overview ?: ep.plot else ep.plot?.takeIf { it.isNotBlank() } ?: meta?.overview
    val metaLine = listOfNotNull(
        rememberEpisodeAirDate(ep, meta) ?: meta?.year?.let { localizedInteger(it, grouping = false) },
        positiveRatingOrNull(meta?.rating)?.let { stringResource(R.string.content_rating, it).westernDigits() },
    ).joinToString(stringResource(R.string.content_metadata_separator))
    return MediaDetailsUi(
        title = title, subtitle = stringResource(R.string.content_season_episode, ep.seasonNumber, ep.episodeNumber),
        backdropUrl = still, metaLine = metaLine, plot = plot,
    )
}
