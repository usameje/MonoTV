package tv.own.owntv.features.library

import androidx.compose.runtime.Composable
import tv.own.owntv.features.more.HistoryEntry
import tv.own.owntv.features.shell.LibraryPage
import tv.own.owntv.features.shell.ShellContentState

/**
 * The [page] of the Library that is open, under the shell's bar and beside its menu; [onUp] moves focus to
 * the one, [onMenu] to the other.
 */
@Composable
internal fun LibraryScreen(state: ShellContentState, page: LibraryPage, onUp: () -> Unit, onMenu: () -> Unit) {
    val shell = state.host
    val host = LibraryPageHost(
        restoreKey = if (shell.restoreFocus) state.libraryKey.orEmpty() else null,
        onRestored = { shell.restoreFocus = false },
        setEntry = state.setLibraryEntry,
        onUp = onUp,
        onMenu = onMenu,
    )
    when (page) {
        LibraryPage.FAVOURITES -> MyListPage(host, rememberTitleCards(state.movieVm, state.seriesVm), onOpen = state::openTitle)
        LibraryPage.HISTORY -> HistoryPage(
            host, rememberTitleCards(state.movieVm, state.seriesVm), onPlay = state::playWatched, onOpen = state::openTitle,
        )
        LibraryPage.DOWNLOADS -> LibraryDownloadsPage(state, host)
        LibraryPage.RECORDINGS -> LibraryRecordingsPage(state, host)
        LibraryPage.FILES -> LibraryFilesPage(state, host)
    }
}

/** Details of a film or show; a channel plays. */
private fun ShellContentState.openTitle(card: TitleCard) {
    libraryKey = card.key
    when (card) {
        is FilmCard -> openMovie(card.movie.id)
        is ShowCard -> openSeries(card.series.id)
        is ChannelCard -> playChannel(card.channel.id)
    }
}

/** On from where [entry] stopped; a show without a known episode opens instead. */
private fun ShellContentState.playWatched(card: TitleCard, entry: HistoryEntry) {
    val episode = entry.episode
    libraryKey = card.key
    when {
        card is FilmCard -> playMovie(card.movie.id, entry.positionMs)
        card is ShowCard && episode != null -> playEpisode(card.series.id, episode.id, entry.positionMs)
        else -> openTitle(card)
    }
}
