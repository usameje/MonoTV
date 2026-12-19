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
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.ContentOrderEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.features.categorylock.CategoryLockPrompts
import tv.own.owntv.features.categorylock.CategoryLockViewModel
import tv.own.owntv.features.customize.MoveToCategoryDialog
import tv.own.owntv.features.details.resolveRatingForDisplay
import tv.own.owntv.features.live.LiveRailItem
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.RailCategoryMenu
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupOrganise
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.MoveOrderOverlay
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TextInputDialog
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.components.RatingSource


/**
 * The Movies Hold-OK options menu and its auxiliary dialogs (move, create, TMDB name, trailer,
 * reorder, category menu, lock prompts) — the same actions the old single-level screen offered.
 */
@Composable
internal fun MonoMovieOptionsHost(
    vm: MovieViewModel,
    movie: MovieEntity,
    index: Int,
    selectedKey: LiveKey,
    railItems: List<LiveRailItem>,
    favoriteIds: Set<Long>,
    downloadStates: Map<Long, tv.own.owntv.core.database.entity.DownloadEntity>,
    selectedMovie: MovieEntity?,
    selectedMovieMeta: MovieViewModel.MovieMeta?,
    selectedProgress: tv.own.owntv.core.database.entity.PlaybackProgressEntity?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    posterUrl: String?,
    subs: List<tv.own.owntv.core.database.dao.LinkedSubtitle>,
    toast: tv.own.owntv.ui.components.InAppToastState,
    onOpenDetails: (Int) -> Unit,
    onPlayTrailer: (String, String) -> Unit,
    onMoveToCategory: (String?, String?) -> Unit,
    onSetTmdbName: () -> Unit,
    onDeleteSubs: () -> Unit,
    onDismiss: () -> Unit,
) {
    val alreadyDownloadedMsg = stringResource(R.string.content_already_downloaded)
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    val cache = selectedMovieMeta?.takeIf { it.movieId == movie.id }?.cache
    val watched = selectedProgress?.takeIf { selectedMovie?.id == movie.id }?.let { vm.isMovieCompleted(it) } == true
    val trailerKey = if (metadataMode.enrich) cache?.trailerKey else null
    val inHistory by produceState(selectedKey == LiveKey.History, movie.id) { value = vm.isInHistory(movie) }
    val canMove = selectedKey is LiveKey.Folder || selectedKey is LiveKey.Custom || selectedKey == LiveKey.Favorites

    val actions = buildList {
        add(MenuAction("play_trailer", stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let { onDismiss(); onPlayTrailer(movie.name, it) }
        })
        if (!isJellyfinCatalogItem(movie.streamUrl)) {
            add(MenuAction("play_external", stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = VodGroupWatch) {
                onDismiss(); vm.playExternal(movie)
            })
        }
        add(MenuAction("favourite", stringResource(if (movie.id in favoriteIds) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(movie); onDismiss()
        })
        add(MenuAction("mark_watched", stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), OwnTVIcon.CHECK, group = VodGroupLibrary) {
            if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie); onDismiss()
        })
        add(MenuAction("download", stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            onDismiss()
            if (downloadStates[movie.id] != null) toast.show(alreadyDownloadedMsg) else vm.download(movie)
        })
        add(MenuAction("remove_history", stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(movie.id); onDismiss()
        })
        if (canMove) {
            add(MenuAction("move", stringResource(R.string.content_move), OwnTVIcon.MOVE, group = VodGroupOrganise) {
                onDismiss(); vm.enterMoveMode(movie, selectedKey)
            })
            add(MenuAction("move_to_category", stringResource(R.string.content_move_to_category), OwnTVIcon.FOLDER, group = VodGroupOrganise) {
                val originKey = when (val k = selectedKey) {
                    is LiveKey.Folder -> vm.folderKey(k.id)
                    is LiveKey.Custom -> k.id
                    LiveKey.Favorites -> ContentOrderEntity.FAV_CONTEXT
                    else -> null
                }
                val originName = railItems.firstOrNull { it.key == selectedKey }?.title
                onDismiss(); onMoveToCategory(originKey, originName)
            })
        }
        add(MenuAction("hide", stringResource(R.string.common_hide), OwnTVIcon.EYE_OFF, group = VodGroupOrganise) {
            vm.hideMovie(movie); onDismiss()
        })
        add(MenuAction("tmdb_details", stringResource(R.string.content_movie_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            onDismiss(); onOpenDetails(index)
        })
        if (metadataMode.enrich) {
            add(MenuAction("refetch_tmdb", stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchMovieMeta(movie)
            })
            add(MenuAction("set_tmdb_name", stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onDismiss(); onSetTmdbName()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.movie(movie)
        })
        add(MenuAction("delete_subtitles", stringResource(R.string.content_delete_subtitles), OwnTVIcon.SUBTITLE, group = VodGroupDetails) {
            if (subs.isNotEmpty()) onDeleteSubs()
        })
    }

    MonoVodOptionsMenu(
        title = movie.name,
        subtitle = movie.year?.toString(),
        posterUrl = posterUrl,
        menu = ContentMenu.MOVIE,
        actions = actions,
        disabled = setOfNotNull(
            "play_trailer".takeIf { trailerKey == null },
            "remove_history".takeIf { !inHistory },
            "delete_subtitles".takeIf { subs.isEmpty() },
        ),
        onDismiss = onDismiss,
    )
}

@Composable
internal fun MonoMovieAuxiliaryOverlays(
    vm: MovieViewModel,
    lockVm: CategoryLockViewModel,
    toast: tv.own.owntv.ui.components.InAppToastState,
    moveItem: MovieEntity?,
    moveOriginKey: String?,
    moveOriginName: String?,
    creatingCategory: Boolean,
    setTmdbNameMovie: MovieEntity?,
    trailerTarget: Pair<String, String>?,
    moveState: MovieViewModel.MovieMoveState?,
    categoryMoveState: tv.own.owntv.core.customize.CategoryMove?,
    contextCategory: LiveRailItem?,
    onCreatingCategory: (Boolean) -> Unit,
    onClearMoveItem: () -> Unit,
    onClearTmdbName: () -> Unit,
    onClearTrailer: () -> Unit,
    onCloseContextCategory: () -> Unit,
) {
    val moveTargets by vm.moveTargets.collectAsStateWithLifecycle()
    val researchingMsg = stringResource(R.string.content_researching_tmdb)

    if (creatingCategory) {
        TextInputDialog(
            title = stringResource(R.string.settings_customize_new_category_title),
            hint = stringResource(R.string.settings_customize_new_category_description),
            confirmLabel = stringResource(R.string.common_create),
            allowBlank = false,
            onConfirm = { vm.createCustomCategory(it); onCreatingCategory(false) },
            onDismiss = { onCreatingCategory(false) },
        )
    } else if (moveItem != null && moveOriginKey != null) {
        MoveToCategoryDialog(
            moveTargets = moveTargets.filterNot { it.id == moveOriginKey },
            originName = moveOriginName ?: stringResource(R.string.settings_customize_this_category),
            onNewCategory = { onCreatingCategory(true) },
            onMove = { targetId, keepInOrigin ->
                vm.moveToCategory(CustomizeKeys.movie(moveItem), moveItem.id, moveOriginKey, targetId, keepInOrigin)
                onClearMoveItem()
            },
            onDismiss = onClearMoveItem,
        )
    }

    setTmdbNameMovie?.let { m ->
        var prefill by remember(m.id) { mutableStateOf<MovieViewModel.TmdbNamePrefill?>(null) }
        LaunchedEffect(m.id) { prefill = vm.movieTmdbNamePrefill(m) }
        prefill?.let { p ->
            SetTmdbNameDialog(
                initialTitle = p.title,
                initialYear = p.year,
                hasOverride = p.hasOverride,
                onSave = { title, year -> onClearTmdbName(); vm.setMovieTmdbName(m, title, year); toast.show(researchingMsg) },
                onClear = { onClearTmdbName(); vm.clearMovieTmdbName(m); toast.show(researchingMsg) },
                onDismiss = onClearTmdbName,
            )
        }
    }

    trailerTarget?.let { (title, key) ->
        TrailerPlayerScreen(videoKey = key, title = title, onExit = onClearTrailer)
    }

    moveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_reorder_movie),
            itemNames = ms.items.map { it.name },
            activeIndex = ms.activeIndex,
            onMove = vm::move,
            onCommit = vm::commitMove,
            onCancel = vm::cancelMove,
        )
    }

    categoryMoveState?.let { ms ->
        MoveOrderOverlay(
            title = stringResource(R.string.content_move),
            itemNames = ms.items,
            activeIndex = ms.activeIndex,
            onMove = vm::moveCategory,
            onCommit = vm::commitCategoryMove,
            onCancel = vm::cancelCategoryMove,
        )
    }

    contextCategory?.takeIf { categoryMoveState == null }?.let { item ->
        RailCategoryMenu(
            item = item,
            name = item.displayLabel(R.string.content_category_all_movies),
            restorePlan = vm::categoryRestorePlan,
            onHide = vm::hideCategory,
            onMove = vm::enterCategoryMoveMode,
            onRestore = vm::restoreCategory,
            onToggleLock = { lockVm.toggleLock(MediaType.MOVIE, it) },
            onSealedAction = { key, action -> lockVm.open(MediaType.MOVIE, key, action) },
            onClose = onCloseContextCategory,
        )
    }

    CategoryLockPrompts(
        MediaType.MOVIE,
        onAction = { key, action -> action.run(key, vm::hideCategory, vm::enterCategoryMoveMode, vm::restoreCategory) },
    ) { _, _ -> }
}
