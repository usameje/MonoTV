package tv.own.owntv.features.shell

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import kotlinx.coroutines.launch
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.home.foryou.ForYouScreen
import tv.own.owntv.features.shell.host.PlayerMode
import tv.own.owntv.features.shell.mono.MonoHomeHost

/** Hosts `MainSection.HOME`: the [ForYouScreen]. */
@Composable
internal fun ShellHome(
    state: ShellContentState,
    monoHome: MonoHomeHost,
    onContentFocused: () -> Unit,
    openFullscreen: (MainSection) -> Unit,
    detailsFullBleed: Boolean = false,
) = with(state) {
    var restoreFocus by host::restoreFocus
    val playerMode = shellVm.playerMode.value
    ForYouScreen(
        homeVm = homeVm,
        monoHome = monoHome,
        trailerAllowed = playerMode == PlayerMode.NONE && !detailsFullBleed,
        onPlayMovie = { id, pos -> scope.launch { movieVm.playByIdAsync(id, pos) { openFullscreen(MainSection.MOVIES) } } },
        onPlayChannel = { id, zap -> scope.launch { if (liveVm.ensurePlayingByIdAsync(id, zap)) openFullscreen(MainSection.LIVE_TV) } },
        onOpenMovie = ::openDetachedMovie,
        onOpenSeries = ::openDetachedSeries,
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
}
