package tv.own.owntv.features.categorylock

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.core.categorylock.CategoryPlace
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.nav.MainSection
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.series.SeriesViewModel
import tv.own.owntv.features.shell.ShellViewModel
import tv.own.owntv.features.vod.mono.MonoBrowseLevel
import tv.own.owntv.features.vod.mono.MonoVodHubViewModel

/** One tab of the new Movies or Series: only its grid shows a category, the hub does not. */
internal fun gridKey(level: MonoBrowseLevel): LiveKey? = (level as? MonoBrowseLevel.Grid)?.key

/** The category on screen in [section]; [libraryOpen] while Favourites or History covers it. */
internal fun placeOf(section: MainSection, libraryOpen: Boolean, live: LiveKey, movies: LiveKey?, series: LiveKey?): CategoryPlace? = when {
    libraryOpen -> null
    section == MainSection.LIVE_TV || section == MainSection.EPG -> CategoryPlace(MediaType.LIVE, live)
    section == MainSection.MOVIES -> movies?.let { CategoryPlace(MediaType.MOVIE, it) }
    section == MainSection.SERIES -> series?.let { CategoryPlace(MediaType.SERIES, it) }
    else -> null
}

/**
 * Tells the shell which category is on screen, whatever is drawn over it: Details pages and the player leave
 * the section and the choice under them as they are. Runs on the main thread without a frame's delay, so a
 * category is closed before the next screen is drawn.
 */
@Composable
internal fun CategoryVisitEffect(shellVm: ShellViewModel, liveVm: LiveViewModel, movieVm: MovieViewModel, seriesVm: SeriesViewModel) {
    val hubVm = koinViewModel<MonoVodHubViewModel>()
    DisposableEffect(shellVm, liveVm, movieVm, seriesVm, hubVm) {
        val scope = CoroutineScope(Dispatchers.Main.immediate)
        val movies = combine(shellVm.useNewUi, hubVm.movies.level, movieVm.selectedKey) { newUi, level, old -> if (newUi == true) gridKey(level) else old }
        val series = combine(shellVm.useNewUi, hubVm.series.level, seriesVm.selectedKey) { newUi, level, old -> if (newUi == true) gridKey(level) else old }
        scope.launch {
            combine(shellVm.selectedSection, shellVm.libraryPage, liveVm.selectedKey, movies, series) { section, page, live, movie, show ->
                placeOf(section, page != null, live, movie, show)
            }.distinctUntilChanged().collect(shellVm.visit::at)
        }
        liveVm.onTuned = { channel, from -> shellVm.visit.tuned(channel.categoryId, from) }
        onDispose {
            liveVm.onTuned = null
            scope.cancel()
        }
    }
}
