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
    val episodes by vm.episodes.collectAsStateWithLifecycle()
    val loading by vm.episodesLoading.collectAsStateWithLifecycle()
    val episodesFailure by vm.episodesFailure.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val downloads by vm.episodeDownloads.collectAsStateWithLifecycle()
    val selectedSeason by vm.selectedSeason.collectAsStateWithLifecycle()
    val lastPlayedId by vm.lastPlayedEpisodeId.collectAsStateWithLifecycle()
    val selectedEpisode by vm.selectedEpisode.collectAsStateWithLifecycle()
    val selectedEpisodeMeta by vm.selectedEpisodeMeta.collectAsStateWithLifecycle()
    val selectedSeriesMeta by vm.selectedSeriesMeta.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val episodeProgress by vm.episodeProgress.collectAsStateWithLifecycle()
    val completedIds by vm.completedEpisodeIds.collectAsStateWithLifecycle()
    val hideWatched by vm.hideWatched.collectAsStateWithLifecycle()
    val seriesOrder by vm.seriesOrder.collectAsStateWithLifecycle()
    val nextUpId by vm.nextUpEpisodeId.collectAsStateWithLifecycle()
    val episodeViewMode by vm.episodeViewMode.collectAsStateWithLifecycle()
    val resumeMode by vm.resumeMode.collectAsStateWithLifecycle()
    val externalPlayerOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val downloadsAllowed by vm.downloadsAllowed.collectAsStateWithLifecycle()
    val seasonMeta by vm.seasonEpisodeMeta.collectAsStateWithLifecycle()
    val settingsVm: SettingsViewModel = koinViewModel()
    val chNavEnabled by settingsVm.chNavEnabled.collectAsStateWithLifecycle()
    val chNavUpSkip by settingsVm.chNavUpSkip.collectAsStateWithLifecycle()
    val chNavDownSkip by settingsVm.chNavDownSkip.collectAsStateWithLifecycle()

    BackHandler { vm.closeSeries() }
    LaunchedEffect(series.id) { vm.onSeriesFocused(series) }

    val seasons = remember(episodes, seriesOrder.seasonsDescending) {
        episodes.map { it.seasonNumber }.distinct()
            .let { if (seriesOrder.seasonsDescending) it.sortedDescending() else it.sorted() }
            .sortedBy { it == 0 }
    }
    val activeSeason = if (seasons.contains(selectedSeason)) selectedSeason else seasons.firstOrNull() ?: 1
    val seasonEpisodes = remember(episodes, activeSeason, seriesOrder.episodesDescending) {
        episodes.filter { it.seasonNumber == activeSeason }
            .let { if (seriesOrder.episodesDescending) it.sortedByDescending { ep -> ep.episodeNumber } else it.sortedBy { ep -> ep.episodeNumber } }
    }
    val visibleEpisodes = remember(seasonEpisodes, hideWatched, completedIds) {
        if (hideWatched) seasonEpisodes.filterNot { it.id in completedIds } else seasonEpisodes
    }
    val seriesMeta = selectedSeriesMeta?.takeIf { it.seriesId == series.id }?.cache
    val resolved = remember(series, seriesMeta, metadataMode, seasons) {
        resolveSeriesFields(series, seriesMeta, metadataMode, seasons)
    }
    val categoryName = series.categoryId
        ?.let { id -> railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_series)).name }

    val isGrid = episodeViewMode == SettingsRepository.VodViewMode.GRID
    val epListState = rememberLazyListState()
    val epGridState = rememberLazyGridState()
    val seasonRowState = rememberLazyListState()
    val focusHandles = remember(series.id) { SeriesFocusHandles() }
    var contextEpisodeId by remember(series.id) { mutableStateOf<Long?>(null) }
    var overlayState by remember(series.id) { mutableStateOf(SeriesOverlayState()) }
    val toast = rememberInAppToast()
    val scope = rememberCoroutineScope()
    val targetEpisodeId = remember(visibleEpisodes, nextUpId, lastPlayedId, completedIds, restoreFocus) {
        pickSeriesFocusEpisodeId(visibleEpisodes, nextUpId, lastPlayedId, completedIds, restoreFocus)
    }

    SeriesDetailsFocusEffects(
        seriesId = series.id, loading = loading, restoreFocus = restoreFocus, seasons = seasons,
        activeSeason = activeSeason, seriesOrder = seriesOrder, visibleEpisodes = visibleEpisodes,
        targetEpisodeId = targetEpisodeId, isGrid = isGrid, epGridState = epGridState,
        epListState = epListState, seasonRowState = seasonRowState, focusHandles = focusHandles, onRestored = onRestored,
    )

    val goFullscreen: (EpisodeEntity) -> Unit = { ep ->
        if (!externalPlayerOn || isJellyfinCatalogItem(ep.streamUrl)) onFullscreen()
    }
    val startEpisode: (EpisodeEntity) -> Unit = { ep ->
        scope.launch {
            val pos = vm.savedPositionMs(ep)
            when {
                resumeMode == SettingsRepository.ResumeMode.ASK && pos >= 10_000L -> overlayState = overlayState.copy(resumePrompt = ep to pos)
                resumeMode == SettingsRepository.ResumeMode.AUTO && pos > 0L -> { vm.playEpisode(ep, pos); goFullscreen(ep) }
                else -> { vm.playEpisode(ep, 0L); goFullscreen(ep) }
            }
        }
    }
    val target = nextUpId?.let { id -> episodes.firstOrNull { it.id == id } } ?: episodes.minWithOrNull(EpisodeOrder.episodes)
    val learnedSecs = remember(series.id) { HashMap<Long, Int>() }
    val durationSecs: (EpisodeEntity) -> Int? = { ep ->
        ep.durationSecs?.takeIf { it > 0 }
            ?: episodeProgress[ep.id]?.durationMs?.takeIf { it >= 60_000L }?.let { (it / 1000L).toInt() }?.also { learnedSecs[ep.id] = it }
            ?: learnedSecs[ep.id]
    }
    val secondsLeft: (EpisodeEntity) -> Int? = { ep ->
        val p = episodeProgress[ep.id]
        remainingSeconds(p?.positionMs ?: 0L, p?.durationMs ?: 0L, ep.id in completedIds)
    }

    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        val (horizontalPad, topPad) = detailsContentPadding()
        Box(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
            DetailsBackdrop(resolved.backdropUrl)
            Column(Modifier.fillMaxSize().padding(top = topPad), verticalArrangement = Arrangement.spacedBy(spacing.md)) {
                SeriesDetailsHeader(
                    resolved = resolved, targetEpisode = target, targetProgress = target?.let { episodeProgress[it.id] },
                    targetCompleted = target?.id in completedIds, targetRemainingSecs = target?.let(secondsLeft),
                    isFavorite = favoriteIds.contains(series.id), canDownloadSeason = downloadsAllowed && seasonEpisodes.isNotEmpty(),
                    horizontalPad = horizontalPad, focusHandles = focusHandles,
                    onPlayTarget = { target?.let(startEpisode) }, onToggleFavorite = { vm.toggleFavorite(series) },
                    onTrailer = { key -> overlayState = overlayState.copy(trailerVideoKey = key, trailerFromMenu = false) },
                    onDownloadSeason = { vm.askBulkDownload(series, activeSeason) },
                    onMoreText = { overlayState = overlayState.copy(showOverview = true) },
                    onOpenMenu = { overlayState = overlayState.copy(seriesMenuOpen = true) },
                )
                SeriesSeasonControls(
                    seasons = seasons, activeSeason = activeSeason, episodes = episodes, isGrid = isGrid,
                    episodesDescending = seriesOrder.episodesDescending, horizontalPad = horizontalPad,
                    seasonRowState = seasonRowState, focusHandles = focusHandles, onSelectSeason = vm::selectSeason,
                    onToggleViewMode = { vm.setEpisodeViewMode(if (isGrid) SettingsRepository.VodViewMode.LIST else SettingsRepository.VodViewMode.GRID) },
                    onOpenSorting = { overlayState = overlayState.copy(showSorting = true) },
                )
                SeriesEpisodesViewport(
                    series = series, visibleEpisodes = visibleEpisodes, seasonMeta = seasonMeta,
                    episodeProgress = episodeProgress, completedIds = completedIds, targetFocusId = targetEpisodeId,
                    loading = loading, episodesFailure = episodesFailure, isGrid = isGrid, tmdbWins = metadataMode.tmdbWins,
                    selectedEpisode = selectedEpisode, contextEpisodeId = contextEpisodeId,
                    chNavEnabled = chNavEnabled, chNavUpSkip = chNavUpSkip, chNavDownSkip = chNavDownSkip,
                    horizontalPad = horizontalPad, epGridState = epGridState, epListState = epListState,
                    focusHandles = focusHandles, durationSecs = durationSecs, secondsLeft = secondsLeft,
                    onRetry = { vm.openSeries(series) }, onStartEpisode = startEpisode, onEpisodeFocused = vm::onEpisodeFocused,
                    onOpenEpisodeMenu = { ep -> contextEpisodeId = ep.id; overlayState = overlayState.copy(contextEpisode = ep) },
                    onJumpEpisode = { idx ->
                        val jump = visibleEpisodes.getOrNull(idx) ?: return@SeriesEpisodesViewport
                        contextEpisodeId = jump.id
                        vm.onEpisodeFocused(jump)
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

    SeriesDetailsOverlays(
        series = series, resolved = resolved, categoryName = categoryName, seriesMeta = seriesMeta,
        selectedEpisodeMeta = selectedEpisodeMeta, seasonMeta = seasonMeta, metadataMode = metadataMode,
        isFavorite = favoriteIds.contains(series.id), downloads = downloads, completedIds = completedIds,
        seriesOrder = seriesOrder, hideWatched = hideWatched, vm = vm, toast = toast,
        state = overlayState, onStateChange = { overlayState = it }, onPlayFullscreen = goFullscreen,
        focusHandles = focusHandles, contextEpisodeId = contextEpisodeId,
    )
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
