package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.features.movies.MovieViewModel

@Composable
internal fun MonoMovieOptionsHost(vm: MovieViewModel, movie: MovieEntity, callbacks: MonoMenuCallbacks) {
    val meta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val selected by vm.selectedMovie.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val watched = selectedProgress?.takeIf { selected?.id == movie.id }?.let { vm.isMovieCompleted(it) } == true
    val cache = meta?.takeIf { it.movieId == movie.id }?.cache
    val alreadyDownloaded = stringResource(R.string.content_already_downloaded)
    VodOptionsPanel(
        ui = VodOptionsUi(
            title = movie.cardTitle(),
            film = true,
            favourite = movie.id in favoriteIds,
            watched = watched,
            trailerKey = if (metadataMode.enrich) cache?.trailerKey else null,
            enrich = metadataMode.enrich,
            list = selectedKey,
        ),
        railItems = railItems,
        calls = VodOptionsCalls(
            onFavorite = { vm.toggleFavorite(movie) },
            onWatched = { if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie) },
            onDownload = { if (downloadStates[movie.id] != null) callbacks.toast.show(alreadyDownloaded) else vm.download(movie) },
            onRemoveHistory = { vm.removeFromHistory(movie.id) },
            onChangePlace = { vm.enterMoveMode(movie, selectedKey) },
            onRefetch = { vm.refetchMovieMeta(movie) },
            onHide = { vm.hideMovie(movie) },
            folderKey = vm::folderKey,
        ),
        callbacks = callbacks,
    )
}
