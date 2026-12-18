@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package tv.own.owntv.features.details

import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed as gridItemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.live.edgeScrollSpec
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.LandscapeSkeleton
import tv.own.owntv.ui.components.mono.RowSkeleton
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class SeriesEpisodeItemType { CARD, ROW }

private const val GRID_TILE_TARGET_DP = 210f

@Composable
internal fun SeriesEpisodesViewport(
    series: SeriesEntity,
    visibleEpisodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    loading: Boolean,
    episodesFailure: String?,
    isGrid: Boolean,
    tmdbWins: Boolean,
    selectedEpisode: EpisodeEntity?,
    contextEpisodeId: Long?,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    horizontalPad: Dp,
    epGridState: LazyGridState,
    epListState: LazyListState,
    focusHandles: SeriesFocusHandles,
    durationSecs: (EpisodeEntity) -> Int?,
    secondsLeft: (EpisodeEntity) -> Int?,
    onRetry: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onJumpEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    var epPaneFocused by remember { mutableStateOf(false) }
    val areaModifier = modifier
        .onFocusChanged { epPaneFocused = it.hasFocus }
        .chNavPaging(
            enabled = chNavEnabled, upSkip = chNavUpSkip, downSkip = chNavDownSkip,
            isFocused = { epPaneFocused }, lastIndex = { visibleEpisodes.lastIndex },
            currentTargetIndex = {
                val sel = selectedEpisode
                if (sel != null) visibleEpisodes.indexOfFirst { it.id == sel.id }
                else if (isGrid) epGridState.firstVisibleItemIndex else epListState.firstVisibleItemIndex
            },
            onJumpToIndex = onJumpEpisode,
        )
    when {
        loading && visibleEpisodes.isEmpty() -> Box(areaModifier.padding(top = MonoThemeTokens.spacing.md)) {
            RowSkeleton(4) { LandscapeSkeleton() }
        }
        visibleEpisodes.isEmpty() -> SeriesEpisodesEmptyOrError(episodesFailure, focusHandles, onRetry, areaModifier)
        isGrid -> SeriesEpisodesGrid(
            series = series, episodes = visibleEpisodes, seasonMeta = seasonMeta,
            episodeProgress = episodeProgress, completedIds = completedIds, targetFocusId = targetFocusId,
            tmdbWins = tmdbWins, contextEpisodeId = contextEpisodeId, horizontalPad = horizontalPad,
            epGridState = epGridState, focusHandles = focusHandles, durationSecs = durationSecs,
            secondsLeft = secondsLeft, onStartEpisode = onStartEpisode,
            onEpisodeFocused = onEpisodeFocused, onOpenEpisodeMenu = onOpenEpisodeMenu, modifier = areaModifier,
        )
        else -> SeriesEpisodesList(
            series = series, episodes = visibleEpisodes, seasonMeta = seasonMeta,
            episodeProgress = episodeProgress, completedIds = completedIds, targetFocusId = targetFocusId,
            tmdbWins = tmdbWins, contextEpisodeId = contextEpisodeId, horizontalPad = horizontalPad,
            epListState = epListState, focusHandles = focusHandles, durationSecs = durationSecs,
            onStartEpisode = onStartEpisode, onEpisodeFocused = onEpisodeFocused,
            onOpenEpisodeMenu = onOpenEpisodeMenu, modifier = areaModifier,
        )
    }
}

@Composable
private fun SeriesEpisodesEmptyOrError(
    episodesFailure: String?,
    focusHandles: SeriesFocusHandles,
    onRetry: () -> Unit,
    modifier: Modifier,
) {
    Box(modifier, contentAlignment = Alignment.Center) {
        if (episodesFailure != null) {
            ErrorState(
                title = stringResource(R.string.content_no_episodes),
                message = stringResource(R.string.content_episodes_load_failed, episodesFailure),
                retryLabel = stringResource(R.string.common_retry),
                onRetry = onRetry,
                buttonModifier = Modifier.focusRequester(focusHandles.retry),
            )
        } else {
            EmptyState(stringResource(R.string.content_no_episodes), stringResource(R.string.content_seasons))
        }
    }
}

@Composable
private fun SeriesEpisodesGrid(
    series: SeriesEntity,
    episodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    tmdbWins: Boolean,
    contextEpisodeId: Long?,
    horizontalPad: Dp,
    epGridState: LazyGridState,
    focusHandles: SeriesFocusHandles,
    durationSecs: (EpisodeEntity) -> Int?,
    secondsLeft: (EpisodeEntity) -> Int?,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    BoxWithConstraints(modifier) {
        val rowW = (maxWidth - horizontalPad * 2).coerceAtLeast(240.dp)
        val columns = ((rowW + spacing.lg) / (GRID_TILE_TARGET_DP.dp + spacing.lg)).toInt().coerceAtLeast(2)
        val tileW = (rowW - spacing.lg * (columns - 1)) / columns
        CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
            LazyVerticalGrid(
                state = epGridState,
                columns = GridCells.Fixed(columns),
                horizontalArrangement = Arrangement.spacedBy(spacing.lg),
                verticalArrangement = Arrangement.spacedBy(spacing.lg),
                contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = spacing.md, bottom = spacing.xxl),
                modifier = Modifier.fillMaxSize(),
            ) {
                gridItemsIndexed(episodes, key = { _, ep -> ep.id }, contentType = { _, _ -> SeriesEpisodeItemType.CARD }) { index, ep ->
                    val meta = seasonMeta[ep.id]
                    val completed = ep.id in completedIds
                    val prog = episodeProgress[ep.id]
                    val title = cleanEpisodeTitle(ep, series, meta, tmdbWins, stringResource(R.string.player_episode_number, ep.episodeNumber))
                    EpisodeLandscapeCard(
                        episodeNumber = ep.episodeNumber,
                        title = title,
                        metaLine = episodeMetaLine(rememberEpisodeAirDate(ep, meta), durationSecs(ep), secondsLeft(ep), watched = false),
                        stillUrl = episodeStillUrl(ep, meta, series, EPISODE_STILL_GRID_SIZE),
                        watched = completed,
                        progress = progressFraction(prog?.positionMs ?: 0L, prog?.durationMs ?: 0L, completed),
                        width = tileW,
                        onClick = { onStartEpisode(ep) },
                        onLongClick = { onOpenEpisodeMenu(ep) },
                        modifier = episodeItemModifier(index, ep, targetFocusId, contextEpisodeId, focusHandles, onEpisodeFocused, onOpenEpisodeMenu),
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesEpisodesList(
    series: SeriesEntity,
    episodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    tmdbWins: Boolean,
    contextEpisodeId: Long?,
    horizontalPad: Dp,
    epListState: LazyListState,
    focusHandles: SeriesFocusHandles,
    durationSecs: (EpisodeEntity) -> Int?,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        LazyColumn(
            state = epListState,
            verticalArrangement = Arrangement.spacedBy(spacing.md),
            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = spacing.md, bottom = spacing.xxl),
            modifier = modifier,
        ) {
            itemsIndexed(episodes, key = { _, ep -> ep.id }, contentType = { _, _ -> SeriesEpisodeItemType.ROW }) { index, ep ->
                val meta = seasonMeta[ep.id]
                val completed = ep.id in completedIds
                val prog = episodeProgress[ep.id]
                val title = cleanEpisodeTitle(ep, series, meta, tmdbWins, stringResource(R.string.player_episode_number, ep.episodeNumber))
                val plot = if (tmdbWins) meta?.overview ?: ep.plot else ep.plot?.takeIf { it.isNotBlank() } ?: meta?.overview
                EpisodeListCard(
                    episodeNumber = ep.episodeNumber,
                    title = title,
                    metaLine = episodeMetaLine(rememberEpisodeAirDate(ep, meta), durationSecs(ep), null, watched = completed),
                    plot = plot,
                    stillUrl = episodeStillUrl(ep, meta, series, EPISODE_STILL_LIST_SIZE),
                    watched = completed,
                    progress = progressFraction(prog?.positionMs ?: 0L, prog?.durationMs ?: 0L, completed),
                    onClick = { onStartEpisode(ep) },
                    onLongClick = { onOpenEpisodeMenu(ep) },
                    modifier = episodeItemModifier(index, ep, targetFocusId, contextEpisodeId, focusHandles, onEpisodeFocused, onOpenEpisodeMenu),
                )
            }
        }
    }
}

private fun episodeItemModifier(
    index: Int,
    ep: EpisodeEntity,
    targetFocusId: Long?,
    contextEpisodeId: Long?,
    focusHandles: SeriesFocusHandles,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
): Modifier = Modifier
    .then(if (ep.id == targetFocusId) Modifier.focusRequester(focusHandles.selectedEpisode) else Modifier)
    .then(if (index == 0) Modifier.focusRequester(focusHandles.firstEpisode) else Modifier)
    .then(if (ep.id == contextEpisodeId) Modifier.focusRequester(focusHandles.contextEpisode) else Modifier)
    .onFocusChanged { if (it.isFocused) onEpisodeFocused(ep) }
    .onPreviewKeyEvent { e ->
        if (e.type == KeyEventType.KeyDown && e.key == Key.Menu) {
            onOpenEpisodeMenu(ep)
            true
        } else {
            false
        }
    }

@Composable
internal fun SeriesDetailsFocusEffects(
    seriesId: Long,
    loading: Boolean,
    restoreFocus: Boolean,
    seasons: List<Int>,
    activeSeason: Int,
    seriesOrder: SeriesViewModel.SeriesOrder,
    visibleEpisodes: List<EpisodeEntity>,
    targetEpisodeId: Long?,
    isGrid: Boolean,
    epGridState: LazyGridState,
    epListState: LazyListState,
    seasonRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    onRestored: () -> Unit,
) {
    var initialFocused by remember(seriesId) { mutableStateOf(false) }
    LaunchedEffect(seriesId, loading, visibleEpisodes.isNotEmpty(), restoreFocus) {
        if (loading || initialFocused) return@LaunchedEffect
        initialFocused = true
        if (restoreFocus) return@LaunchedEffect
        focusSeriesTarget(visibleEpisodes, targetEpisodeId, isGrid, epGridState, epListState, focusHandles)
    }
    LaunchedEffect(restoreFocus, loading, visibleEpisodes.size) {
        if (!restoreFocus || loading) return@LaunchedEffect
        focusSeriesTarget(visibleEpisodes, targetEpisodeId, isGrid, epGridState, epListState, focusHandles)
        onRestored()
    }
    var orderSeen by remember(seriesId) { mutableStateOf(false) }
    LaunchedEffect(seriesOrder, activeSeason) {
        if (orderSeen) runCatching { if (isGrid) epGridState.scrollToItem(0) else epListState.scrollToItem(0) }
        else orderSeen = true
    }
    LaunchedEffect(activeSeason, seasons.size) {
        if (seasons.size > 1) {
            val idx = seasons.indexOf(activeSeason)
            if (idx >= 0) runCatching { seasonRowState.scrollToItem(idx) }
        }
    }
}

private suspend fun focusSeriesTarget(
    visibleEpisodes: List<EpisodeEntity>,
    targetEpisodeId: Long?,
    isGrid: Boolean,
    epGridState: LazyGridState,
    epListState: LazyListState,
    focusHandles: SeriesFocusHandles,
) {
    if (visibleEpisodes.isNotEmpty()) {
        val idx = targetEpisodeId?.let { id -> visibleEpisodes.indexOfFirst { it.id == id } } ?: -1
        delay(60)
        if (idx >= 0) {
            runCatching { if (isGrid) epGridState.scrollToItem(idx) else epListState.scrollToItem(idx) }
            withFrameNanos { }
            runCatching { focusHandles.selectedEpisode.requestFocus() }
        } else {
            runCatching { focusHandles.firstEpisode.requestFocus() }
        }
    } else {
        withFrameNanos { }
        if (!runCatching { focusHandles.retry.requestFocus() }.getOrDefault(false)) {
            runCatching { focusHandles.primary.requestFocus() }
        }
    }
}

internal fun pickSeriesFocusEpisodeId(
    visibleEpisodes: List<EpisodeEntity>,
    nextUpId: Long?,
    lastPlayedId: Long?,
    completedIds: Set<Long>,
    restoreFocus: Boolean,
): Long? {
    val hasNext = nextUpId != null && visibleEpisodes.any { it.id == nextUpId }
    val hasLast = lastPlayedId != null && visibleEpisodes.any { it.id == lastPlayedId }
    return if (restoreFocus) {
        when {
            hasLast && lastPlayedId !in completedIds -> lastPlayedId
            hasNext -> nextUpId
            hasLast -> lastPlayedId
            else -> visibleEpisodes.firstOrNull()?.id
        }
    } else {
        when {
            hasNext -> nextUpId
            hasLast -> lastPlayedId
            else -> visibleEpisodes.firstOrNull()?.id
        }
    }
}
