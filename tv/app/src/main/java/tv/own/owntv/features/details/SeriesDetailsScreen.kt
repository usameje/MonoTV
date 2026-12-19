package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import org.koin.compose.koinInject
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
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.components.cinematicQualityBadges
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.details.remainingSeconds
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class SeriesDetailsSection { HEADER, EPISODES, SIMILAR, CAST, TRAILERS }

internal data class ResolvedSeriesHeader(
    val displayTitle: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val posterUrl: String?,
    val year: String?,
    val seasonLabel: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    val badges: List<String>,
    val plot: String?,
    val cast: List<CastMember>,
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
    onClose: () -> Unit = { vm.closeSeries() },
    modifier: Modifier = Modifier,
) {
    val data = rememberSeriesDetailsData(series, vm, restoreFocus)
    BackHandler { onClose() }
    LaunchedEffect(series.id) { vm.onSeriesFocused(series) }

    val pageListState = rememberLazyListState()
    val epRowState = rememberLazyListState()
    val focusHandles = remember(series.id) { SeriesFocusHandles() }
    var contextEpisodeId by remember(series.id) { mutableStateOf<Long?>(null) }
    var pendingSeasonStripFocus by remember(series.id) { mutableStateOf(false) }
    var overlayState by remember(series.id) { mutableStateOf(SeriesOverlayState()) }
    val toast = rememberInAppToast()
    val scope = rememberCoroutineScope()

    SeriesDetailsFocusEffects(
        seriesId = series.id, loading = data.loading, restoreFocus = restoreFocus, activeSeason = data.activeSeason,
        seriesOrder = data.seriesOrder, visibleEpisodes = data.visibleEpisodes, targetEpisodeId = data.targetEpisodeId,
        pendingSeasonStripFocus = pendingSeasonStripFocus, onSeasonStripFocused = { pendingSeasonStripFocus = false },
        pageListState = pageListState, epRowState = epRowState, focusHandles = focusHandles, onRestored = onRestored,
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
        series, data, vm, toast, focusHandles, pageListState, epRowState, contextEpisodeId, onChildFocused,
        startEpisode, { overlayState = overlayState.copy(seriesMenuOpen = true) },
        { fromHero -> overlayState = overlayState.copy(seasonPickerOpen = true, seasonPickerFromHero = fromHero) },
        { overlayState = overlayState.copy(trailerVideoKey = it, trailerFromMenu = false) },
        { overlayState = overlayState.copy(showOverview = true) },
        { overlayState = overlayState.copy(showSorting = true) },
        { contextEpisodeId = it.id; overlayState = overlayState.copy(contextEpisode = it) },
        { contextEpisodeId = it },
        { vm.openSeries(it.series, push = true) }, modifier,
    )
    SeriesDetailsOverlays(
        series, data.resolved, data.categoryName, data.seasons, data.activeSeason, data.episodes, data.seriesMeta,
        data.selectedEpisodeMeta, data.seasonMeta, data.metadataMode, data.isFavorite, data.downloads, data.completedIds,
        data.seriesOrder, data.hideWatched, vm, toast, overlayState, { overlayState = it },
        { season, focusStrip -> if (focusStrip) pendingSeasonStripFocus = true; vm.selectSeason(season) },
        goFullscreen, focusHandles, contextEpisodeId,
    )
}

private data class SeriesDetailsState(
    val episodes: List<EpisodeEntity>,
    val loading: Boolean,
    val episodesFailure: String?,
    val isFavorite: Boolean,
    val downloads: Map<Long, DownloadEntity>,
    val seasons: List<Int>,
    val activeSeason: Int,
    val seasonEpisodes: List<EpisodeEntity>,
    val visibleEpisodes: List<EpisodeEntity>,
    val seriesMeta: MetadataCacheEntity?,
    val resolved: ResolvedSeriesHeader,
    val similar: List<SimilarSeriesItem>,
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
    val episodesFailure: String?,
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
    val localImdbRating = s.selectedSeriesMeta?.takeIf { it.seriesId == series.id }?.localImdbRating
    val seasonCount = seasons.count { it > 0 }
    val seasonLabel = if (seasonCount > 0) pluralStringResource(R.plurals.home_trending_seasons, seasonCount, seasonCount) else null
    val resolved = remember(series, seriesMeta, s.metadataMode, seasonLabel, localImdbRating) {
        resolveSeriesFields(series, seriesMeta, s.metadataMode, seasonLabel, localImdbRating)
    }
    val similarReader = koinInject<SimilarSeriesReader>()
    var similar by remember(series.id) { mutableStateOf<List<SimilarSeriesItem>>(emptyList()) }
    LaunchedEffect(series.id, resolved.genres) {
        similarReader.observe(series, resolved.genres).collect { similar = it }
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
        seriesMeta = seriesMeta, resolved = resolved, similar = similar, categoryName = categoryName,
        selectedEpisode = s.selectedEpisode, selectedEpisodeMeta = s.selectedEpisodeMeta,
        seasonMeta = s.seasonMeta, metadataMode = s.metadataMode, episodeProgress = s.episodeProgress,
        completedIds = s.completedIds, hideWatched = s.hideWatched, seriesOrder = s.seriesOrder,
        targetEpisode = targetEpisode, targetEpisodeId = targetEpisodeId, resumeMode = s.resumeMode,
        externalPlayerOn = s.externalPlayerOn, downloadsAllowed = s.downloadsAllowed,
        chNavEnabled = s.chNavEnabled, chNavUpSkip = s.chNavUpSkip, chNavDownSkip = s.chNavDownSkip,
    )
}

@Composable
private fun SeriesDetailsBody(
    series: SeriesEntity,
    data: SeriesDetailsState,
    vm: SeriesViewModel,
    toast: InAppToastState,
    focusHandles: SeriesFocusHandles,
    pageListState: LazyListState,
    epRowState: LazyListState,
    contextEpisodeId: Long?,
    onChildFocused: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenSeasonPicker: (fromHero: Boolean) -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenSorting: () -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onSelectContextEpisode: (Long) -> Unit,
    onSelectSimilar: (SimilarSeriesItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val activeSeasonLabel = if (data.activeSeason == 0) {
        stringResource(R.string.content_season_specials)
    } else {
        stringResource(R.string.content_season, data.activeSeason).westernDigits()
    }
    val castNames = remember(data.resolved.cast) { data.resolved.cast.map { it.name } }
    val (horizontalPad, topPad) = detailsContentPadding()
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val heroMinHeight = detailsHeroMinHeight(maxHeight, fraction = 0.66f)
        DetailsBackdrop(data.resolved.backdropUrl)
        SeriesDetailsColumn(
            series, data, vm, activeSeasonLabel, castNames, horizontalPad, topPad, heroMinHeight,
            pageListState, epRowState, focusHandles, contextEpisodeId, onStartEpisode, onOpenMenu,
            onOpenSeasonPicker, onTrailer, onMoreText, onOpenSorting, onOpenEpisodeMenu,
            onSelectContextEpisode, onSelectSimilar,
        )
        InAppToast(toast)
    }
}

@Composable
private fun SeriesDetailsColumn(
    series: SeriesEntity,
    data: SeriesDetailsState,
    vm: SeriesViewModel,
    activeSeasonLabel: String,
    castNames: List<String>,
    horizontalPad: androidx.compose.ui.unit.Dp,
    topPad: androidx.compose.ui.unit.Dp,
    heroMinHeight: androidx.compose.ui.unit.Dp,
    pageListState: LazyListState,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    contextEpisodeId: Long?,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onOpenMenu: () -> Unit,
    onOpenSeasonPicker: (fromHero: Boolean) -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenSorting: () -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onSelectContextEpisode: (Long) -> Unit,
    onSelectSimilar: (SimilarSeriesItem) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    LazyColumn(state = pageListState, contentPadding = PaddingValues(bottom = spacing.xxl), modifier = Modifier.fillMaxSize()) {
        item(key = SeriesDetailsSection.HEADER, contentType = SeriesDetailsSection.HEADER) {
            SeriesDetailsHeroItem(
                series, data, activeSeasonLabel, castNames, horizontalPad, topPad, heroMinHeight,
                pageListState, focusHandles, vm, onStartEpisode, onOpenSeasonPicker, onTrailer, onMoreText, onOpenMenu,
            )
        }
        item(key = SeriesDetailsSection.EPISODES, contentType = SeriesDetailsSection.EPISODES) {
            SeriesDetailsEpisodesItem(
                series, data, activeSeasonLabel, horizontalPad, epRowState, focusHandles, vm, contextEpisodeId,
                onOpenSeasonPicker, onOpenSorting, onStartEpisode, onOpenEpisodeMenu, onSelectContextEpisode,
            )
        }
        if (data.similar.isNotEmpty()) {
            item(key = SeriesDetailsSection.SIMILAR, contentType = SeriesDetailsSection.SIMILAR) {
                SimilarSeriesRow(data.similar, Modifier.padding(top = spacing.sm), onSelectSimilar)
            }
        }
        if (data.resolved.cast.isNotEmpty()) {
            item(key = SeriesDetailsSection.CAST, contentType = SeriesDetailsSection.CAST) {
                DetailsCastRow(data.resolved.cast, Modifier.padding(top = spacing.sm))
            }
        }
        data.resolved.trailerKey?.let { key ->
            item(key = SeriesDetailsSection.TRAILERS, contentType = SeriesDetailsSection.TRAILERS) {
                DetailsTrailerRow(data.resolved.displayTitle, data.resolved.backdropUrl, { onTrailer(key) }, Modifier.padding(top = spacing.sm))
            }
        }
    }
}

@Composable
private fun SeriesDetailsHeroItem(
    series: SeriesEntity,
    data: SeriesDetailsState,
    activeSeasonLabel: String,
    castNames: List<String>,
    horizontalPad: androidx.compose.ui.unit.Dp,
    topPad: androidx.compose.ui.unit.Dp,
    heroMinHeight: androidx.compose.ui.unit.Dp,
    pageListState: LazyListState,
    focusHandles: SeriesFocusHandles,
    vm: SeriesViewModel,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onOpenSeasonPicker: (fromHero: Boolean) -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val targetLeft = data.targetEpisode?.let { ep ->
        val p = data.episodeProgress[ep.id]
        remainingSeconds(p?.positionMs ?: 0L, p?.durationMs ?: 0L, ep.id in data.completedIds)
    }
    DetailsHeroSection(
        data.resolved.displayTitle, data.resolved.logoUrl, true, data.resolved.plot, 3, data.resolved.genres,
        data.resolved.rating, data.resolved.ratingSource, data.resolved.seasonLabel, data.resolved.year,
        castNames, data.resolved.badges, horizontalPad, topPad, heroMinHeight, pageListState, onMoreText,
    ) {
        SeriesHeroStartActions(
            data.targetEpisode, data.targetEpisode?.let { data.episodeProgress[it.id] },
            data.targetEpisode?.id in data.completedIds, targetLeft, data.isFavorite,
            data.downloadsAllowed && data.seasonEpisodes.isNotEmpty(), data.resolved.trailerKey,
            activeSeasonLabel, data.seasons.size > 1, focusHandles,
            { data.targetEpisode?.let(onStartEpisode) }, { vm.toggleFavorite(series) }, onTrailer,
            { vm.askBulkDownload(series, data.activeSeason) }, { onOpenSeasonPicker(true) }, onOpenMenu,
        )
    }
}

@Composable
private fun SeriesDetailsEpisodesItem(
    series: SeriesEntity,
    data: SeriesDetailsState,
    activeSeasonLabel: String,
    horizontalPad: androidx.compose.ui.unit.Dp,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    vm: SeriesViewModel,
    contextEpisodeId: Long?,
    onOpenSeasonPicker: (fromHero: Boolean) -> Unit,
    onOpenSorting: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onSelectContextEpisode: (Long) -> Unit,
) {
    val scope = rememberCoroutineScope()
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
    SeriesEpisodesSection(
        series, activeSeasonLabel, data.seriesOrder.episodesDescending, data.visibleEpisodes, data.seasonMeta,
        data.episodeProgress, data.completedIds, data.targetEpisodeId, data.loading, data.episodesFailure,
        data.metadataMode.tmdbWins, data.selectedEpisode, contextEpisodeId, data.chNavEnabled, data.chNavUpSkip,
        data.chNavDownSkip, horizontalPad, epRowState, focusHandles, durationSecs, secondsLeft,
        { onOpenSeasonPicker(false) }, onOpenSorting, { vm.openSeries(series) }, onStartEpisode, vm::onEpisodeFocused,
        onOpenEpisodeMenu,
        { idx ->
            val jump = data.visibleEpisodes.getOrNull(idx) ?: return@SeriesEpisodesSection
            onSelectContextEpisode(jump.id); vm.onEpisodeFocused(jump)
            scope.launch {
                runCatching { epRowState.scrollToItem(idx) }
                withFrameNanos { }; runCatching { focusHandles.contextEpisode.requestFocus() }
            }
        },
        Modifier.padding(top = MonoThemeTokens.spacing.xs),
    )
}

@Composable
private fun SeriesHeroStartActions(
    targetEpisode: EpisodeEntity?,
    targetProgress: PlaybackProgressEntity?,
    targetCompleted: Boolean,
    targetRemainingSecs: Int?,
    isFavorite: Boolean,
    canDownloadSeason: Boolean,
    trailerKey: String?,
    seasonLabel: String,
    showSeasonPicker: Boolean,
    focusHandles: SeriesFocusHandles,
    onPlayTarget: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onDownloadSeason: () -> Unit,
    onOpenSeasonPicker: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        DetailsActionButton(null, onToggleFavorite, icon = OwnTVIcon.FAVORITE, iconFilled = isFavorite, compactIcon = true)
        trailerKey?.let { key ->
            DetailsActionButton(null, { onTrailer(key) }, icon = OwnTVIcon.PLAY_CIRCLE, compactIcon = true, modifier = Modifier.focusRequester(focusHandles.trailer))
        }
        if (canDownloadSeason) {
            DetailsActionButton(null, onDownloadSeason, icon = OwnTVIcon.DOWNLOADS, compactIcon = true)
        }
        DetailsActionButton(null, onOpenMenu, icon = OwnTVIcon.MORE, compactIcon = true, modifier = Modifier.focusRequester(focusHandles.more))
    }
    if (targetEpisode != null) {
        val code = formatSeasonEpisodeBadge(targetEpisode.seasonNumber, targetEpisode.episodeNumber)
        val pos = targetProgress?.positionMs ?: 0L
        val dur = targetProgress?.durationMs ?: 0L
        val resumable = canResume(pos, dur, targetCompleted)
        val progFrac = progressFraction(pos, dur, targetCompleted)?.takeIf { resumable }
        val baseLabel = stringResource(if (resumable) R.string.content_resume_episode else R.string.content_play_episode, code)
        val left = targetRemainingSecs?.let { stringResource(R.string.home_time_left, vodRuntime(it)) }
        DetailsActionButton(
            text = if (resumable && left != null) baseLabel + sep + left else baseLabel,
            icon = OwnTVIcon.PLAY, iconFilled = true, primary = true,
            onClick = onPlayTarget, modifier = Modifier.fillMaxWidth().focusRequester(focusHandles.primary),
        )
        if (progFrac != null) DetailsProgressBar(progFrac, Modifier.fillMaxWidth())
    }
    if (showSeasonPicker) {
        DetailsActionButton(
            text = seasonLabel, trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenSeasonPicker, modifier = Modifier.focusRequester(focusHandles.heroSeasonPicker),
        )
    }
}

@Composable
private fun SimilarSeriesRow(
    items: List<SimilarSeriesItem>,
    modifier: Modifier,
    onSelectSeries: (SimilarSeriesItem) -> Unit,
) {
    ContentRow(
        title = stringResource(R.string.details_more_like_this),
        items = items,
        key = { it.series.id },
        modifier = modifier,
    ) { item ->
        PosterCard(
            title = item.displayTitle,
            image = item.posterUrl,
            year = item.year,
            rating = item.rating,
            ratingSource = item.ratingSource,
            showCaption = true,
            onClick = { onSelectSeries(item) },
        )
    }
}

private fun resolveSeriesFields(
    series: SeriesEntity,
    meta: MetadataCacheEntity?,
    mode: MetadataMode,
    seasonLabel: String?,
    localImdbRating: Double?,
): ResolvedSeriesHeader {
    val tmdbWins = mode.tmdbWins
    val cleanedProvider = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name)
    val displayTitle = resolveDetailsTitle(meta?.title, cleanedProvider, series.name, tmdbWins)
    val tmdbPoster = MetadataImages.poster(meta?.posterPath)
    val provPoster = series.posterUrl?.takeIf { it.isNotBlank() }
    val year = (if (tmdbWins) meta?.year else null) ?: effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear) ?: meta?.year
    val tmdbRating = positiveRatingOrNull(meta?.rating)
    val provRating = positiveRatingOrNull(series.rating)
    val imdbRating = positiveRatingOrNull(localImdbRating)
    val (rating, source) = when {
        imdbRating != null -> imdbRating to RatingSource.IMDB
        tmdbWins && tmdbRating != null -> tmdbRating to RatingSource.TMDB
        !tmdbWins && provRating != null -> provRating to RatingSource.PROVIDER
        provRating != null -> provRating to RatingSource.PROVIDER
        tmdbRating != null -> tmdbRating to RatingSource.TMDB
        else -> null to RatingSource.PROVIDER
    }
    val tmdbPlot = meta?.overview?.takeIf { it.isNotBlank() }
    val provPlot = series.plot?.takeIf { it.isNotBlank() }
    return ResolvedSeriesHeader(
        displayTitle = displayTitle,
        logoUrl = MetadataImages.logo(meta?.logoPath),
        backdropUrl = MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: series.backdropUrl?.takeIf { it.isNotBlank() },
        posterUrl = if (tmdbWins) tmdbPoster ?: provPoster else provPoster ?: tmdbPoster,
        year = year?.toString()?.westernDigits(),
        seasonLabel = seasonLabel,
        genres = parseJsonStringList(meta?.genresJson),
        rating = rating,
        ratingSource = source,
        badges = cinematicQualityBadges(series.qualityRank, series.advertisedCapabilities),
        plot = if (tmdbWins) tmdbPlot ?: provPlot else provPlot ?: tmdbPlot,
        cast = MetadataCast.parse(meta?.castJson),
        trailerKey = if (mode.enrich) meta?.trailerKey?.takeIf { it.isNotBlank() } else null,
    )
}
