package tv.own.owntv.features.shell

import tv.own.owntv.features.details.series.SeriesDownloadPanel
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.download.DownloadDestination
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.details.movie.MonoMovieDetailsScreen
import tv.own.owntv.features.details.series.MonoSeriesDetailsScreen
import tv.own.owntv.features.details.series.seasonLabel
import tv.own.owntv.features.details.SeriesDetailsScreen
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.settings.ConfirmDialog

/**
 * True when an opened movie or series detail is hosted above a different section (Search, For You,
 * Library, More, or a cross-section jump) instead of inside the matching Movies/Series browse tab.
 */
internal fun isDetachedDetails(
    selectedSection: MainSection,
    extraLibraryPage: LibraryPage?,
    hasOpenedMovie: Boolean,
    hasOpenedSeries: Boolean,
): Boolean = when {
    hasOpenedMovie -> selectedSection != MainSection.MOVIES || extraLibraryPage != null
    hasOpenedSeries -> selectedSection != MainSection.SERIES || extraLibraryPage != null
    else -> false
}

/** Whether closing detached details over [selectedSection] restores Search focus via `lastFocusKey`. */
internal fun shouldFocusSearchOnDetailsClose(selectedSection: MainSection): Boolean =
    selectedSection == MainSection.SEARCH

/** Opens [movie] above the active section without switching `selectedSection` or `_libraryPage`. */
internal fun ShellContentState.openDetachedMovie(movie: MovieEntity) {
    host.restoreFocus = false
    seriesVm.closeAllSeries()
    movieVm.openMovie(movie)
}

/** Opens [series] above the active section without switching `selectedSection` or `_libraryPage`. */
internal fun ShellContentState.openDetachedSeries(series: SeriesEntity) {
    host.restoreFocus = false
    movieVm.closeAllMovies()
    seriesVm.openSeries(series)
}

/** Resolves and opens movie [id] above the active section without switching tabs. */
internal fun ShellContentState.openDetachedMovieById(id: Long) {
    host.restoreFocus = false
    seriesVm.closeAllSeries()
    movieVm.openMovieById(id)
}

/** Resolves and opens series [id] above the active section without switching tabs. */
internal fun ShellContentState.openDetachedSeriesById(id: Long) {
    host.restoreFocus = false
    movieVm.closeAllMovies()
    seriesVm.openSeriesById(id)
}

/** Pops stacked movie details first, or prepares focus restore on the origin screen and closes. */
internal fun ShellContentState.closeDetachedMovie(selectedSection: MainSection) {
    if (movieVm.hasStackedMovie()) {
        movieVm.closeMovie()
        return
    }
    prepareOriginFocusRestore(selectedSection)
    movieVm.closeMovie()
}

/** Pops stacked series details first, or prepares focus restore on the origin screen and closes. */
internal fun ShellContentState.closeDetachedSeries(selectedSection: MainSection) {
    if (seriesVm.hasStackedSeries()) {
        seriesVm.closeSeries()
        return
    }
    prepareOriginFocusRestore(selectedSection)
    seriesVm.closeSeries()
}

private fun ShellContentState.prepareOriginFocusRestore(selectedSection: MainSection) {
    if (shouldFocusSearchOnDetailsClose(selectedSection)) {
        searchTakesFocus = true
        host.restoreFocus = false
    } else {
        host.restoreFocus = true
    }
}

/**
 * Full-bleed host for Movie or Series details opened from Search, For You, Library, or More.
 * Replaces the underlying section in composition so no D-pad focus can leak behind Details.
 */
@Composable
internal fun ShellDetailsHost(
    state: ShellContentState,
    selectedSection: MainSection,
    openedMovie: MovieEntity?,
    openedSeries: SeriesEntity?,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
    /** The new series page; the old dock keeps the old one until it is removed (Task 16). */
    monoSeries: Boolean = false,
) {
    when {
        openedMovie != null -> MonoMovieDetailsScreen(
            movie = openedMovie,
            vm = state.movieVm,
            onFullscreen = { state.host.playback.openFullscreen(MainSection.MOVIES) },
            onChildFocused = onChildFocused,
            restoreFocus = state.host.restoreFocus,
            onRestored = { state.host.restoreFocus = false },
            onClose = { state.closeDetachedMovie(selectedSection) },
            modifier = modifier,
        )
        openedSeries != null -> {
            val onFullscreen = { state.host.playback.openFullscreen(MainSection.SERIES) }
            val onRestored = { state.host.restoreFocus = false }
            val onClose = { state.closeDetachedSeries(selectedSection) }
            val restore = state.host.restoreFocus
            if (monoSeries) {
                MonoSeriesDetailsScreen(openedSeries, state.seriesVm, onFullscreen, onChildFocused, restore, onRestored, onClose, modifier)
            } else {
                SeriesDetailsScreen(openedSeries, state.seriesVm, onFullscreen, onChildFocused, restore, onRestored, onClose, modifier)
            }
            if (monoSeries) SeriesDownloadPanel(state.seriesVm) else SeriesBulkDownloadConfirmHost(state.seriesVm)
        }
    }
}

/** Hosts the season/series bulk-download confirmation dialog for both [SeriesScreen] and [ShellDetailsHost]. */
@Composable
internal fun SeriesBulkDownloadConfirmHost(vm: SeriesViewModel) {
    vm.bulkDownloadAsk.collectAsStateWithLifecycle().value?.let { ask ->
        ConfirmDialog(
            title = pluralStringResource(R.plurals.content_download_episodes_confirm, ask.episodes, ask.episodes),
            message = bulkDownloadMessage(ask),
            onConfirm = { vm.answerBulkDownload(true) },
            onDismiss = { vm.answerBulkDownload(false) },
            confirmLabel = R.string.content_download,
        )
    }
}

/** The season (so it is clear which one) and where the files go. */
@Composable
internal fun bulkDownloadMessage(ask: SeriesViewModel.BulkDownloadAsk): String {
    val destination = koinInject<DownloadDestination>()
            .locationLabel.collectAsStateWithLifecycle(initialValue = null).value?.let { label ->
                stringResource(R.string.download_to_title) + stringResource(R.string.content_epg_bits_separator) +
                    label.ifBlank { stringResource(R.string.files_folder_unavailable) }
            } ?: stringResource(R.string.content_download_episodes_confirm_message)
    return listOfNotNull(ask.season?.let { seasonLabel(it) }, destination).joinToString("\n")
}
