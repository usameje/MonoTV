package tv.own.owntv.features.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.launch
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.home.HomeScreen
import tv.own.owntv.features.home.foryou.ForYouScreen
import tv.own.owntv.features.shell.mono.MonoHomeHost

/**
 * Hosts `MainSection.HOME`: the new [ForYouScreen] when running inside [MonoShell], or the
 * legacy [HomeScreen] unchanged for the dock shell until Task 16 deletes it.
 */
@Composable
internal fun ShellHome(
    state: ShellContentState,
    monoHome: MonoHomeHost?,
    contentStart: Dp,
    onContentFocused: () -> Unit,
    openFullscreen: (MainSection) -> Unit,
) = with(state) {
    val sportsMatchRequests = org.koin.compose.koinInject<tv.own.owntv.features.sports.SportsPlayback>()
    var restoreFocus by host::restoreFocus
    val playerMode = shellVm.playerMode.value
    if (monoHome != null) {
        ForYouScreen(
            homeVm = homeVm,
            monoHome = monoHome,
            onPlayMovie = { id, pos -> scope.launch { movieVm.playByIdAsync(id, pos) { openFullscreen(MainSection.MOVIES) } } },
            onPlayEpisode = { seriesId, epId, pos -> scope.launch { seriesVm.playFromHomeAsync(seriesId, epId, pos) { openFullscreen(MainSection.SERIES) } } },
            onPlayChannel = { id, zap -> scope.launch { if (liveVm.ensurePlayingByIdAsync(id, zap)) openFullscreen(MainSection.LIVE_TV) } },
            onOpenMovie = { movie ->
                restoreFocus = false
                movieVm.openMovie(movie)
                homeReturn = MainSection.MOVIES
                onSelectSection(MainSection.MOVIES)
            },
            onOpenSeries = { series ->
                restoreFocus = false
                seriesVm.openSeries(series)
                homeReturn = MainSection.SERIES
                onSelectSection(MainSection.SERIES)
            },
            onSeeAllMovies = {
                restoreFocus = false
                onSelectSection(MainSection.MOVIES)
            },
            onSeeAllSeries = {
                restoreFocus = false
                onSelectSection(MainSection.SERIES)
            },
            onSeeAllLive = {
                restoreFocus = false
                onSelectSection(MainSection.LIVE_TV)
            },
            onChildFocused = onContentFocused,
            restoreFocus = restoreFocus,
            onRestored = { restoreFocus = false },
            onEntryHook = { homeEntry = it },
            modifier = Modifier.fillMaxSize(),
        )
        return@with
    }
    HomeScreen(
        vm = homeVm,
        movieVm = movieVm,
        seriesVm = seriesVm,
        // Skip the fullscreen player when the global external-player toggle is on
        // (mounting it spins up mpv even though playback went to the external app).
        onPlayMovie = { id, pos -> scope.launch { movieVm.playByIdAsync(id, pos) { openFullscreen(MainSection.MOVIES) } } },
        onPlayEpisode = { seriesId, epId, pos -> scope.launch { seriesVm.playFromHomeAsync(seriesId, epId, pos) { openFullscreen(MainSection.SERIES) } } },
        onPlayChannel = { id, zap -> scope.launch { if (liveVm.ensurePlayingByIdAsync(id, zap)) openFullscreen(MainSection.LIVE_TV) } },
        onActivateTrending = { selected, onUnavailable ->
            scope.launch {
                when (val current = homeVm.revalidateTrendingItem(selected)) {
                    is TrendingHomeItem.Movie -> {
                        val played = movieVm.playByIdAsync(current.movie.id) { openFullscreen(MainSection.MOVIES) }
                        if (!played) onUnavailable()
                    }
                    is TrendingHomeItem.Series -> {
                        seriesVm.openSeries(current.series)
                        restoreFocus = false
                        homeReturn = MainSection.SERIES
                        onSelectSection(MainSection.SERIES)
                    }
                    null -> onUnavailable()
                }
            }
        },
        onOpenMovie = { movie ->
            restoreFocus = false
            movieVm.openMovie(movie)
            homeReturn = MainSection.MOVIES
            onSelectSection(MainSection.MOVIES)
        },
        onOpenSeries = { series ->
            restoreFocus = false
            seriesVm.openSeries(series)
            homeReturn = MainSection.SERIES
            onSelectSection(MainSection.SERIES)
        },
        onOpenTrendingSearch = { query ->
            searchVm.setQuery(query)
            trendingSearchActive = true
            restoreTrendingSearchFocus = false
            searchTakesFocus = true
            onSelectSection(MainSection.SEARCH)
        },
        onChildFocused = { onContentFocused() },
        restoreFocus = restoreFocus,
        restoreTrendingSearchFocus = restoreTrendingSearchFocus,
        onRestored = {
            restoreFocus = false
            restoreTrendingSearchFocus = false
        },
        previewEnabled = playerMode == PlayerMode.NONE,
        firstRowFocusRequester = homeFirstRowFocus,
        // Beside the resting capsule; a docked rail already reserves its own width.
        onEntryHook = { homeEntry = it },
        onOpenMatch = { m ->
            sportsMatchRequests.pendingMatch.value = m to null
            onSelectSection(MainSection.SPORTS)
        },
        contentStart = contentStart,
        modifier = Modifier.fillMaxSize(),
    )
}
