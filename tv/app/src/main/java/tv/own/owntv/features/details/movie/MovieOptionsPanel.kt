package tv.own.owntv.features.details.movie

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.features.details.shared.DetailsMenuRow
import tv.own.owntv.features.details.shared.DetailsOptionsPanel
import tv.own.owntv.features.details.shared.detailsMenuPages
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.components.InAppToastState

/** What the ⋯ panel asks the page to do (open another overlay, play from the start). */
internal class MovieOptionsCallbacks(val onStartOver: () -> Unit, val onSetTmdbName: () -> Unit, val onDismiss: () -> Unit)

/** The page's ⋯ options. My List, Trailer and Download are on the hero. Back closes it; the page puts focus back on ⋯. */
@Composable
internal fun MovieOptionsPanel(movie: MovieEntity, ui: MovieDetailsUi, vm: MovieViewModel, toast: InAppToastState, callbacks: MovieOptionsCallbacks) {
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val dismiss = callbacks.onDismiss
    DetailsOptionsPanel(
        title = ui.title,
        pages = detailsMenuPages(film = true, resumable = ui.resumable, downloadAll = false, enrich = ui.metadataMode.enrich),
        watched = ui.completed,
        onRow = { row ->
            when (row) {
                DetailsMenuRow.START_OVER -> callbacks.onStartOver()
                DetailsMenuRow.WATCHED -> { if (ui.completed) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie); dismiss() }
                DetailsMenuRow.REFETCH -> { dismiss(); toast.show(refetching); vm.refetchMovieMeta(movie) }
                DetailsMenuRow.SET_NAME -> callbacks.onSetTmdbName()
                DetailsMenuRow.DOWNLOAD_ALL, DetailsMenuRow.FIX_INFO -> Unit
            }
        },
        onDismiss = dismiss,
    )
}
