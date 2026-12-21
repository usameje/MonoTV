package tv.own.owntv.features.details.movie

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.theme.ownTvTween

/** Which overlay of the movie page is open; at most one at a time. */
internal enum class MovieOverlay { NONE, OPTIONS, MORE, TRAILER, TMDB_NAME, DELETE_SUBS }

/** Fade time of the hero / rows swap and the "More" overlay. */
internal const val DETAILS_FADE_MS = 200

/**
 * The movie Details page (`docs/design/prime-ux-spec.md`, "Movie & Series Details"): one backdrop, a full
 * hero, and rows below it. Back closes an overlay first, then returns from the rows to the hero, then
 * leaves the page.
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
    val focus = remember(movie.id) { MovieDetailsFocus() }
    val toast = rememberInAppToast()
    var overlay by remember(movie.id) { mutableStateOf(MovieOverlay.NONE) }
    var returnFocus by remember(movie.id) { mutableStateOf<FocusRequester?>(null) }
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)

    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    LaunchedEffect(movie.id, restoreFocus) {
        withFrameNanos { }
        runCatching { focus.play.requestFocus() }
        if (restoreFocus) onRestored()
    }
    // Focus goes back to what opened an overlay, once the overlay's window has let go of it.
    LaunchedEffect(overlay) {
        val target = returnFocus
        if (overlay != MovieOverlay.NONE || target == null) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        if (!runCatching { target.requestFocus() }.getOrDefault(false)) runCatching { focus.play.requestFocus() }
        returnFocus = null
    }
    fun open(which: MovieOverlay, from: FocusRequester) {
        returnFocus = from
        overlay = which
    }
    val goFullscreen = { if (!ui.externalPlayerOn || isJellyfinCatalogItem(movie.streamUrl)) onFullscreen() }
    val actions = MovieHeroActions(
        onPlay = { vm.play(movie, if (ui.resumable) ui.positionMs else 0L); goFullscreen() },
        onToggleFavorite = { vm.toggleFavorite(movie) },
        onTrailer = { open(MovieOverlay.TRAILER, focus.trailer) },
        onDownload = { if (ui.alreadyDownloaded) toast.show(alreadyDownloaded) else vm.download(movie) },
        onOptions = { open(MovieOverlay.OPTIONS, focus.options) },
        onMore = { open(MovieOverlay.MORE, focus.more) },
    )
    BackHandler(enabled = overlay == MovieOverlay.NONE) { onClose() }
    val heroAlpha by animateFloatAsState(if (overlay == MovieOverlay.MORE) 0f else 1f, ownTvTween(DETAILS_FADE_MS))
    Box(modifier.fillMaxSize().onLayerFocus(onChildFocused)) {
        DetailsBackdropLayer(ui.backdropUrl, dim = { (1f - heroAlpha) * DetailsHeroScrim.OVERLAY })
        MovieDetailsHero(ui, focus, actions, hasRows = false, modifier = Modifier.fadeLayer { heroAlpha })
        if (overlay == MovieOverlay.MORE) {
            val fadeIn = remember { Animatable(0f) }
            val spec = ownTvTween<Float>(DETAILS_FADE_MS)
            LaunchedEffect(Unit) { fadeIn.animateTo(1f, spec) }
            DetailsMoreOverlay(movieMoreContent(ui), onClose = { overlay = MovieOverlay.NONE }, Modifier.fadeLayer { fadeIn.value })
        }
        InAppToast(toast)
    }
    MovieDetailsOverlayHost(
        movie, vm, ui, overlay, toast,
        onSwitch = { overlay = it },
        onStartOver = { overlay = MovieOverlay.NONE; vm.play(movie, 0L); goFullscreen() },
        onSubtitlesChanged = { remaining -> removedSubs = removedSubs + (ui.subtitles - remaining.toSet()).map { it.cacheId } },
    )
}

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
        MovieOverlay.TRAILER -> ui.trailerKey?.let { TrailerPlayerScreen(videoKey = it, title = ui.title, onExit = close) }
            ?: LaunchedEffect(Unit) { close() }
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
        DetailsFactsLine(
            genres = emptyList(),
            rating = ui.rating,
            ratingSource = ui.ratingSource,
            runtime = ui.facts.runtimeSecs?.let { tv.own.owntv.features.shell.components.vodRuntime(it) },
            year = ui.year,
        )
    },
)
