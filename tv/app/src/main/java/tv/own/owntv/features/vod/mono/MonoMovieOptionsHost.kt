package tv.own.owntv.features.vod.mono

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.features.subtitles.SubtitleDeletePopup
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu

@Composable
internal fun MonoMovieOptionsHost(vm: MovieViewModel, movie: MovieEntity, callbacks: MonoMenuCallbacks) {
    val meta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val selectedKey by vm.selectedKey.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val cachedPosters by vm.cachedPosters.collectAsStateWithLifecycle()
    var subs by remember(movie.id) { mutableStateOf(emptyList<tv.own.owntv.core.database.dao.LinkedSubtitle>()) }
    var deletingSubs by remember(movie.id) { mutableStateOf(false) }
    LaunchedEffect(movie.id) { subs = runCatching { vm.downloadedSubtitles(movie) }.getOrDefault(emptyList()) }
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val selected by vm.selectedMovie.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val watched = selectedProgress?.takeIf { selected?.id == movie.id }?.let { vm.isMovieCompleted(it) } == true
    val cache = meta?.takeIf { it.movieId == movie.id }?.cache
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, movie.id) { value = vm.isInHistory(movie) }
    val favourite = movie.id in favoriteIds

    val actions = movieWatchActions(vm, movie, callbacks, trailerKey) +
        movieLibraryActions(vm, movie, callbacks, favourite, watched, downloadStates[movie.id] != null) +
        movieOrganiseActions(vm, movie, callbacks, selectedKey, railItems) +
        movieDetailActions(vm, movie, callbacks, metadataMode, subs.isNotEmpty()) { deletingSubs = true }

    MonoVodOptionsMenu(
        title = movie.name,
        subtitle = movie.year?.toString(),
        posterUrl = movie.posterUrl?.takeIf { it.isNotBlank() } ?: cachedPosters[movie.id],
        menu = ContentMenu.MOVIE,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
            "delete_subtitles".takeIf { subs.isEmpty() },
        ),
        onDismiss = callbacks.dismiss,
    )

    if (deletingSubs && subs.isNotEmpty()) {
        SubtitleDeletePopup(
            contentTitle = movie.name,
            items = subs,
            onDelete = { sub ->
                vm.deleteSubtitle(sub.cacheId)
                subs = subs.filterNot { it.cacheId == sub.cacheId }
                // The last one gone: the menu closes too, its Delete action has nothing left to do.
                if (subs.isEmpty()) callbacks.dismiss()
            },
            onDismiss = { deletingSubs = false },
        )
    }
}

@Composable
private fun movieWatchActions(
    vm: MovieViewModel,
    movie: MovieEntity,
    callbacks: MonoMenuCallbacks,
    trailerKey: String?,
): List<MenuAction> = buildList {
    add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
        trailerKey?.let { callbacks.dismiss(); callbacks.playTrailer(movie.name, it) }
    })
    if (!isJellyfinCatalogItem(movie.streamUrl)) {
        add(MenuAction("play_external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = VodGroupWatch) {
            callbacks.dismiss(); vm.playExternal(movie)
        })
    }
}

@Composable
private fun movieLibraryActions(
    vm: MovieViewModel,
    movie: MovieEntity,
    callbacks: MonoMenuCallbacks,
    favourite: Boolean,
    watched: Boolean,
    downloaded: Boolean,
): List<MenuAction> = buildList {
    val alreadyDownloadedMsg = stringResource(R.string.content_already_downloaded)
    add(MenuAction("favourite", stringResource(if (favourite) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
        vm.toggleFavorite(movie); callbacks.dismiss()
    })
    add(MenuAction("mark_watched", stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), OwnTVIcon.CHECK, group = VodGroupLibrary) {
        if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie); callbacks.dismiss()
    })
    add(MenuAction("download", stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
        callbacks.dismiss()
        if (downloaded) callbacks.toast.show(alreadyDownloadedMsg) else vm.download(movie)
    })
    add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
        vm.removeFromHistory(movie.id); callbacks.dismiss()
    })
}

@Composable
private fun movieOrganiseActions(
    vm: MovieViewModel,
    movie: MovieEntity,
    callbacks: MonoMenuCallbacks,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
): List<MenuAction> = buildList {
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites
    if (canMove) {
        add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
            callbacks.dismiss(); vm.enterMoveMode(movie, selectedKey)
        })
        add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = VodGroupOrganise) {
            val originKey = when (val k = selectedKey) {
                is LiveKey.Folder -> vm.folderKey(k.id)
                is LiveKey.Custom -> k.id
                LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                else -> null
            }
            val originName = railItems.firstOrNull { it.key == selectedKey }?.title
            callbacks.dismiss(); callbacks.moveToCategory(originKey, originName)
        })
    }
    add(MenuAction("hide", stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF, group = VodGroupOrganise) {
        vm.hideMovie(movie); callbacks.dismiss()
    })
}

@Composable
private fun movieDetailActions(
    vm: MovieViewModel,
    movie: MovieEntity,
    callbacks: MonoMenuCallbacks,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    hasSubs: Boolean,
    onDeleteSubs: () -> Unit,
): List<MenuAction> = buildList {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    add(MenuAction("tmdb_details", stringResource(R.string.content_movie_details), OwnTVIcon.INFO, group = VodGroupDetails) {
        callbacks.dismiss(); callbacks.openDetails()
    })
    if (metadataMode.enrich) {
        add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
            callbacks.dismiss(); callbacks.toast.show(refetchingMsg); vm.refetchMovieMeta(movie)
        })
        add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
            callbacks.dismiss(); callbacks.setTmdbName()
        })
    }
    add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
        callbacks.dismiss(); TheIntroDbCheckRequests.movie(movie)
    })
    add(MenuAction("delete_subtitles", stringResource(R.string.content_delete_subtitles), OwnTVIcon.SUBTITLE, group = VodGroupDetails) {
        if (hasSubs) onDeleteSubs()
    })
}
