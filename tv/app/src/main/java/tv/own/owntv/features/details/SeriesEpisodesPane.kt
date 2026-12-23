@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)

package tv.own.owntv.features.details

import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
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
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.PlaybackProgressEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.ui.components.edgeScrollSpec
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.chNavPaging
import tv.own.owntv.ui.components.mono.EmptyState
import tv.own.owntv.ui.components.mono.ErrorState
import tv.own.owntv.ui.components.mono.ArtworkSkeleton
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class SeriesEpisodeItemType { CARD }

private val EPISODE_INFO_HEIGHT = 116.dp

/**
 * Prime Video horizontal 16:9 Episodes section: season dropdown + sort button, fixed-height
 * focused-episode info panel, and horizontal thumbnail strip with backdrop visible behind.
 */
@Composable
internal fun SeriesEpisodesSection(
    series: SeriesEntity,
    activeSeasonLabel: String,
    episodesDescending: Boolean,
    visibleEpisodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    loading: Boolean,
    episodesFailure: String?,
    tmdbWins: Boolean,
    selectedEpisode: EpisodeEntity?,
    contextEpisodeId: Long?,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    horizontalPad: Dp,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    durationSecs: (EpisodeEntity) -> Int?,
    secondsLeft: (EpisodeEntity) -> Int?,
    onOpenSeasonPicker: () -> Unit,
    onOpenSorting: () -> Unit,
    onRetry: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onJumpEpisode: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val focusedEpisode = remember(visibleEpisodes, selectedEpisode?.id, targetFocusId) {
        visibleEpisodes.firstOrNull { it.id == selectedEpisode?.id }
            ?: visibleEpisodes.firstOrNull { it.id == targetFocusId }
            ?: visibleEpisodes.firstOrNull()
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(spacing.sm)) {
        SeriesEpisodesToolbar(activeSeasonLabel, episodesDescending, horizontalPad, focusHandles, onOpenSeasonPicker, onOpenSorting)
        if (focusedEpisode != null) {
            FocusedEpisodeInfoPanel(
                series, focusedEpisode, seasonMeta[focusedEpisode.id], tmdbWins,
                focusedEpisode.id in completedIds, durationSecs(focusedEpisode), secondsLeft(focusedEpisode), horizontalPad,
            )
        } else if (visibleEpisodes.isNotEmpty() || loading) {
            Box(Modifier.fillMaxWidth().height(EPISODE_INFO_HEIGHT))
        }
        SeriesEpisodesStripViewport(
            series, visibleEpisodes, seasonMeta, episodeProgress, completedIds, targetFocusId, loading, episodesFailure,
            selectedEpisode, contextEpisodeId, chNavEnabled, chNavUpSkip, chNavDownSkip, horizontalPad, epRowState,
            focusHandles, onRetry, onStartEpisode, onEpisodeFocused, onOpenEpisodeMenu, onJumpEpisode,
        )
    }
}

@Composable
private fun SeriesEpisodesToolbar(
    seasonLabel: String,
    episodesDescending: Boolean,
    horizontalPad: Dp,
    focusHandles: SeriesFocusHandles,
    onOpenSeasonPicker: () -> Unit,
    onOpenSorting: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPad).focusGroup(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DetailsActionButton(
            text = seasonLabel,
            trailingIcon = OwnTVIcon.CHEVRON_DOWN,
            onClick = onOpenSeasonPicker,
            modifier = Modifier.focusRequester(focusHandles.seasonPicker),
        )
        DetailsActionButton(
            text = stringResource(if (episodesDescending) R.string.content_newest_first else R.string.content_oldest_first),
            icon = OwnTVIcon.SORT,
            onClick = onOpenSorting,
            modifier = Modifier.focusRequester(focusHandles.sort),
        )
    }
}

@Composable
private fun FocusedEpisodeInfoPanel(
    series: SeriesEntity,
    ep: EpisodeEntity,
    meta: MetadataCacheEntity?,
    tmdbWins: Boolean,
    watched: Boolean,
    durationSecs: Int?,
    secondsLeft: Int?,
    horizontalPad: Dp,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val fallbackTitle = stringResource(R.string.player_episode_number, ep.episodeNumber)
    val title = cleanEpisodeTitle(ep, series, meta, tmdbWins, fallbackTitle)
    val plot = if (tmdbWins) meta?.overview ?: ep.plot else ep.plot?.takeIf { it.isNotBlank() } ?: meta?.overview
    val metaLine = episodeMetaLine(rememberEpisodeAirDate(ep, meta), durationSecs, secondsLeft, watched)
    Column(
        Modifier.fillMaxWidth().height(EPISODE_INFO_HEIGHT).padding(horizontal = horizontalPad),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        FocusedEpisodeTitleRow(ep.seasonNumber, ep.episodeNumber, title)
        if (metaLine.isNotBlank()) {
            MonoText(
                metaLine, style = typography.meta, color = colors.onSurfaceMuted, maxLines = 1,
                overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, textDirection = TextDirection.Content,
            )
        }
        if (!plot.isNullOrBlank()) {
            MonoText(
                plot, Modifier.widthIn(max = 760.dp), style = typography.body, color = colors.onSurfaceMuted,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, textDirection = TextDirection.Content,
            )
        }
    }
}

@Composable
private fun FocusedEpisodeTitleRow(seasonNumber: Int, episodeNumber: Int, title: String) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.background(colors.surfaceVariant, MonoThemeTokens.shapes.small).padding(horizontal = spacing.sm, vertical = 2.dp)) {
            MonoText(
                formatSeasonEpisodeBadge(seasonNumber, episodeNumber), style = typography.meta,
                color = colors.onBackground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        MonoText(
            title, Modifier.weight(1f, fill = false), style = typography.heading, color = colors.onBackground,
            maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Start, textDirection = TextDirection.Content,
        )
    }
}

@Composable
private fun SeriesEpisodesStripViewport(
    series: SeriesEntity,
    visibleEpisodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    loading: Boolean,
    episodesFailure: String?,
    selectedEpisode: EpisodeEntity?,
    contextEpisodeId: Long?,
    chNavEnabled: Boolean,
    chNavUpSkip: Int,
    chNavDownSkip: Int,
    horizontalPad: Dp,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    onRetry: () -> Unit,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    onJumpEpisode: (Int) -> Unit,
) {
    var stripFocused by remember { mutableStateOf(false) }
    val areaModifier = Modifier
        .fillMaxWidth()
        .onFocusChanged { stripFocused = it.hasFocus }
        .chNavPaging(
            enabled = chNavEnabled, upSkip = chNavUpSkip, downSkip = chNavDownSkip,
            isFocused = { stripFocused }, lastIndex = { visibleEpisodes.lastIndex },
            currentTargetIndex = {
                val sel = selectedEpisode
                if (sel != null) visibleEpisodes.indexOfFirst { it.id == sel.id }
                else epRowState.firstVisibleItemIndex
            },
            onJumpToIndex = onJumpEpisode,
        )
    when {
        // The strip's own padding, gap and 16:9 cards (no caption), so nothing moves when they arrive.
        loading && visibleEpisodes.isEmpty() -> Row(
            areaModifier
                .wrapContentWidth(Alignment.Start, unbounded = true)
                .padding(start = horizontalPad, top = MonoThemeTokens.spacing.sm, bottom = MonoThemeTokens.spacing.md),
            horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.lg),
        ) {
            repeat(6) { ArtworkSkeleton(CardSizes.landscapeWidth, CardSizes.landscapeHeight) }
        }
        visibleEpisodes.isEmpty() -> SeriesEpisodesEmptyOrError(episodesFailure, focusHandles, onRetry, areaModifier.padding(horizontal = horizontalPad))
        else -> SeriesEpisodesRow(
            series = series, episodes = visibleEpisodes, seasonMeta = seasonMeta,
            episodeProgress = episodeProgress, completedIds = completedIds, targetFocusId = targetFocusId,
            contextEpisodeId = contextEpisodeId, horizontalPad = horizontalPad, epRowState = epRowState,
            focusHandles = focusHandles, onStartEpisode = onStartEpisode,
            onEpisodeFocused = onEpisodeFocused, onOpenEpisodeMenu = onOpenEpisodeMenu, modifier = areaModifier,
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
    Box(modifier.padding(vertical = MonoThemeTokens.spacing.lg), contentAlignment = Alignment.Center) {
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
private fun SeriesEpisodesRow(
    series: SeriesEntity,
    episodes: List<EpisodeEntity>,
    seasonMeta: Map<Long, MetadataCacheEntity>,
    episodeProgress: Map<Long, PlaybackProgressEntity>,
    completedIds: Set<Long>,
    targetFocusId: Long?,
    contextEpisodeId: Long?,
    horizontalPad: Dp,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    onStartEpisode: (EpisodeEntity) -> Unit,
    onEpisodeFocused: (EpisodeEntity) -> Unit,
    onOpenEpisodeMenu: (EpisodeEntity) -> Unit,
    modifier: Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    CompositionLocalProvider(LocalBringIntoViewSpec provides edgeScrollSpec) {
        LazyRow(
            state = epRowState,
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
            contentPadding = PaddingValues(start = horizontalPad, end = horizontalPad, top = spacing.sm, bottom = spacing.md),
            modifier = modifier
                .focusProperties {
                    onEnter = {
                        val req = when {
                            contextEpisodeId != null && episodes.any { it.id == contextEpisodeId } -> focusHandles.contextEpisode
                            targetFocusId != null && episodes.any { it.id == targetFocusId } -> focusHandles.selectedEpisode
                            else -> focusHandles.firstEpisode
                        }
                        runCatching { req.requestFocus() }
                    }
                }
                .focusGroup(),
        ) {
            itemsIndexed(episodes, key = { _, ep -> ep.id }, contentType = { _, _ -> SeriesEpisodeItemType.CARD }) { index, ep ->
                val meta = seasonMeta[ep.id]
                val completed = ep.id in completedIds
                val prog = episodeProgress[ep.id]
                EpisodeStripCard(
                    seasonNumber = ep.seasonNumber,
                    episodeNumber = ep.episodeNumber,
                    stillUrl = episodeStillUrl(ep, meta, series, EPISODE_STILL_STRIP_SIZE),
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
    activeSeason: Int,
    seriesOrder: SeriesViewModel.SeriesOrder,
    visibleEpisodes: List<EpisodeEntity>,
    targetEpisodeId: Long?,
    pendingSeasonStripFocus: Boolean,
    onSeasonStripFocused: () -> Unit,
    pageListState: LazyListState,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
    onRestored: () -> Unit,
) {
    var initialFocused by remember(seriesId) { mutableStateOf(false) }
    LaunchedEffect(seriesId, restoreFocus) {
        if (restoreFocus || initialFocused) return@LaunchedEffect
        initialFocused = true
        pageListState.scrollToItem(0)
        withFrameNanos { }
        runCatching { focusHandles.primary.requestFocus() }
    }
    LaunchedEffect(seriesId, loading, activeSeason, seriesOrder, targetEpisodeId, visibleEpisodes.size) {
        if (loading || visibleEpisodes.isEmpty()) return@LaunchedEffect
        val idx = targetEpisodeId?.let { id -> visibleEpisodes.indexOfFirst { it.id == id } } ?: 0
        runCatching { epRowState.scrollToItem(idx.coerceAtLeast(0)) }
        if (pendingSeasonStripFocus) {
            delay(40)
            withFrameNanos { }
            if (!runCatching { focusHandles.selectedEpisode.requestFocus() }.getOrDefault(false)) {
                runCatching { focusHandles.firstEpisode.requestFocus() }
            }
            onSeasonStripFocused()
        }
    }
    LaunchedEffect(restoreFocus, loading, visibleEpisodes.size) {
        if (!restoreFocus || loading) return@LaunchedEffect
        focusSeriesStripTarget(visibleEpisodes, targetEpisodeId, epRowState, focusHandles)
        onRestored()
    }
}

private suspend fun focusSeriesStripTarget(
    visibleEpisodes: List<EpisodeEntity>,
    targetEpisodeId: Long?,
    epRowState: LazyListState,
    focusHandles: SeriesFocusHandles,
) {
    if (visibleEpisodes.isNotEmpty()) {
        val idx = targetEpisodeId?.let { id -> visibleEpisodes.indexOfFirst { it.id == id } } ?: -1
        delay(60)
        if (idx >= 0) {
            runCatching { epRowState.scrollToItem(idx) }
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
