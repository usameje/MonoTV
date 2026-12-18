package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.EpisodeOrder
import tv.own.owntv.core.database.entity.DownloadEntity
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.components.cinematicQualityBadges
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.format.localizedInteger
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.remainingSeconds
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class SeriesSeasonType { PILL }

internal data class ResolvedSeriesHeader(
    val displayTitle: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val posterUrl: String?,
    val year: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    val badges: List<String>,
    val plot: String?,
    val trailerKey: String?,
)

@Composable
internal fun SeriesDetailsScreen(
    series: SeriesEntity,
    vm: SeriesViewModel,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val data = rememberSeriesDetailsData(series, vm, restoreFocus)
    BackHandler { vm.closeSeries() }
    LaunchedEffect(series.id) { vm.onSeriesFocused(series) }

    val isGrid = data.episodeViewMode == SettingsRepository.VodViewMode.GRID
    val epListState = rememberLazyListState()
    val epGridState = rememberLazyGridState()
    val seasonRowState = rememberLazyListState()
    val focusHandles = remember(series.id) { SeriesFocusHandles() }
    var contextEpisodeId by remember(series.id) { mutableStateOf<Long?>(null) }
    var overlayState by remember(series.id) { mutableStateOf(SeriesOverlayState()) }
    val toast = rememberInAppToast()
    val scope = rememberCoroutineScope()

    SeriesDetailsFocusEffects(
        seriesId = series.id, loading = data.loading, restoreFocus = restoreFocus, seasons = data.seasons,
        activeSeason = data.activeSeason, seriesOrder = data.seriesOrder, visibleEpisodes = data.visibleEpisodes,
        targetEpisodeId = data.targetEpisodeId, isGrid = isGrid, epGridState = epGridState,
        epListState = epListState, seasonRowState = seasonRowState, focusHandles = focusHandles, onRestored = onRestored,
    )
    val goFullscreen: (EpisodeEntity) -> Unit = { ep ->
        if (!data.externalPlayerOn || isJellyfinCatalogItem(ep.streamUrl)) onFullscreen()
    }
    val startEpisode: (EpisodeEntity) -> Unit = { ep ->
        scope.launch {
            val pos = vm.savedPositionMs(ep)
            when {
                data.resumeMode == SettingsRepository.ResumeMode.ASK && pos >= 10_000L -> overlayState = overlayState.copy(resumePrompt = ep to pos)
                data.resumeMode == SettingsRepository.ResumeMode.AUTO && pos > 0L -> { vm.playEpisode(ep, pos); goFullscreen(ep) }
                else -> { vm.playEpisode(ep, 0L); goFullscreen(ep) }
            }
        }
    }
    SeriesDetailsBody(
        series, data, vm, toast, focusHandles, epListState, epGridState, seasonRowState, contextEpisodeId, onChildFocused,
        startEpisode, { overlayState = overlayState.copy(seriesMenuOpen = true) },
        { overlayState = overlayState.copy(trailerVideoKey = it, trailerFromMenu = false) },
        { overlayState = overlayState.copy(showOverview = true) },
        { overlayState = overlayState.copy(showSorting = true) },
        { contextEpisodeId = it.id; overlayState = overlayState.copy(contextEpisode = it) },
        { contextEpisodeId = it }, modifier,
    )
    SeriesDetailsOverlays(
        series, data.resolved, data.categoryName, data.seriesMeta, data.selectedEpisodeMeta, data.seasonMeta,
        data.metadataMode, data.isFavorite, data.downloads, data.completedIds, data.seriesOrder, data.hideWatched,
        vm, toast, overlayState, { overlayState = it }, goFullscreen, focusHandles, contextEpisodeId,
    )
}

private data class SeriesDetailsState(
    val episodes: List<EpisodeEntity>,
    val loading: Boolean,
    val episodesFailure: tv.own.owntv.core.sync.SyncFailure?,
    val isFavorite: Boolean,
    val downloads: Map<Long, DownloadEntity>,
    val seasons: List<Int>,
    val activeSeason: Int,
    val seasonEpisodes: List<EpisodeEntity>,
    val visibleEpisodes: List<EpisodeEntity>,
    val seriesMeta: MetadataCacheEntity?,
    val resolved: ResolvedSeriesHeader,
    val categoryName: String?,
    val selectedEpisode: EpisodeEntity?,
    val selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    val seasonMeta: Map<Long, MetadataCacheEntity>,
    val metadataMode: MetadataMode,
    val episodeProgress: Map<Long, PlaybackProgressEntity>,
    val completedIds: Set<Long>,
    val hideWatched: Boolean,
    val seriesOrder: SeriesViewModel.SeriesOrder,
    val targetEpisode: EpisodeEntity?,
    val targetEpisodeId: Long?,
    val episodeViewMode: SettingsRepository.VodViewMode,
    val resumeMode: SettingsRepository.ResumeMode,
    val externalPlayerOn: Boolean,
    val downloadsAllowed: Boolean,
    val chNavEnabled: Boolean,
    val chNavUpSkip: Int,
    val chNavDownSkip: Int,
)

private data class SeriesFlowSnapshot(
    val episodes: List<EpisodeEntity>,
    val loading: Boolean,
    val episodesFailure: tv.own.owntv.core.sync.SyncFailure?,
    val favoriteIds: Set<Long>,
    val downloads: Map<Long, DownloadEntity>,
    val selectedSeason: Int,
    val lastPlayedId: Long?,
    val selectedEpisode: EpisodeEntity?,
    val selectedEpisodeMeta: SeriesViewModel.EpisodeMeta?,
    val selectedSeriesMeta: SeriesViewModel.SeriesMeta?,
    val railItems: List<tv.own.owntv.features.live.LiveRailItem>,
    val metadataMode: MetadataMode,
    val episodeProgress: Map<Long, PlaybackProgressEntity>,
    val completedIds: Set<Long>,
    val hideWatched: Boolean,
    val seriesOrder: SeriesViewModel.SeriesOrder,
    val nextUpId: Long?,
    val episodeViewMode: SettingsRepository.VodViewMode,
    val resumeMode: SettingsRepository.ResumeMode,
    val externalPlayerOn: Boolean,
    val downloadsAllowed: Boolean,
    val seasonMeta: Map<Long, MetadataCacheEntity>,
    val chNavEnabled: Boolean,
    val chNavUpSkip: Int,
    val chNavDownSkip: Int,
)

@Composable
private fun rememberSeriesFlowSnapshot(vm: SeriesViewModel): SeriesFlowSnapshot {
    val settingsVm: SettingsViewModel = koinViewModel()
    return SeriesFlowSnapshot(
        episodes = vm.episodes.collectAsStateWithLifecycle().value,
        loading = vm.episodesLoading.collectAsStateWithLifecycle().value,
        episodesFailure = vm.episodesFailure.collectAsStateWithLifecycle().value,
        favoriteIds = vm.favoriteIds.collectAsStateWithLifecycle().value,
        downloads = vm.episodeDownloads.collectAsStateWithLifecycle().value,
        selectedSeason = vm.selectedSeason.collectAsStateWithLifecycle().value,
        lastPlayedId = vm.lastPlayedEpisodeId.collectAsStateWithLifecycle().value,
        selectedEpisode = vm.selectedEpisode.collectAsStateWithLifecycle().value,
        selectedEpisodeMeta = vm.selectedEpisodeMeta.collectAsStateWithLifecycle().value,
        selectedSeriesMeta = vm.selectedSeriesMeta.collectAsStateWithLifecycle().value,
        railItems = vm.railItems.collectAsStateWithLifecycle().value,
        metadataMode = vm.metadataMode.collectAsStateWithLifecycle().value,
        episodeProgress = vm.episodeProgress.collectAsStateWithLifecycle().value,
        completedIds = vm.completedEpisodeIds.collectAsStateWithLifecycle().value,
        hideWatched = vm.hideWatched.collectAsStateWithLifecycle().value,
        seriesOrder = vm.seriesOrder.collectAsStateWithLifecycle().value,
        nextUpId = vm.nextUpEpisodeId.collectAsStateWithLifecycle().value,
        episodeViewMode = vm.episodeViewMode.collectAsStateWithLifecycle().value,
        resumeMode = vm.resumeMode.collectAsStateWithLifecycle().value,
        externalPlayerOn = vm.externalPlayerOn.collectAsStateWithLifecycle().value,
        downloadsAllowed = vm.downloadsAllowed.collectAsStateWithLifecycle().value,
        seasonMeta = vm.seasonEpisodeMeta.collectAsStateWithLifecycle().value,
        chNavEnabled = settingsVm.chNavEnabled.collectAsStateWithLifecycle().value,
        chNavUpSkip = settingsVm.chNavUpSkip.collectAsStateWithLifecycle().value,
        chNavDownSkip = settingsVm.chNavDownSkip.collectAsStateWithLifecycle().value,
    )
}

@Composable
private fun rememberSeriesDetailsData(
    series: SeriesEntity,
    vm: SeriesViewModel,
    restoreFocus: Boolean,
): SeriesDetailsState {
    val s = rememberSeriesFlowSnapshot(vm)
    val seasons = remember(s.episodes, s.seriesOrder.seasonsDescending) {
        s.episodes.map { it.seasonNumber }.distinct()
            .let { if (s.seriesOrder.seasonsDescending) it.sortedDescending() else it.sorted() }
            .sortedBy { it == 0 }
    }
    val activeSeason = if (seasons.contains(s.selectedSeason)) s.selectedSeason else seasons.firstOrNull() ?: 1
    val seasonEpisodes = remember(s.episodes, activeSeason, s.seriesOrder.episodesDescending) {
        s.episodes.filter { it.seasonNumber == activeSeason }.let {
            if (s.seriesOrder.episodesDescending) it.sortedByDescending { ep -> ep.episodeNumber }
            else it.sortedBy { ep -> ep.episodeNumber }
        }
    }
    val visibleEpisodes = remember(seasonEpisodes, s.hideWatched, s.completedIds) {
        if (s.hideWatched) seasonEpisodes.filterNot { it.id in s.completedIds } else seasonEpisodes
    }
    val seriesMeta = s.selectedSeriesMeta?.takeIf { it.seriesId == series.id }?.cache
    val resolved = remember(series, seriesMeta, s.metadataMode, seasons) {
        resolveSeriesFields(series, seriesMeta, s.metadataMode, seasons)
    }
    val categoryName = series.categoryId?.let { id -> s.railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_series)).name }
    val targetEpisode = s.nextUpId?.let { id -> s.episodes.firstOrNull { it.id == id } } ?: s.episodes.minWithOrNull(EpisodeOrder.episodes)
    val targetEpisodeId = remember(visibleEpisodes, s.nextUpId, s.lastPlayedId, s.completedIds, restoreFocus) {
        pickSeriesFocusEpisodeId(visibleEpisodes, s.nextUpId, s.lastPlayedId, s.completedIds, restoreFocus)
    }
    return SeriesDetailsState(
        episodes = s.episodes, loading = s.loading, episodesFailure = s.episodesFailure,
        isFavorite = s.favoriteIds.contains(series.id), downloads = s.downloads, seasons = seasons,
        activeSeason = activeSeason, seasonEpisodes = seasonEpisodes, visibleEpisodes = visibleEpisodes,
        seriesMeta = seriesMeta, resolved = resolved, categoryName = categoryName,
        selectedEpisode = s.selectedEpisode, selectedEpisodeMeta = s.selectedEpisodeMeta,
        seasonMeta = s.seasonMeta, metadataMode = s.metadataMode, episodeProgress = s.episodeProgress,
        completedIds = s.completedIds, hideWatched = s.hideWatched, seriesOrder = s.seriesOrder,
        targetEpisode = targetEpisode, targetEpisodeId = targetEpisodeId, episodeViewMode = s.episodeViewMode,
        resumeMode = s.resumeMode, externalPlayerOn = s.externalPlayerOn, downloadsAllowed = s.downloadsAllowed,
        chNavEnabled = s.chNavEnabled, chNavUpSkip = s.chNavUpSkip, chNavDownSkip = s.chNavDownSkip,
    )
}

@Composable
private fun SeriesDetailsBody(
    series: SeriesEntity,
    data: SeriesDetailsState,
    vm: SeriesViewModel,
    toast: tv.own.owntv.ui.components.InAppToastState,
    focusHandles: SeriesFocusHandles,
    epListState: LazyListState,
    epGridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    seasonRowState: LazyListState,
    contextEpisodeId: Long?,
    onChildFocused: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onOpenMenu: () -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenSorting: () -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onSelectContextEpisode: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val isGrid = data.episodeViewMode == SettingsRepository.VodViewMode.GRID
    val learnedSecs = remember(series.id) { HashMap<Long, Int>() }
    val durationSecs: (EpisodeEntity) -> Int? = { ep ->
        ep.durationSecs?.takeIf { it > 0 }
            ?: data.episodeProgress[ep.id]?.durationMs?.takeIf { it >= 60_000L }?.let { (it / 1000L).toInt() }?.also { learnedSecs[ep.id] = it }
            ?: learnedSecs[ep.id]
    }
    val secondsLeft: (EpisodeEntity) -> Int? = { ep ->
        val p = data.episodeProgress[ep.id]
        remainingSeconds(p?.positionMs ?: 0L, p?.durationMs ?: 0L, ep.id in data.completedIds)
    }
    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        val (horizontalPad, topPad) = detailsContentPadding()
        Box(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
            DetailsBackdrop(data.resolved.backdropUrl)
            Column(Modifier.fillMaxSize().padding(top = topPad), verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                SeriesDetailsHeader(
                    resolved = data.resolved, targetEpisode = data.targetEpisode,
                    targetProgress = data.targetEpisode?.let { data.episodeProgress[it.id] },
                    targetCompleted = data.targetEpisode?.id in data.completedIds,
                    targetRemainingSecs = data.targetEpisode?.let(secondsLeft),
                    isFavorite = data.isFavorite, canDownloadSeason = data.downloadsAllowed && data.seasonEpisodes.isNotEmpty(),
                    horizontalPad = horizontalPad, focusHandles = focusHandles,
                    onPlayTarget = { data.targetEpisode?.let(onStartEpisode) },
                    onToggleFavorite = { vm.toggleFavorite(series) }, onTrailer = onTrailer,
                    onDownloadSeason = { vm.askBulkDownload(series, data.activeSeason) },
                    onMoreText = onMoreText, onOpenMenu = onOpenMenu,
                )
                SeriesSeasonControls(
                    seasons = data.seasons, activeSeason = data.activeSeason, episodes = data.episodes, isGrid = isGrid,
                    episodesDescending = data.seriesOrder.episodesDescending, horizontalPad = horizontalPad,
                    seasonRowState = seasonRowState, focusHandles = focusHandles, onSelectSeason = vm::selectSeason,
                    onToggleViewMode = { vm.setEpisodeViewMode(if (isGrid) SettingsRepository.VodViewMode.LIST else SettingsRepository.VodViewMode.GRID) },
                    onOpenSorting = onOpenSorting,
                )
                SeriesEpisodesViewport(
                    series = series, visibleEpisodes = data.visibleEpisodes, seasonMeta = data.seasonMeta,
                    episodeProgress = data.episodeProgress, completedIds = data.completedIds, targetFocusId = data.targetEpisodeId,
                    loading = data.loading, episodesFailure = data.episodesFailure, isGrid = isGrid, tmdbWins = data.metadataMode.tmdbWins,
                    selectedEpisode = data.selectedEpisode, contextEpisodeId = contextEpisodeId,
                    chNavEnabled = data.chNavEnabled, chNavUpSkip = data.chNavUpSkip, chNavDownSkip = data.chNavDownSkip,
                    horizontalPad = horizontalPad, epGridState = epGridState, epListState = epListState,
                    focusHandles = focusHandles, durationSecs = durationSecs, secondsLeft = secondsLeft,
                    onRetry = { vm.openSeries(series) }, onStartEpisode = onStartEpisode,
                    onEpisodeFocused = vm::onEpisodeFocused, onOpenEpisodeMenu = onOpenEpisodeMenu,
                    onJumpEpisode = { idx ->
                        val jump = data.visibleEpisodes.getOrNull(idx) ?: return@SeriesEpisodesViewport
                        onSelectContextEpisode(jump.id); vm.onEpisodeFocused(jump)
                        scope.launch {
                            runCatching { if (isGrid) epGridState.scrollToItem(idx) else epListState.scrollToItem(idx) }
                            withFrameNanos { }; runCatching { focusHandles.contextEpisode.requestFocus() }
                        }
                    },
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                )
            }
            InAppToast(toast)
        }
    }
}

@Composable
private fun SeriesDetailsHeader(
    resolved: ResolvedSeriesHeader,
    targetEpisode: EpisodeEntity?,
    targetProgress: PlaybackProgressEntity?,
    targetCompleted: Boolean,
    targetRemainingSecs: Int?,
    isFavorite: Boolean,
    canDownloadSeason: Boolean,
    horizontalPad: Dp,
    focusHandles: SeriesFocusHandles,
    onPlayTarget: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onDownloadSeason: () -> Unit,
    onMoreText: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(Modifier.padding(horizontal = horizontalPad), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        DetailsHeaderTitle(resolved.displayTitle, resolved.logoUrl, compact = true)
        DetailsMetadataRow(resolved.year, null, resolved.genres, resolved.rating, resolved.ratingSource, resolved.badges)
        if (!resolved.plot.isNullOrBlank()) DetailsSynopsis(resolved.plot, maxLines = 2, onMore = onMoreText)
        SeriesPrimaryActions(
            targetEpisode = targetEpisode, targetProgress = targetProgress, targetCompleted = targetCompleted,
            targetRemainingSecs = targetRemainingSecs, isFavorite = isFavorite, canDownloadSeason = canDownloadSeason,
            trailerKey = resolved.trailerKey, focusHandles = focusHandles, onPlayTarget = onPlayTarget,
            onToggleFavorite = onToggleFavorite, onTrailer = onTrailer, onDownloadSeason = onDownloadSeason, onOpenMenu = onOpenMenu,
        )
    }
}

@Composable
private fun SeriesPrimaryActions(
    targetEpisode: EpisodeEntity?,
    targetProgress: PlaybackProgressEntity?,
    targetCompleted: Boolean,
    targetRemainingSecs: Int?,
    isFavorite: Boolean,
    canDownloadSeason: Boolean,
    trailerKey: String?,
    focusHandles: SeriesFocusHandles,
    onPlayTarget: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onDownloadSeason: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    Row(
        Modifier.padding(top = spacing.xs).focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (targetEpisode != null) {
            val code = stringResource(R.string.content_season_episode, targetEpisode.seasonNumber, targetEpisode.episodeNumber)
            val resumable = canResume(targetProgress?.positionMs ?: 0L, targetProgress?.durationMs ?: 0L, targetCompleted)
            val baseLabel = stringResource(if (resumable) R.string.content_resume_episode else R.string.content_play_episode, code)
            val left = targetRemainingSecs?.let { stringResource(R.string.home_time_left, vodRuntime(it)) }
            DetailsActionButton(
                text = if (resumable && left != null) baseLabel + sep + left else baseLabel,
                icon = OwnTVIcon.PLAY, iconFilled = true, primary = true,
                onClick = onPlayTarget, modifier = Modifier.focusRequester(focusHandles.primary),
            )
        }
        DetailsActionButton(
            text = stringResource(if (isFavorite) R.string.content_favorited else R.string.content_favorite),
            icon = OwnTVIcon.FAVORITE, iconFilled = isFavorite, onClick = onToggleFavorite,
        )
        trailerKey?.let { key ->
            DetailsActionButton(
                text = stringResource(R.string.home_trending_trailer), icon = OwnTVIcon.PLAY_CIRCLE,
                onClick = { onTrailer(key) }, modifier = Modifier.focusRequester(focusHandles.trailer),
            )
        }
        if (canDownloadSeason) {
            DetailsActionButton(stringResource(R.string.content_download_season), icon = OwnTVIcon.DOWNLOADS, onClick = onDownloadSeason)
        }
        DetailsActionButton(null, icon = OwnTVIcon.MORE, onClick = onOpenMenu, modifier = Modifier.focusRequester(focusHandles.more))
    }
}

@Composable
private fun SeriesSeasonControls(
    seasons: List<Int>,
    activeSeason: Int,
    episodes: List<EpisodeEntity>,
    isGrid: Boolean,
    episodesDescending: Boolean,
    horizontalPad: Dp,
    seasonRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    onSelectSeason: (Int) -> Unit,
    onToggleViewMode: () -> Unit,
    onOpenSorting: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    Row(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPad).focusGroup(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        LazyRow(state = seasonRowState, horizontalArrangement = Arrangement.spacedBy(spacing.sm), modifier = Modifier.weight(1f)) {
            items(seasons, key = { it }, contentType = { SeriesSeasonType.PILL }) { season ->
                val count = localizedInteger(episodes.count { it.seasonNumber == season }, grouping = false)
                val label = if (season == 0) stringResource(R.string.content_season_specials) else stringResource(R.string.content_season, season)
                DetailsActionButton((label + sep + count).westernDigits(), primary = season == activeSeason, onClick = { onSelectSeason(season) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
            DetailsActionButton(
                text = stringResource(if (isGrid) R.string.settings_view_grid else R.string.settings_view_list),
                icon = if (isGrid) OwnTVIcon.GRID else OwnTVIcon.LIST, onClick = onToggleViewMode,
            )
            DetailsActionButton(
                text = stringResource(if (episodesDescending) R.string.content_newest_first else R.string.content_oldest_first),
                icon = OwnTVIcon.SORT, onClick = onOpenSorting, modifier = Modifier.focusRequester(focusHandles.sort),
            )
        }
    }
}

@Composable
private fun resolveSeriesFields(
    series: SeriesEntity,
    meta: MetadataCacheEntity?,
    mode: MetadataMode,
    seasons: List<Int>,
): ResolvedSeriesHeader {
    val tmdbWins = mode.tmdbWins
    val cleanedProvider = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name)
    val displayTitle = resolveDetailsTitle(meta?.title, cleanedProvider, series.name, tmdbWins)
    val tmdbPoster = MetadataImages.poster(meta?.posterPath)
    val provPoster = series.posterUrl?.takeIf { it.isNotBlank() }
    val year = (if (tmdbWins) meta?.year else null) ?: effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear) ?: meta?.year
    val tmdbRating = meta?.rating?.takeIf { it > 0.0 }
    val provRating = series.rating?.takeIf { it > 0.0 }
    val (rating, source) = if (tmdbWins) {
        if (tmdbRating != null) tmdbRating to RatingSource.TMDB else provRating to RatingSource.IMDB
    } else {
        if (provRating != null) provRating to RatingSource.IMDB else tmdbRating to RatingSource.TMDB
    }
    val seasonCount = seasons.count { it > 0 }
    val seasonBadge = if (seasonCount > 0) pluralStringResource(R.plurals.home_trending_seasons, seasonCount, seasonCount) else null
    val tmdbPlot = meta?.overview?.takeIf { it.isNotBlank() }
    val provPlot = series.plot?.takeIf { it.isNotBlank() }
    return ResolvedSeriesHeader(
        displayTitle = displayTitle,
        logoUrl = MetadataImages.logo(meta?.logoPath),
        backdropUrl = MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        posterUrl = if (tmdbWins) tmdbPoster ?: provPoster else provPoster ?: tmdbPoster,
        year = year?.toString()?.westernDigits(),
        genres = parseJsonStringList(meta?.genresJson),
        rating = rating,
        ratingSource = source,
        badges = listOfNotNull(seasonBadge) + cinematicQualityBadges(series.qualityRank, series.advertisedCapabilities),
        plot = if (tmdbWins) tmdbPlot ?: provPlot else provPlot ?: tmdbPlot,
        trailerKey = if (mode.enrich) meta?.trailerKey?.takeIf { it.isNotBlank() } else null,
    )
}
