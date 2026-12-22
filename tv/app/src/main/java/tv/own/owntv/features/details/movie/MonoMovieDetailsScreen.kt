package tv.own.owntv.features.details.movie

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.rememberCoroutineScope
import tv.own.owntv.features.details.SimilarMovieItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.mono.MonoTrailerScreen
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.mono.rememberFocusedBounds
import tv.own.owntv.ui.components.mono.trackFocusedBounds
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.features.shell.components.vodRuntime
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
import tv.own.owntv.features.details.shared.TmdbNamePanel
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.details.shared.DeleteSubtitlesPanel

/**
 * The movie Details page (`docs/design/prime-ux-spec.md`, "Movie & Series Details"): the page's backdrop (a
 * focused Related title's over its rows), a full hero, and rows below it. Back closes an overlay first, then
 * returns from the rows to the hero, then leaves the page.
 */
@Composable
internal fun MonoMovieDetailsScreen(
    movie: MovieEntity,
    vm: MovieViewModel,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var removedSubs by remember(movie.id) { mutableStateOf(emptySet<Long>()) }
    val ui = rememberMovieDetailsUi(movie, vm, removedSubs)
    val toast = rememberInAppToast()
    val focused = rememberFocusedBounds()
    val scope = rememberCoroutineScope()
    val rows = rememberLazyListState()
    // Not keyed: it outlives the pages of a Related stack (A -> B -> Back -> A), so A can restore its card.
    val relatedOpened = remember { mutableStateMapOf<Long, Long>() }
    val page = remember(movie.id) {
        DetailsPageState(DetailsFocus(), rows, scope).apply {
            pendingRelated = relatedOpened[movie.id]
            collapsed = pendingRelated != null
        }
    }
    MovieDetailsFocusEffects(movie, vm, page, restoreFocus, onRestored)
    RestoreGiveUp(pending = page.pendingRelated != null) {
        relatedOpened.remove(movie.id)
        page.pendingRelated = null
        page.toHero()
    }
    val goFullscreen = { if (!ui.externalPlayerOn || isJellyfinCatalogItem(movie.streamUrl)) onFullscreen() }
    BackHandler(enabled = page.overlay == DetailsOverlay.NONE) { if (page.collapsed) page.toHero() else onClose() }
    Box(modifier.fillMaxSize().onLayerFocus(onChildFocused).trackFocusedBounds(focused)) {
        MovieDetailsLayers(movie, vm, ui, page, toast, goFullscreen) { related ->
            relatedOpened[movie.id] = related.movie.id
            vm.openMovie(related.movie, push = true)
        }
        MonoToast(toast, avoid = focused)
    }
    MovieDetailsOverlayHost(
        movie, vm, ui, page.overlay, toast,
        onSwitch = { page.overlay = it },
        onStartOver = {
            page.returnFocus = null
            page.overlay = DetailsOverlay.NONE
            vm.play(movie, 0L)
            goFullscreen()
        },
        onSubtitlesChanged = { remaining -> removedSubs = removedSubs + (ui.subtitles - remaining.toSet()).map { it.cacheId } },
    )
}

@Composable
private fun MovieDetailsFocusEffects(movie: MovieEntity, vm: MovieViewModel, page: DetailsPageState, restoreFocus: Boolean, onRestored: () -> Unit) {
    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    LaunchedEffect(movie.id, restoreFocus) {
        // Back from a Related title: its card takes focus when placed (the rows' restore), not Play.
        if (page.pendingRelated == null) {
            withFrameNanos { }
            runCatching { page.focus.play.requestFocus() }
        }
        if (restoreFocus) onRestored()
    }
    DetailsOverlayReturn(page)
}

/** The movie's hero and rows on the shared [DetailsLayers]. */
@Composable
private fun MovieDetailsLayers(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    page: DetailsPageState,
    toast: InAppToastState,
    goFullscreen: () -> Unit,
    onOpenRelated: (SimilarMovieItem) -> Unit,
) {
    // The hub's loader completes a focused related title's row (runtime, age rating) for its header.
    val relatedFresh by vm.relatedFacts.facts.collectAsStateWithLifecycle()
    val related = page.focusedRelated?.let { id -> ui.similar.firstOrNull { it.movie.id == id } }
    val heroActions = movieHeroActions(movie, vm, ui, page, toast, goFullscreen)
    val rowActions = MovieRowActions(
        onOpenRelated = onOpenRelated,
        onRelatedFocused = { item ->
            page.focusedRelated = item?.movie?.id
            item?.let { vm.relatedFacts.requestFocused(it.movie) }
        },
        onTrailer = { page.open(DetailsOverlay.TRAILER, page.focus.rowTrailer) },
        onUpFromFirstRow = page::toHero,
    )
    val hasRows = ui.rows().isNotEmpty()
    DetailsLayers(
        page,
        ownBackdrop = ui.backdropUrl,
        focusedBackdrop = related?.let { it.backdropUrl(ui.metadataMode, relatedFresh[it.movie.id]) },
        hero = { modifier ->
            DetailsHero(ui.heroUi(), page.focus, heroActions, if (hasRows) ({ page.toRows() }) else null, { page.bandTopInRoot = it }, modifier)
        },
        rows = if (!hasRows) null else { modifier ->
            val info = related?.focusContent(ui.metadataMode, relatedFresh[related.movie.id]) ?: ui.focusContent()
            MovieDetailsRows(ui, info, page, rowActions, modifier)
        },
        more = { movieMoreContent(ui) },
    )
}

@Composable
private fun movieHeroActions(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    page: DetailsPageState,
    toast: InAppToastState,
    goFullscreen: () -> Unit,
): DetailsHeroActions {
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)
    return DetailsHeroActions(
        onPlay = { vm.play(movie, if (ui.resumable) ui.positionMs else 0L); goFullscreen() },
        onToggleFavorite = { vm.toggleFavorite(movie) },
        onTrailer = { page.open(DetailsOverlay.TRAILER, page.focus.trailer) },
        onDownload = { if (ui.alreadyDownloaded) toast.show(alreadyDownloaded) else vm.download(movie) },
        onOptions = { page.open(DetailsOverlay.OPTIONS, page.focus.options) },
        onMore = { page.open(DetailsOverlay.MORE, page.focus.more) },
    )
}

/** What the shared hero draws for the movie. */
@Composable
private fun MovieDetailsUi.heroUi() = DetailsHeroUi(
    title = title, logoUrl = logoUrl, isFavorite = isFavorite, hasTrailer = trailerKey != null,
    playLabel = if (resumable) resumeLabel(stringResource(R.string.common_resume), remainingSecs) else stringResource(R.string.content_play),
    progress = progress, downloadLabel = stringResource(R.string.content_download),
    genres = genres, rating = rating, ratingSource = ratingSource,
    length = facts.runtimeSecs?.let { vodRuntime(it) }, year = year, facts = facts,
)

@Composable
private fun MovieDetailsOverlayHost(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    overlay: DetailsOverlay,
    toast: InAppToastState,
    onSwitch: (DetailsOverlay) -> Unit,
    onStartOver: () -> Unit,
    onSubtitlesChanged: (List<tv.own.owntv.core.database.dao.LinkedSubtitle>) -> Unit,
) {
    val close = { onSwitch(DetailsOverlay.NONE) }
    // Back from the subtitles' panel returns to the row that opened it.
    var fromSubtitles by remember { mutableStateOf(false) }
    LaunchedEffect(overlay) { if (overlay == DetailsOverlay.NONE) fromSubtitles = false }
    when (overlay) {
        DetailsOverlay.OPTIONS -> MovieOptionsPanel(
            movie, ui, vm, toast,
            MovieOptionsCallbacks(
                onStartOver = onStartOver,
                onSetTmdbName = { onSwitch(DetailsOverlay.TMDB_NAME) },
                onDeleteSubtitles = { onSwitch(DetailsOverlay.DELETE_SUBS) },
                onDismiss = close,
            ),
            focusSubtitles = fromSubtitles,
        )
        DetailsOverlay.TMDB_NAME -> {
            val researching = stringResource(R.string.content_researching_tmdb)
            TmdbNamePanel(
                load = { vm.movieTmdbNamePrefill(movie).let { TmdbName(it.title, it.year, it.hasOverride) } },
                onSave = { title, year -> close(); vm.setMovieTmdbName(movie, title, year); toast.show(researching) },
                onClear = { close(); vm.clearMovieTmdbName(movie); toast.show(researching) },
                onDismiss = close,
            )
        }
        DetailsOverlay.DELETE_SUBS -> DeleteSubtitlesPanel(
            ui.subtitles,
            onDelete = { deleted ->
                vm.deleteSubtitle(deleted.cacheId)
                val remaining = ui.subtitles.filterNot { it.cacheId == deleted.cacheId }
                onSubtitlesChanged(remaining)
                if (remaining.isEmpty()) close()
            },
            onBack = { fromSubtitles = true; onSwitch(DetailsOverlay.OPTIONS) },
        )
        // The keys it opened with: a background refresh of old keys must not restart a playing trailer.
        DetailsOverlay.TRAILER -> remember { ui.trailerKey }?.let { key ->
            val cantPlay = stringResource(R.string.player_trailer_blocked_title)
            MonoTrailerScreen(videoKey = key, title = ui.title, onFailed = { toast.show(cantPlay, kind = ToastKind.ERROR); close() }, onExit = close)
        } ?: LaunchedEffect(Unit) { close() }
        else -> Unit
    }
}

/** The movie's "More" overlay content: everything the hero shortens, in full. */
@Composable
private fun movieMoreContent(ui: MovieDetailsUi) = DetailsMoreContent(
    title = ui.title,
    logoUrl = ui.logoUrl,
    badges = ui.facts.badges,
    overview = ui.facts.overview,
    genres = ui.genres,
    sections = ui.facts.sections,
    factsLine = {
        DetailsHeroFacts(
            genres = emptyList(),
            rating = ui.rating,
            ratingSource = ui.ratingSource,
            length = ui.facts.runtimeSecs?.let { vodRuntime(it) },
            year = ui.year,
        )
    },
)
