package tv.own.owntv.features.shell.mono

import tv.own.owntv.features.shell.belowShellTop
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.more.FavouritesPage
import tv.own.owntv.features.more.HistoryPage
import tv.own.owntv.features.more.MoreCountsViewModel
import tv.own.owntv.features.settings.SettingsViewModel
import tv.own.owntv.features.shell.LibraryItem
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.ShellContentState
import tv.own.owntv.ui.theme.mpx

/** Library's Favourites or History: More's pages, with the view model and actions More uses. */
@Composable
internal fun LibraryExtraPage(
    state: ShellContentState,
    page: LibraryPage,
    contentStart: Dp,
    modifier: Modifier = Modifier,
    vm: MoreCountsViewModel = koinViewModel(),
    settingsVm: SettingsViewModel = koinViewModel(),
) {
    val host = state.host
    // Set only on the way back from the player or a series.
    val restore = if (host.restoreFocus) state.libraryItem ?: LibraryItem.FIRST else null
    val restored = { host.restoreFocus = false }
    val setEntry: (() -> Boolean) -> Unit = { state.libraryEntry = it }
    val playChannel: (Long) -> Unit = { id ->
        state.libraryItem = LibraryItem(MediaType.LIVE, id)
        state.playChannel(id)
    }
    val playMovie: (Long, Long) -> Unit = { id, position ->
        state.libraryItem = LibraryItem(MediaType.MOVIE, id)
        state.playMovie(id, position)
    }
    val openMovie: (Long) -> Unit = { id ->
        state.libraryItem = LibraryItem(MediaType.MOVIE, id)
        // Before the movie is chosen, which leaves the page.
        state.libraryReturn = page
        state.openMovie(id)
    }
    val openSeries: (Long) -> Unit = { id ->
        state.libraryItem = LibraryItem(MediaType.SERIES, id)
        // Before the series is chosen, which leaves the page.
        state.libraryReturn = page
        state.openSeries(id)
    }
    Box(modifier.fillMaxSize().padding(start = contentStart, top = belowShellTop(0.mpx), end = 64.mpx).focusGroup()) {
        if (page == LibraryPage.FAVOURITES) {
            FavouritesPage(
                vm = vm, setEntry = setEntry,
                onPlayChannel = playChannel, onPlayMovie = openMovie, onOpenSeries = openSeries,
                restore = restore, onRestored = restored,
            )
        } else {
            HistoryPage(
                vm = vm, setEntry = setEntry,
                onClearHistory = { settingsVm.clearWatchHistory(it) },
                onPlayChannel = playChannel, onPlayMovie = playMovie,
                onPlayEpisode = { seriesId, episodeId, position ->
                    state.libraryItem = LibraryItem(MediaType.SERIES, seriesId)
                    state.playEpisode(seriesId, episodeId, position)
                },
                onOpenSeries = openSeries,
                restore = restore, onRestored = restored,
            )
        }
    }
}
