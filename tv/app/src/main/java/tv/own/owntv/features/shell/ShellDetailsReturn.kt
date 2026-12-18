package tv.own.owntv.features.shell

import tv.own.owntv.core.nav.MainSection

/** Whether an opened movie detail should return to Search, For You, or Library instead of Movies. */
internal fun ShellContentState.hasMovieReturnTarget(): Boolean =
    searchReturn == MainSection.MOVIES || homeReturn == MainSection.MOVIES || libraryReturn != null

/** Whether an opened series detail should return to Search, For You, or Library instead of Series. */
internal fun ShellContentState.hasSeriesReturnTarget(): Boolean =
    searchReturn == MainSection.SERIES || homeReturn == MainSection.SERIES || libraryReturn != null

/** Pops stacked movie details first, or switches back to the origin section synchronously before closing. */
internal fun ShellContentState.closeOpenedMovie() {
    if (movieVm.hasStackedMovie()) {
        movieVm.closeMovie()
        return
    }
    restoreOriginSection(MainSection.MOVIES)
    movieVm.closeMovie()
}

/** Pops stacked series details first, or switches back to the origin section synchronously before closing. */
internal fun ShellContentState.closeOpenedSeries() {
    if (seriesVm.hasStackedSeries()) {
        seriesVm.closeSeries()
        return
    }
    restoreOriginSection(MainSection.SERIES)
    seriesVm.closeSeries()
}

private fun ShellContentState.restoreOriginSection(section: MainSection) {
    when {
        searchReturn == section -> returnToSearch()
        homeReturn == section -> {
            homeReturn = null
            host.restoreFocus = true
            onSelectSection(MainSection.HOME)
        }
        libraryReturn != null -> {
            val page = libraryReturn!!
            libraryReturn = null
            host.restoreFocus = true
            shellVm.openLibrary(page)
        }
    }
}
