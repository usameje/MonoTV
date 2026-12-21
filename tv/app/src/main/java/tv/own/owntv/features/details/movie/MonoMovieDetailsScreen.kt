package tv.own.owntv.features.details.movie

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.InAppToast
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
    var subsTick by remember(movie.id) { mutableIntStateOf(0) }
    val ui = rememberMovieDetailsUi(movie, vm, subsTick)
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
        DetailsBackdropLayer(ui.backdropUrl, dim = { 0f })
        MovieDetailsHero(ui, focus, actions, hasRows = false, modifier = Modifier.fadeLayer { heroAlpha })
        InAppToast(toast)
    }
    MovieDetailsOverlayHost(movie, vm, ui, overlay, onClose = { overlay = MovieOverlay.NONE })
}

@Composable
private fun MovieDetailsOverlayHost(
    movie: MovieEntity,
    vm: MovieViewModel,
    ui: MovieDetailsUi,
    overlay: MovieOverlay,
    onClose: () -> Unit,
) {
    when (overlay) {
        MovieOverlay.TRAILER -> ui.trailerKey?.let { TrailerPlayerScreen(videoKey = it, title = ui.title, onExit = onClose) }
            ?: LaunchedEffect(Unit) { onClose() }
        else -> Unit
    }
}
