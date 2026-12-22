package tv.own.owntv.features.details

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.menu.CHECK_THEINTRODB_ACTION
import tv.own.owntv.core.menu.DOWNLOAD_ACTION
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.model.ContentMenu
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.settings.TheIntroDbCheckRequests
import tv.own.owntv.features.shell.components.MediaDetailsScreen
import tv.own.owntv.features.shell.components.MediaDetailsUi
import tv.own.owntv.features.shell.components.VodGroupDetails
import tv.own.owntv.features.shell.components.VodGroupLibrary
import tv.own.owntv.features.shell.components.VodGroupWatch
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.features.subtitles.SubtitleDeletePopup
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.MenuAction
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.SetTmdbNameDialog
import tv.own.owntv.ui.components.TrailerPlayerScreen
import tv.own.owntv.ui.components.mono.MonoVodOptionsMenu
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.format.westernDigits

internal data class MovieOverlayState(
    val menuOpen: Boolean = false,
    val showOverview: Boolean = false,
    val showFullDetails: Boolean = false,
    val detailsFromHero: Boolean = false,
    val showSetTmdbName: Boolean = false,
    val showDeleteSubs: Boolean = false,
    val trailerVideoKey: String? = null,
    val trailerFromMenu: Boolean = false,
) {
    val anyMoreFlowOpen: Boolean
        get() = menuOpen || (showFullDetails && !detailsFromHero) || showSetTmdbName || showDeleteSubs ||
            (trailerVideoKey != null && trailerFromMenu)
}

@Composable
internal fun MovieDetailsOverlays(
    movie: MovieEntity,
    displayTitle: String,
    posterUrl: String?,
    backdropUrl: String?,
    year: String?,
    rating: Double?,
    plot: String?,
    genres: List<String>,
    categoryName: String?,
    meta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    trailerKey: String?,
    vm: MovieViewModel,
    toast: InAppToastState,
    state: MovieOverlayState,
    onStateChange: (MovieOverlayState) -> Unit,
    handles: MovieFocusHandles,
) {
    var subs by remember { mutableStateOf<List<LinkedSubtitle>>(emptyList()) }
    LaunchedEffect(movie.id, state.menuOpen) {
        if (state.menuOpen) {
            subs = runCatching { vm.downloadedSubtitles(movie) }.getOrDefault(emptyList())
        }
    }
    MovieOverlayFocusRestore(state, handles)

    if (state.menuOpen && !state.showDeleteSubs) {
        MovieOptionsPopup(
            movie = movie, displayTitle = displayTitle, posterUrl = posterUrl, year = year,
            categoryName = categoryName, meta = meta, metadataMode = metadataMode,
            isFavorite = isFavorite, watched = watched, alreadyDownloaded = alreadyDownloaded,
            trailerKey = trailerKey, subs = subs, vm = vm, toast = toast,
            onDismiss = { onStateChange(state.copy(menuOpen = false)) },
            onTrailer = { key -> onStateChange(state.copy(menuOpen = false, trailerVideoKey = key, trailerFromMenu = true)) },
            onFullDetails = { onStateChange(state.copy(menuOpen = false, showFullDetails = true, detailsFromHero = false)) },
            onSetTmdbName = { onStateChange(state.copy(menuOpen = false, showSetTmdbName = true)) },
            onDeleteSubs = { onStateChange(state.copy(showDeleteSubs = true)) },
        )
    }
    MovieExtraDialogs(
        movie = movie, displayTitle = displayTitle, posterUrl = posterUrl, backdropUrl = backdropUrl,
        year = year, rating = rating, plot = plot, genres = genres, meta = meta, subs = subs, vm = vm, toast = toast,
        state = state, onStateChange = onStateChange, onSubsChanged = { subs = it },
    )
}

@Composable
private fun MovieExtraDialogs(
    movie: MovieEntity,
    displayTitle: String,
    posterUrl: String?,
    backdropUrl: String?,
    year: String?,
    rating: Double?,
    plot: String?,
    genres: List<String>,
    meta: MetadataCacheEntity?,
    subs: List<LinkedSubtitle>,
    vm: MovieViewModel,
    toast: InAppToastState,
    state: MovieOverlayState,
    onStateChange: (MovieOverlayState) -> Unit,
    onSubsChanged: (List<LinkedSubtitle>) -> Unit,
) {
    if (state.showOverview && !plot.isNullOrBlank()) {
        DetailsOverviewDialog(displayTitle, plot) { onStateChange(state.copy(showOverview = false)) }
    }
    if (state.showFullDetails) {
        MediaDetailsScreen(
            details = buildMovieReadingDetails(displayTitle, movie, meta, posterUrl, backdropUrl, year, rating, genres, plot),
            onExit = { onStateChange(state.copy(showFullDetails = false, detailsFromHero = false)) },
        )
    }
    if (state.showSetTmdbName) {
        MovieTmdbOverrideDialog(movie, vm, toast) { onStateChange(state.copy(showSetTmdbName = false)) }
    }
    if (state.showDeleteSubs) {
        MovieDeleteSubtitlesOverlay(
            movie = movie, displayTitle = displayTitle, subs = subs, vm = vm, onSubsChanged = onSubsChanged,
            onClosePopup = { closeMenu ->
                onStateChange(state.copy(showDeleteSubs = false, menuOpen = if (closeMenu) false else state.menuOpen))
            },
        )
    }
    state.trailerVideoKey?.let { key ->
        TrailerPlayerScreen(videoKey = key, title = displayTitle) { onStateChange(state.copy(trailerVideoKey = null)) }
    }
}

@Composable
private fun MovieOverlayFocusRestore(
    state: MovieOverlayState,
    handles: MovieFocusHandles,
) {
    var moreWasOpen by remember { mutableStateOf(false) }
    var overviewWasOpen by remember { mutableStateOf(false) }
    var heroDetailsWasOpen by remember { mutableStateOf(false) }
    var directTrailerWasOpen by remember { mutableStateOf(false) }

    LaunchedEffect(state.anyMoreFlowOpen) {
        if (state.anyMoreFlowOpen) {
            moreWasOpen = true
        } else if (moreWasOpen) {
            moreWasOpen = false
            withFrameNanos { }
            runCatching { handles.more.requestFocus() }
        }
    }
    LaunchedEffect(state.showOverview) {
        if (state.showOverview) {
            overviewWasOpen = true
        } else if (overviewWasOpen) {
            overviewWasOpen = false
            withFrameNanos { }
            runCatching { handles.play.requestFocus() }
        }
    }
    val heroDetailsOpen = state.showFullDetails && state.detailsFromHero
    LaunchedEffect(heroDetailsOpen) {
        if (heroDetailsOpen) {
            heroDetailsWasOpen = true
        } else if (heroDetailsWasOpen) {
            heroDetailsWasOpen = false
            withFrameNanos { }
            if (!runCatching { handles.moreDetails.requestFocus() }.getOrDefault(false)) {
                runCatching { handles.play.requestFocus() }
            }
        }
    }
    val directTrailer = state.trailerVideoKey != null && !state.trailerFromMenu
    LaunchedEffect(directTrailer) {
        if (directTrailer) {
            directTrailerWasOpen = true
        } else if (directTrailerWasOpen) {
            directTrailerWasOpen = false
            withFrameNanos { }
            if (!runCatching { handles.trailer.requestFocus() }.getOrDefault(false)) {
                runCatching { handles.play.requestFocus() }
            }
        }
    }
}

@Composable
private fun MovieOptionsPopup(
    movie: MovieEntity,
    displayTitle: String,
    posterUrl: String?,
    year: String?,
    categoryName: String?,
    meta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    trailerKey: String?,
    subs: List<LinkedSubtitle>,
    vm: MovieViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onTrailer: (String) -> Unit,
    onFullDetails: () -> Unit,
    onSetTmdbName: () -> Unit,
    onDeleteSubs: () -> Unit,
) {
    val sep = stringResource(R.string.content_epg_bits_separator)
    val inHistory by produceState(false, movie.id) { value = vm.isInHistory(movie) }
    val actions = rememberMovieMenuActions(
        movie = movie,
        meta = meta,
        metadataMode = metadataMode,
        isFavorite = isFavorite,
        watched = watched,
        alreadyDownloaded = alreadyDownloaded,
        trailerKey = trailerKey,
        subs = subs,
        vm = vm,
        toast = toast,
        onDismiss = onDismiss,
        onTrailer = onTrailer,
        onFullDetails = onFullDetails,
        onSetTmdbName = onSetTmdbName,
        onDeleteSubs = onDeleteSubs,
    )
    MonoVodOptionsMenu(
        title = displayTitle,
        subtitle = listOfNotNull(year, categoryName).joinToString(sep).ifBlank { null },
        posterUrl = posterUrl,
        menu = ContentMenu.MOVIE,
        actions = actions,
        disabled = setOfNotNull(
            DetailsMenuKeys.PLAY_TRAILER.takeIf { trailerKey == null },
            DetailsMenuKeys.REMOVE_HISTORY.takeIf { !inHistory },
            DetailsMenuKeys.TMDB_DETAILS.takeIf { !(metadataMode.enrich && meta != null) },
            DetailsMenuKeys.DELETE_SUBTITLES.takeIf { subs.isEmpty() },
        ),
        onDismiss = onDismiss,
        firstFocusKey = DetailsMenuKeys.FAVOURITE,
    )
}

@Composable
private fun rememberMovieMenuActions(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    isFavorite: Boolean,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    trailerKey: String?,
    subs: List<LinkedSubtitle>,
    vm: MovieViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onTrailer: (String) -> Unit,
    onFullDetails: () -> Unit,
    onSetTmdbName: () -> Unit,
    onDeleteSubs: () -> Unit,
): List<MenuAction> = movieWatchAndLibraryActions(
    movie = movie, isFavorite = isFavorite, watched = watched, alreadyDownloaded = alreadyDownloaded,
    trailerKey = trailerKey, vm = vm, toast = toast, onDismiss = onDismiss, onTrailer = onTrailer,
) + movieDetailsActions(
    movie = movie, meta = meta, metadataMode = metadataMode, subs = subs, vm = vm, toast = toast,
    onDismiss = onDismiss, onFullDetails = onFullDetails, onSetTmdbName = onSetTmdbName, onDeleteSubs = onDeleteSubs,
)

@Composable
private fun movieWatchAndLibraryActions(
    movie: MovieEntity,
    isFavorite: Boolean,
    watched: Boolean,
    alreadyDownloaded: Boolean,
    trailerKey: String?,
    vm: MovieViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onTrailer: (String) -> Unit,
): List<MenuAction> {
    val alreadyDownloadedMsg = stringResource(R.string.content_already_downloaded)
    return buildList {
        add(MenuAction(DetailsMenuKeys.PLAY_TRAILER, stringResource(R.string.content_play_trailer), OwnTVIcon.PLAY_CIRCLE, group = VodGroupWatch) {
            trailerKey?.let(onTrailer)
        })
        if (!isJellyfinCatalogItem(movie.streamUrl)) {
            add(MenuAction(DetailsMenuKeys.PLAY_EXTERNAL, stringResource(R.string.content_play_external_short), OwnTVIcon.EXTERNAL, group = VodGroupWatch) {
                onDismiss(); vm.playExternal(movie)
            })
        }
        add(MenuAction(DetailsMenuKeys.FAVOURITE, stringResource(if (isFavorite) R.string.content_remove_favourite else R.string.content_add_favourite), OwnTVIcon.FAVORITE, group = VodGroupLibrary) {
            vm.toggleFavorite(movie); onDismiss()
        })
        add(MenuAction(DetailsMenuKeys.MARK_WATCHED, stringResource(if (watched) R.string.content_mark_unwatched else R.string.content_mark_watched), OwnTVIcon.CHECK, group = VodGroupLibrary) {
            if (watched) vm.markMovieUnwatched(movie) else vm.markMovieWatched(movie)
            onDismiss()
        })
        add(MenuAction(DOWNLOAD_ACTION, stringResource(R.string.content_download), OwnTVIcon.DOWNLOADS, group = VodGroupLibrary) {
            onDismiss()
            if (alreadyDownloaded) toast.show(alreadyDownloadedMsg) else vm.download(movie)
        })
        add(MenuAction(DetailsMenuKeys.REMOVE_HISTORY, stringResource(R.string.content_remove_history), OwnTVIcon.HISTORY, group = VodGroupLibrary) {
            vm.removeFromHistory(movie.id); onDismiss()
        })
    }
}

@Composable
private fun movieDetailsActions(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    metadataMode: MetadataMode,
    subs: List<LinkedSubtitle>,
    vm: MovieViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
    onFullDetails: () -> Unit,
    onSetTmdbName: () -> Unit,
    onDeleteSubs: () -> Unit,
): List<MenuAction> {
    val refetchingMsg = stringResource(R.string.content_refetching_tmdb)
    return buildList {
        add(MenuAction(DetailsMenuKeys.TMDB_DETAILS, stringResource(R.string.content_movie_details), OwnTVIcon.INFO, group = VodGroupDetails) {
            if (meta != null) onFullDetails()
        })
        if (metadataMode.enrich) {
            add(MenuAction(DetailsMenuKeys.REFETCH_TMDB, stringResource(R.string.content_refetch_tmdb), OwnTVIcon.REFRESH, group = VodGroupDetails) {
                onDismiss(); toast.show(refetchingMsg); vm.refetchMovieMeta(movie)
            })
            add(MenuAction(DetailsMenuKeys.SET_TMDB_NAME, stringResource(R.string.content_set_tmdb_name), OwnTVIcon.PENCIL, group = VodGroupDetails) {
                onSetTmdbName()
            })
        }
        add(MenuAction(CHECK_THEINTRODB_ACTION, stringResource(R.string.content_check_theintrodb), OwnTVIcon.SKIP_NEXT, group = VodGroupDetails) {
            onDismiss(); TheIntroDbCheckRequests.movie(movie)
        })
        add(MenuAction(DetailsMenuKeys.DELETE_SUBTITLES, stringResource(R.string.content_delete_subtitles), OwnTVIcon.SUBTITLE, group = VodGroupDetails) {
            if (subs.isNotEmpty()) onDeleteSubs()
        })
    }
}

@Composable
internal fun MovieTmdbOverrideDialog(
    movie: MovieEntity,
    vm: MovieViewModel,
    toast: InAppToastState,
    onDismiss: () -> Unit,
) {
    val researchingMsg = stringResource(R.string.content_researching_tmdb)
    var prefill by remember(movie.id) { mutableStateOf<MovieViewModel.TmdbNamePrefill?>(null) }
    LaunchedEffect(movie.id) { prefill = vm.movieTmdbNamePrefill(movie) }
    prefill?.let { p ->
        SetTmdbNameDialog(
            initialTitle = p.title,
            initialYear = p.year,
            hasOverride = p.hasOverride,
            onSave = { title, year ->
                onDismiss()
                vm.setMovieTmdbName(movie, title, year)
                toast.show(researchingMsg)
            },
            onClear = {
                onDismiss()
                vm.clearMovieTmdbName(movie)
                toast.show(researchingMsg)
            },
            onDismiss = onDismiss,
        )
    }
}

@Composable
internal fun MovieDeleteSubtitlesOverlay(
    movie: MovieEntity,
    displayTitle: String,
    subs: List<LinkedSubtitle>,
    vm: MovieViewModel,
    onSubsChanged: (List<LinkedSubtitle>) -> Unit,
    onClosePopup: (closeMenu: Boolean) -> Unit,
) {
    if (subs.isEmpty()) {
        onClosePopup(false)
        return
    }
    SubtitleDeletePopup(
        contentTitle = displayTitle,
        items = subs,
        onDelete = { sub ->
            vm.deleteSubtitle(sub.cacheId)
            val remaining = subs.filterNot { it.cacheId == sub.cacheId }
            onSubsChanged(remaining)
            if (remaining.isEmpty()) onClosePopup(true)
        },
        onDismiss = { onClosePopup(false) },
    )
}

@Composable
private fun buildMovieReadingDetails(
    displayTitle: String,
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    posterUrl: String?,
    backdropUrl: String?,
    year: String?,
    rating: Double?,
    genres: List<String>,
    plot: String?,
): MediaDetailsUi {
    val sep = stringResource(R.string.content_metadata_separator)
    val displayRating = positiveRatingOrNull(rating) ?: positiveRatingOrNull(meta?.rating) ?: positiveRatingOrNull(movie.rating)
    val runtime = movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    val metaLine = listOfNotNull(
        year,
        displayRating?.let { stringResource(R.string.content_rating, it).westernDigits() },
        runtime,
    ).joinToString(sep)
    return MediaDetailsUi(
        title = displayTitle,
        backdropUrl = backdropUrl,
        logoUrl = MetadataImages.logo(meta?.logoPath),
        posterUrl = posterUrl,
        metaLine = metaLine,
        genres = genres,
        plot = plot,
        cast = MetadataCast.parse(meta?.castJson),
    )
}
