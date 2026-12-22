package tv.own.owntv.features.details.movie

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoSidePanelHost
import tv.own.owntv.ui.components.mono.MonoSidePanelItem
import tv.own.owntv.ui.shared.components.MonoSidePanelDivider
import tv.own.owntv.ui.shared.components.MonoSidePanelSection

/** What the ⋯ panel asks the page to do (open another overlay, play from the start). */
internal class MovieOptionsCallbacks(
    val onStartOver: () -> Unit,
    val onSetTmdbName: () -> Unit,
    val onDeleteSubtitles: () -> Unit,
    val onDismiss: () -> Unit,
)

/**
 * The page's ⋯ options on the shared [MonoSidePanelHost] (end edge, one scrolling list): watching
 * actions first (Start over when there is a resume point), then the metadata tools under "More options".
 * My List, Trailer and Download are on the hero and are not repeated. Back closes it; the page puts focus
 * back on ⋯.
 */
@Composable
internal fun MovieOptionsPanel(
    movie: MovieEntity,
    ui: MovieDetailsUi,
    vm: MovieViewModel,
    toast: InAppToastState,
    callbacks: MovieOptionsCallbacks,
    /** Focus starts on "Delete subtitles": back from the panel it opened. */
    focusSubtitles: Boolean = false,
) {
    val first = remember { FocusRequester() }
    val inHistory by produceState(false, movie.id) { value = vm.isInHistory(movie) }
    val refetching = stringResource(R.string.content_refetching_tmdb)
    val dismiss = callbacks.onDismiss
    MonoSidePanelHost(title = ui.title, titleMaxLines = 2, onBack = dismiss, initialFocus = first) {
        if (ui.resumable) {
            Item(R.string.common_start_over, OwnTVIcon.REFRESH, if (focusSubtitles) Modifier else Modifier.focusRequester(first)) { callbacks.onStartOver() }
        }
        Item(
            if (ui.completed) R.string.content_mark_unwatched else R.string.content_mark_watched, OwnTVIcon.CHECK,
            if (ui.resumable || focusSubtitles) Modifier else Modifier.focusRequester(first),
        ) {
            if (ui.completed) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie)
            dismiss()
        }
        if (inHistory) Item(R.string.content_remove_history, OwnTVIcon.HISTORY) { vm.removeFromHistory(movie.id); dismiss() }
        if (!isJellyfinCatalogItem(movie.streamUrl)) {
            Item(R.string.content_play_external_short, OwnTVIcon.EXTERNAL) { dismiss(); vm.playExternal(movie) }
        }
        MonoSidePanelDivider()
        MonoSidePanelSection(
            text = stringResource(R.string.browse_more_options),
            icon = { tint -> OwnTVIcon(OwnTVIcon.LIST, tint, Modifier.size(18.dp)) },
        )
        if (ui.metadataMode.enrich) {
            Item(R.string.content_refetch_tmdb, OwnTVIcon.REFRESH) { dismiss(); toast.show(refetching); vm.refetchMovieMeta(movie) }
            Item(R.string.content_set_tmdb_name, OwnTVIcon.PENCIL) { callbacks.onSetTmdbName() }
        }
        Item(R.string.content_check_theintrodb, OwnTVIcon.SKIP_NEXT) { dismiss(); TheIntroDbCheckRequests.movie(movie) }
        if (ui.subtitles.isNotEmpty()) {
            Item(R.string.content_delete_subtitles, OwnTVIcon.SUBTITLE, if (focusSubtitles) Modifier.focusRequester(first) else Modifier) { callbacks.onDeleteSubtitles() }
        }
    }
}

@Composable
private fun Item(label: Int, icon: OwnTVIcon, modifier: Modifier = Modifier, onClick: () -> Unit) {
    MonoSidePanelItem(text = stringResource(label), icon = icon, onClick = onClick, modifier = modifier)
}
