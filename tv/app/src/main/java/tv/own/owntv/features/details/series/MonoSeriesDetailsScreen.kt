package tv.own.owntv.features.details.series

import org.koin.compose.koinInject
import tv.own.owntv.features.vod.mono.StoredSeasonCounts
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.EpisodeEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.details.SimilarSeriesItem
import tv.own.owntv.features.details.withFresh
import tv.own.owntv.features.details.shared.DetailsFocus
import tv.own.owntv.features.details.shared.DetailsHero
import tv.own.owntv.features.details.shared.DetailsHeroActions
import tv.own.owntv.features.details.shared.DetailsHeroFacts
import tv.own.owntv.features.details.shared.DetailsHeroUi
import tv.own.owntv.features.details.shared.DetailsLayers
import tv.own.owntv.features.details.shared.DetailsMoreContent
import tv.own.owntv.features.details.shared.DetailsOverlay
import tv.own.owntv.features.details.shared.DetailsOverlayReturn
import tv.own.owntv.features.details.shared.DetailsPageState
import tv.own.owntv.features.details.shared.onLayerFocus
import tv.own.owntv.features.details.shared.resumeLabel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.details.formatSeasonEpisodeBadge
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.details.remainingSeconds

/**
 * The series Details page (`docs/design/prime-ux-spec.md`, "Movie & Series Details"), the movie page's
 * structure from the same parts: the backdrop, a full hero whose Play names the episode, and the rows layer
 * with the season row and the episode strip first. Back closes an overlay, then returns to the hero, then
 * leaves the page.
 */
@Composable
internal fun MonoSeriesDetailsScreen(
    series: SeriesEntity,
    vm: SeriesViewModel,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val episodes = rememberSeriesEpisodesUi(vm)
    val ui = rememberSeriesDetailsUi(series, episodes, vm)
    val toast = rememberInAppToast()
    val scope = rememberCoroutineScope()
    val rows = rememberLazyListState()
    val cards = rememberLazyListState()
    // Not keyed: it outlives the pages of a Related stack (A -> B -> Back -> A), so A can restore its card.
    val relatedOpened = remember { mutableStateMapOf<Long, Long>() }
    val page = remember(series.id) {
        DetailsPageState(DetailsFocus(), rows, scope).apply {
            pendingRelated = relatedOpened[series.id]
            collapsed = pendingRelated != null || (restoreFocus && vm.lastPlayedEpisodeId.value != null)
        }
    }
    val strip = remember(series.id) { SeriesStripState(cards) }
    LaunchedEffect(series.id) { vm.onSeriesFocused(series) }
    SeriesFocusEffects(episodes, page, strip, restoreFocus, onRestored)
    RestoreGiveUp(pending = page.pendingRelated != null) {
        relatedOpened.remove(series.id)
        page.pendingRelated = null
        page.toHero()
    }
    // An external player takes the episode away from the app: no player screen opens then.
    val openPlayer = { _: EpisodeEntity -> if (!ui.externalPlayerOn) onFullscreen() }
    val play = { episode: EpisodeEntity, from: Long -> vm.playEpisode(episode, from) { openPlayer(episode) } }
    BackHandler(enabled = page.overlay == DetailsOverlay.NONE) { if (page.collapsed) page.toHero() else onClose() }
    Box(modifier.fillMaxSize().onLayerFocus(onChildFocused)) {
        SeriesDetailsLayers(series, vm, ui, episodes, page, strip, play) { related ->
            vm.openSeries(related.series, push = true) { relatedOpened[series.id] = related.series.id }
        }
    }
    SeriesOverlayHost(series, vm, ui, episodes, page, strip, toast, play, openPlayer)
}

/**
 * Where focus goes by itself: Play when the page opens; the episode just played after the player closes; the
 * episode after the focused one when that left the strip (hidden as watched).
 */
@Composable
private fun SeriesFocusEffects(
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
) {
    var entered by remember(page) { mutableStateOf(false) }
    LaunchedEffect(page, restoreFocus) {
        when {
            restoreFocus && episodes.lastPlayedId != null -> {
                page.collapsed = true
                strip.returning = true
            }
            // Back from a Related title: its card takes focus when placed (the rows' restore), not Play.
            (restoreFocus || !entered) && page.pendingRelated == null -> {
                withFrameNanos { }
                runCatching { page.focus.play.requestFocus() }
            }
        }
        if (restoreFocus && !strip.returning) onRestored()
        entered = true
    }
    LaunchedEffect(strip.returning, episodes.loading, episodes.strip) {
        if (!strip.returning || episodes.loading) return@LaunchedEffect
        strip.last = null
        strip.pending = episodes.lastPlayedId?.takeIf { id -> episodes.strip.any { it.id == id } } ?: episodes.seasonNext?.id
        strip.returning = false
        if (strip.pending == null) page.toHero()
        onRestored()
    }
    RestoreGiveUp(pending = strip.pending != null) {
        strip.pending = null
        page.toHero()
    }
    DetailsOverlayReturn(page)
    LaunchedEffect(episodes.strip, page.overlay) {
        val shown = episodes.strip.map { it.id }
        val lost = strip.focused?.takeIf { it !in shown }
        if (lost != null && (!page.collapsed || page.overlay != DetailsOverlay.NONE)) return@LaunchedEffect
        if (lost != null) {
            strip.pending = episodeAfterLost(strip.shown, lost, shown)
            strip.last = strip.pending
            if (strip.pending == null) runCatching { strip.sort.requestFocus() }
        }
        strip.shown = shown
    }
}

/** The show's hero and rows on the shared [DetailsLayers]. */
@Composable
private fun SeriesDetailsLayers(
    series: SeriesEntity,
    vm: SeriesViewModel,
    storedUi: SeriesDetailsUi,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    play: (EpisodeEntity, Long) -> Unit,
    onOpenRelated: (SimilarSeriesItem) -> Unit,
) {
    val focus = page.focus
    // The hub's loader completes the related shows on screen: their cards, and the focused one's header.
    val relatedFresh by vm.relatedFacts.facts.collectAsStateWithLifecycle()
    val ui = remember(storedUi, relatedFresh) {
        storedUi.copy(similar = storedUi.similar.map { it.withFresh(relatedFresh[it.series.id], storedUi.metadataMode) })
    }
    val related = page.focusedRelated?.let { id -> ui.similar.firstOrNull { it.series.id == id } }
    val seasonCounts = koinInject<StoredSeasonCounts>()
    val storedSeasons by seasonCounts.counts.collectAsStateWithLifecycle()
    LaunchedEffect(storedUi.similar) { seasonCounts.request(storedUi.similar.map { it.series.id }) }
    // Down lands on the season picker; with one season (no picker) on the next-up episode itself.
    val toRows = {
        strip.focused = null
        page.toRows {
            if (!episodes.manySeasons && episodes.strip.isNotEmpty()) strip.toNextUp(episodes)
            else runCatching { focus.firstRow.requestFocus() }
        }
    }
    val heroActions = DetailsHeroActions(
        // No episodes (still loading, or the provider failed): the rows say so and offer Retry.
        onPlay = { episodes.playNext?.let { play(it, episodes.resumeAt(it)) } ?: toRows() },
        onToggleFavorite = { vm.toggleFavorite(series) },
        onTrailer = { page.open(DetailsOverlay.TRAILER, focus.trailer) },
        onDownload = { vm.askBulkDownload(series, episodes.season) },
        onOptions = if (seriesMenuPages(ui, episodes).first.isEmpty()) null else ({ page.open(DetailsOverlay.OPTIONS, focus.options) }),
        onMore = { page.open(DetailsOverlay.MORE, focus.more) },
    )
    val rowActions = SeriesRowActions(
        strip = stripActions(series, vm, episodes, page, strip, play),
        onSeasons = { page.open(DetailsOverlay.SEASONS, strip.season) },
        onSort = { page.open(DetailsOverlay.SORT, strip.sort) },
        onOpenRelated = onOpenRelated,
        onRelatedFocused = { page.focusedRelated = it.series.id; vm.relatedFacts.requestFocused(it.series) },
        onRelatedNeedsFacts = { vm.relatedFacts.request(it.series) },
        onTrailer = { page.open(DetailsOverlay.TRAILER, focus.rowTrailer) },
    )
    DetailsLayers(
        page,
        ownBackdrop = ui.backdropUrl,
        focusedBackdrop = related?.let { it.backdropUrl(ui.metadataMode, relatedFresh[it.series.id]) },
        hero = { DetailsHero(heroUi(ui, episodes), focus, heroActions, toRows, { top -> page.bandTopInRoot = top }, it) },
        rows = {
            val info = related?.focusContent(ui.metadataMode, relatedFresh[related.series.id], storedSeasons[related.series.id])
            SeriesDetailsRows(series, ui, episodes, page, strip, rowActions, info, it)
        },
        more = {
            val episode = episodes.all.firstOrNull { it.id == strip.focused }.takeIf { page.overlay == DetailsOverlay.EPISODE_DETAILS }
            if (episode != null) episodeMoreContent(series, ui, episodes, episode) else seriesMoreContent(ui)
        },
    )
}

private fun stripActions(
    series: SeriesEntity,
    vm: SeriesViewModel,
    episodes: SeriesEpisodesUi,
    page: DetailsPageState,
    strip: SeriesStripState,
    play: (EpisodeEntity, Long) -> Unit,
) = SeriesStripActions(
    onPlay = { play(it, episodes.resumeAt(it)) },
    onHold = { page.open(DetailsOverlay.EPISODE, strip.card) },
    onFocused = vm::onEpisodeFocused,
    onUp = { runCatching { (if (episodes.manySeasons) strip.season else strip.sort).requestFocus() } },
    // Retry leaves the screen while the episodes load: focus waits on Sort, then goes to the strip.
    onRetry = { runCatching { strip.sort.requestFocus() }; vm.openSeries(series); strip.returning = true },
)

/** What the shared hero draws for the show: Play names the episode, "Play S1 E1" or "Resume S2 E4 · time left". */
@Composable
private fun heroUi(ui: SeriesDetailsUi, episodes: SeriesEpisodesUi): DetailsHeroUi {
    val next = episodes.playNext
    val code = next?.let { formatSeasonEpisodeBadge(it.seasonNumber, it.episodeNumber) }
    val saved = next?.let { episodes.progress[it.id] }
    val resumable = next != null && episodes.resumeAt(next) > 0L
    val length = saved?.durationMs ?: 0L
    return DetailsHeroUi(
        title = ui.title, logoUrl = ui.logoUrl, isFavorite = ui.isFavorite, hasTrailer = ui.trailerKey != null,
        playLabel = when {
            code == null -> stringResource(R.string.content_play)
            resumable -> resumeLabel(
                stringResource(R.string.content_resume_episode, code),
                remainingSeconds(saved?.positionMs ?: 0L, length, completed = false),
            )
            else -> stringResource(R.string.content_play_episode, code)
        },
        progress = if (resumable) progressFraction(saved?.positionMs ?: 0L, length, completed = false) else null,
        // The season on screen; the confirmation names it too.
        downloadLabel = if (ui.downloadsAllowed && episodes.seasons.isNotEmpty()) {
            stringResource(R.string.content_download_season) + stringResource(R.string.content_epg_bits_separator) + seasonLabel(episodes.season)
        } else {
            null
        },
        genres = ui.genres, rating = ui.rating, ratingSource = ui.ratingSource,
        length = ui.seasonsLabel, year = ui.year, facts = ui.facts,
    )
}

/** The show's "More" overlay content: everything the hero shortens, in full. */
@Composable
private fun seriesMoreContent(ui: SeriesDetailsUi) = DetailsMoreContent(
    title = ui.title,
    logoUrl = ui.logoUrl,
    overview = ui.facts.overview,
    genres = ui.genres,
    sections = ui.facts.sections,
    factsLine = {
        DetailsHeroFacts(
            genres = emptyList(), rating = ui.rating, ratingSource = ui.ratingSource,
            length = ui.seasonsLabel, year = ui.year, badges = ui.facts.badges,
        )
    },
)
