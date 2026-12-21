package tv.own.owntv.features.details.movie

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.focus.focusProperties
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import tv.own.owntv.features.details.SimilarMovieItem
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.features.details.MovieDeleteSubtitlesOverlay
import tv.own.owntv.features.details.MovieTmdbOverrideDialog
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.mono.MonoTrailerScreen
import tv.own.owntv.ui.components.ToastKind
import tv.own.owntv.ui.components.mono.MonoToast
import tv.own.owntv.ui.components.mono.rememberFocusedBounds
import tv.own.owntv.ui.components.mono.trackFocusedBounds
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.components.restoreAfterDialogClose
import tv.own.owntv.ui.components.mono.RestoreGiveUp
import tv.own.owntv.ui.theme.ownTvTween

/** Which overlay of the movie page is open; at most one at a time. */
internal enum class MovieOverlay { NONE, OPTIONS, MORE, TRAILER, TMDB_NAME, DELETE_SUBS }

/** Fade time of the hero / rows swap and the "More" overlay. */
internal const val DETAILS_FADE_MS = 200

/**
 * The page's own state: which overlay is open, whether the rows have the page (the hero collapsed to its
 * compact header), what gets focus back when an overlay closes, and the related title in focus.
 */
@Stable
internal class MovieDetailsPage(val focus: MovieDetailsFocus, val rows: LazyListState, private val scope: CoroutineScope) {
    var overlay by mutableStateOf(MovieOverlay.NONE)
    var collapsed by mutableStateOf(false)
    var related by mutableStateOf<SimilarMovieItem?>(null)
    var returnFocus: FocusRequester? = null

    /** The top of the hero's three columns, in root pixels: where the scrim's dark band must start. */
    var bandTopInRoot by mutableFloatStateOf(Float.NaN)

    /** Back from a Related title opened here: that card's movie id, until it has focus again. */
    var pendingRelated by mutableStateOf<Long?>(null)

    fun open(which: MovieOverlay, from: FocusRequester) {
        returnFocus = from
        overlay = which
    }

    /** Down from the hero: the two fixed states swap (fades only), then the first row takes focus. */
    fun toRows() {
        collapsed = true
        scope.launch {
            rows.scrollToItem(0)
            withFrameNanos { }
            runCatching { focus.firstRow.requestFocus() }
        }
    }

    /** Up from the first row, or Back from any row: the full hero comes back with Play in focus. */
    fun toHero() {
        collapsed = false
        related = null
        scope.launch {
            withFrameNanos { }
            runCatching { focus.play.requestFocus() }
            rows.scrollToItem(0)
        }
    }
}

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
        MovieDetailsPage(MovieDetailsFocus(), rows, scope).apply {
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
    BackHandler(enabled = page.overlay == MovieOverlay.NONE) { if (page.collapsed) page.toHero() else onClose() }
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
            page.overlay = MovieOverlay.NONE
            vm.play(movie, 0L)
            goFullscreen()
        },
        onSubtitlesChanged = { remaining -> removedSubs = removedSubs + (ui.subtitles - remaining.toSet()).map { it.cacheId } },
    )
}

@Composable
private fun MovieDetailsFocusEffects(movie: MovieEntity, vm: MovieViewModel, page: MovieDetailsPage, restoreFocus: Boolean, onRestored: () -> Unit) {
    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    LaunchedEffect(movie.id, restoreFocus) {
        // Back from a Related title: its card takes focus when placed (the rows' restore), not Play.
        if (page.pendingRelated == null) {
            withFrameNanos { }
            runCatching { page.focus.play.requestFocus() }
        }
        if (restoreFocus) onRestored()
    }
    // Focus goes back to what opened an overlay; the shared helper retries each frame while the
    // overlay's window still holds focus (a slow TV drops the first requests).
    LaunchedEffect(page.overlay) {
        val target = page.returnFocus
        if (page.overlay != MovieOverlay.NONE || target == null) return@LaunchedEffect
        restoreAfterDialogClose(target)
        page.returnFocus = null
    }
}

/** The backdrop, the full hero and the rows layer, swapped by fades over the one picture. */
@Composable
private fun MovieDetailsLayers(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    page: MovieDetailsPage,
    toast: InAppToastState,
    goFullscreen: () -> Unit,
    onOpenRelated: (SimilarMovieItem) -> Unit,
) {
    val focus = page.focus
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)
    val moreOpen = page.overlay == MovieOverlay.MORE
    val spec = ownTvTween<Float>(DETAILS_FADE_MS)
    val heroAlpha by animateFloatAsState(if (moreOpen || page.collapsed) 0f else 1f, spec)
    val rowsAlpha by animateFloatAsState(if (page.collapsed && !moreOpen) 1f else 0f, spec)
    val moreDim by animateFloatAsState(if (moreOpen) 1f else 0f, spec)
    val hasRows = ui.hasRows()
    // The hub's loader completes a focused related title's row (runtime, age rating) for its header.
    val relatedFresh by vm.relatedFacts.facts.collectAsStateWithLifecycle()
    val related = page.related
    val backdrop = rememberRestedBackdrop(
        ui.backdropUrl, related?.movie?.id, related?.let { it.backdropUrl(ui.metadataMode, relatedFresh[it.movie.id]) },
    )
    DetailsBackdropLayer(
        backdrop,
        fallbackUrl = ui.backdropUrl,
        dim = { maxOf(rowsAlpha * DetailsHeroScrim.COLLAPSED, moreDim * DetailsHeroScrim.OVERLAY) },
        bandTopInRoot = { page.bandTopInRoot },
    )
    val heroActions = MovieHeroActions(
        onPlay = { vm.play(movie, if (ui.resumable) ui.positionMs else 0L); goFullscreen() },
        onToggleFavorite = { vm.toggleFavorite(movie) },
        onTrailer = { page.open(MovieOverlay.TRAILER, focus.trailer) },
        onDownload = { if (ui.alreadyDownloaded) toast.show(alreadyDownloaded) else vm.download(movie) },
        onOptions = { page.open(MovieOverlay.OPTIONS, focus.options) },
        onMore = { page.open(MovieOverlay.MORE, focus.more) },
    )
    MovieDetailsHero(
        ui, focus, heroActions,
        onDownToRows = if (hasRows) page::toRows else null,
        onBandTop = { page.bandTopInRoot = it },
        modifier = Modifier.fadeLayer { heroAlpha }.enterOnlyWhen { !page.collapsed },
    )
    if (hasRows) {
        MovieDetailsRows(
            ui = ui,
            info = page.related?.let { it.focusContent(ui.metadataMode, relatedFresh[it.movie.id]) } ?: ui.focusContent(),
            listState = page.rows,
            focus = focus,
            actions = MovieRowActions(
                onOpenRelated = onOpenRelated,
                onRelatedFocused = { item ->
                    page.related = item
                    item?.let { vm.relatedFacts.requestFocused(it.movie) }
                },
                onTrailer = { page.open(MovieOverlay.TRAILER, focus.rowTrailer) },
                onUpFromFirstRow = page::toHero,
            ),
            restoreRelated = page.pendingRelated,
            onRelatedRestored = { page.pendingRelated = null },
            modifier = Modifier.fadeLayer { rowsAlpha }.enterOnlyWhen { page.collapsed },
        )
    }
    if (moreOpen) {
        val fadeIn = remember { Animatable(0f) }
        LaunchedEffect(Unit) { fadeIn.animateTo(1f, spec) }
        DetailsMoreOverlay(movieMoreContent(ui), onClose = { page.overlay = MovieOverlay.NONE }, Modifier.fadeLayer { fadeIn.value })
    }
}

/**
 * Both layers stay composed (so Up from the first row still finds Play), but the hidden one never takes
 * focus by a D-pad search: only the page's own moves enter it, after they switched the state.
 */
private fun Modifier.enterOnlyWhen(allowed: () -> Boolean): Modifier = this
    .focusProperties { onEnter = { if (!allowed()) cancelFocusChange() } }
    .focusGroup()

@Composable
private fun MovieDetailsOverlayHost(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    overlay: MovieOverlay,
    toast: InAppToastState,
    onSwitch: (MovieOverlay) -> Unit,
    onStartOver: () -> Unit,
    onSubtitlesChanged: (List<tv.own.owntv.core.database.dao.LinkedSubtitle>) -> Unit,
) {
    val close = { onSwitch(MovieOverlay.NONE) }
    when (overlay) {
        MovieOverlay.OPTIONS -> MovieOptionsPanel(
            movie, ui, vm, toast,
            MovieOptionsCallbacks(
                onStartOver = onStartOver,
                onSetTmdbName = { onSwitch(MovieOverlay.TMDB_NAME) },
                onDeleteSubtitles = { onSwitch(MovieOverlay.DELETE_SUBS) },
                onDismiss = close,
            ),
        )
        MovieOverlay.TMDB_NAME -> MovieTmdbOverrideDialog(movie, vm, toast, onDismiss = close)
        MovieOverlay.DELETE_SUBS -> MovieDeleteSubtitlesOverlay(
            movie = movie, displayTitle = ui.title, subs = ui.subtitles, vm = vm,
            onSubsChanged = onSubtitlesChanged,
            onClosePopup = { closeMenu -> onSwitch(if (closeMenu) MovieOverlay.NONE else MovieOverlay.OPTIONS) },
        )
        // The keys it opened with: a background refresh of old keys must not restart a playing trailer.
        MovieOverlay.TRAILER -> remember { ui.trailerKey }?.let { key ->
            val cantPlay = stringResource(R.string.player_trailer_blocked_title)
            MonoTrailerScreen(videoKey = key, title = ui.title, onFailed = { toast.show(cantPlay, kind = ToastKind.ERROR); close() }, onExit = close)
        } ?: LaunchedEffect(Unit) { close() }
        MovieOverlay.MORE, MovieOverlay.NONE -> Unit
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
            runtime = ui.facts.runtimeSecs?.let { tv.own.owntv.features.shell.components.vodRuntime(it) },
            year = ui.year,
        )
    },
)
