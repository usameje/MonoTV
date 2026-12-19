package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.collect
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.jellyfin.isJellyfinCatalogItem
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.features.shell.components.cinematicQualityBadges
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.InAppToastState
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.positiveRatingOrNull
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.details.remainingSeconds
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class MovieDetailsSection { HEADER, SIMILAR, CAST }

@Stable
internal class MovieFocusHandles {
    val play = FocusRequester()
    val trailer = FocusRequester()
    val more = FocusRequester()
    val moreDetails = FocusRequester()
}

private data class ResolvedMovieDetails(
    val displayTitle: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val posterUrl: String?,
    val year: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    val badges: List<String>,
    val plot: String?,
    val cast: List<CastMember>,
    val trailerKey: String?,
)

private data class MovieDetailsState(
    val resolved: ResolvedMovieDetails,
    val meta: MetadataCacheEntity?,
    val metadataMode: MetadataMode,
    val categoryName: String?,
    val posMs: Long,
    val completed: Boolean,
    val resumable: Boolean,
    val remainingSecs: Int?,
    val progressFraction: Float?,
    val isFavorite: Boolean,
    val alreadyDownloaded: Boolean,
    val externalPlayerOn: Boolean,
    val similar: List<SimilarMovieItem>,
)

@Composable
internal fun MovieDetailsScreen(
    movie: MovieEntity,
    vm: MovieViewModel,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    onClose: () -> Unit = { vm.closeMovie() },
    modifier: Modifier = Modifier,
) {
    val state = rememberMovieDetailsState(movie, vm)
    val listState = rememberLazyListState()
    val handles = remember(movie.id) { MovieFocusHandles() }
    val toast = rememberInAppToast()
    val alreadyDownloadedMsg = stringResource(R.string.content_already_downloaded)
    var overlayState by remember(movie.id) { mutableStateOf(MovieOverlayState()) }

    BackHandler { onClose() }
    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    LaunchedEffect(movie.id, restoreFocus) {
        listState.scrollToItem(0)
        withFrameNanos { }
        runCatching { handles.play.requestFocus() }
        if (restoreFocus) onRestored()
    }
    val goFullscreen: () -> Unit = {
        if (!state.externalPlayerOn || isJellyfinCatalogItem(movie.streamUrl)) onFullscreen()
    }
    MovieDetailsBody(
        movie = movie, state = state, listState = listState, handles = handles, toast = toast,
        onChildFocused = onChildFocused,
        onPlay = { vm.play(movie, if (state.resumable) state.posMs else 0L); goFullscreen() },
        onStartOver = { vm.play(movie, 0L); goFullscreen() },
        onToggleFavorite = { vm.toggleFavorite(movie) },
        onTrailer = { key -> overlayState = overlayState.copy(trailerVideoKey = key, trailerFromMenu = false) },
        onDownload = { if (state.alreadyDownloaded) toast.show(alreadyDownloadedMsg) else vm.download(movie) },
        onMoreText = { overlayState = overlayState.copy(showOverview = true) },
        onMoreDetails = { overlayState = overlayState.copy(showFullDetails = true, detailsFromHero = true) },
        onOpenMenu = { overlayState = overlayState.copy(menuOpen = true) },
        onSelectSimilar = { vm.openMovie(it.movie, push = true) },
        modifier = modifier,
    )
    MovieDetailsOverlays(
        movie = movie, displayTitle = state.resolved.displayTitle, posterUrl = state.resolved.posterUrl,
        backdropUrl = state.resolved.backdropUrl, year = state.resolved.year, rating = state.resolved.rating,
        plot = state.resolved.plot,
        genres = state.resolved.genres, categoryName = state.categoryName, meta = state.meta,
        metadataMode = state.metadataMode, isFavorite = state.isFavorite, watched = state.completed,
        alreadyDownloaded = state.alreadyDownloaded, trailerKey = state.resolved.trailerKey, vm = vm,
        toast = toast, state = overlayState, onStateChange = { overlayState = it }, handles = handles,
    )
}

@Composable
private fun rememberMovieDetailsState(movie: MovieEntity, vm: MovieViewModel): MovieDetailsState {
    val selectedMovie by vm.selectedMovie.collectAsStateWithLifecycle()
    val selectedMovieMeta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val movieProgress by vm.movieProgress.collectAsStateWithLifecycle()
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val externalPlayerOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val meta = selectedMovieMeta?.takeIf { it.movieId == movie.id }?.cache
    val localImdbRating = selectedMovieMeta?.takeIf { it.movieId == movie.id }?.localImdbRating
    val resolved = remember(movie, meta, metadataMode, localImdbRating) {
        resolveMovieFields(movie, meta, metadataMode, localImdbRating)
    }
    val categoryName = movie.categoryId?.let { id -> railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_movies)).name }
    val progress = movieProgress[movie.id] ?: selectedProgress?.takeIf { selectedMovie?.id == movie.id }
    val completed = progress?.let { vm.isMovieCompleted(it) } == true
    val posMs = progress?.positionMs ?: 0L
    val durMs = progress?.durationMs ?: 0L
    val resumable = canResume(posMs, durMs, completed)
    val similarReader = koinInject<SimilarMoviesReader>()
    var similar by remember(movie.id) { mutableStateOf<List<SimilarMovieItem>>(emptyList()) }
    LaunchedEffect(movie.id, resolved.genres) {
        similarReader.observe(movie, resolved.genres).collect { similar = it }
    }
    return MovieDetailsState(
        resolved = resolved, meta = meta, metadataMode = metadataMode, categoryName = categoryName,
        posMs = posMs, completed = completed, resumable = resumable,
        remainingSecs = remainingSeconds(posMs, durMs, completed),
        progressFraction = progressFraction(posMs, durMs, completed)?.takeIf { resumable },
        isFavorite = favoriteIds.contains(movie.id), alreadyDownloaded = downloadStates[movie.id] != null,
        externalPlayerOn = externalPlayerOn, similar = similar,
    )
}

@Composable
private fun MovieDetailsBody(
    movie: MovieEntity,
    state: MovieDetailsState,
    listState: LazyListState,
    handles: MovieFocusHandles,
    toast: InAppToastState,
    onChildFocused: () -> Unit,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onDownload: () -> Unit,
    onMoreText: () -> Unit,
    onMoreDetails: () -> Unit,
    onOpenMenu: () -> Unit,
    onSelectSimilar: (SimilarMovieItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    val resolved = state.resolved
    val runtime = movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    val castNames = remember(resolved.cast) { resolved.cast.map { it.name } }
    val spacing = MonoThemeTokens.spacing
    val (horizontalPad, topPad) = detailsContentPadding()
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val heroMinHeight = detailsHeroMinHeight(maxHeight, fraction = 0.70f)
        DetailsBackdrop(resolved.backdropUrl)
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(bottom = spacing.xxl),
            modifier = Modifier.fillMaxSize(),
        ) {
            item(key = MovieDetailsSection.HEADER, contentType = MovieDetailsSection.HEADER) {
                DetailsHeroSection(
                    resolved.displayTitle, resolved.logoUrl, false, resolved.plot, 4, resolved.genres,
                    resolved.rating, resolved.ratingSource, runtime, resolved.year, castNames, resolved.badges,
                    horizontalPad, topPad, heroMinHeight, listState, onMoreText,
                ) {
                    MovieHeroStartActions(
                        state.resumable, state.remainingSecs, state.progressFraction, state.isFavorite,
                        resolved.trailerKey, handles, onPlay, onStartOver, onToggleFavorite,
                        onTrailer, onDownload, onMoreDetails, onOpenMenu,
                    )
                }
            }
            if (state.similar.isNotEmpty()) {
                item(key = MovieDetailsSection.SIMILAR, contentType = MovieDetailsSection.SIMILAR) {
                    SimilarMoviesRow(state.similar, topPadding = spacing.sm, onSelectMovie = onSelectSimilar)
                }
            }
            if (resolved.cast.isNotEmpty()) {
                item(key = MovieDetailsSection.CAST, contentType = MovieDetailsSection.CAST) {
                    DetailsCastRow(resolved.cast, Modifier.padding(top = spacing.sm))
                }
            }
        }
        InAppToast(toast)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MovieHeroStartActions(
    resumable: Boolean,
    remainingSecs: Int?,
    progressFraction: Float?,
    isFavorite: Boolean,
    trailerKey: String?,
    handles: MovieFocusHandles,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onDownload: () -> Unit,
    onMoreDetails: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    val playLabel = if (resumable) {
        val left = remainingSecs?.let { stringResource(R.string.home_time_left, vodRuntime(it)) }
        if (left != null) stringResource(R.string.common_resume) + sep + left else stringResource(R.string.common_resume)
    } else stringResource(R.string.content_play)
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        DetailsActionButton(null, onToggleFavorite, icon = OwnTVIcon.FAVORITE, iconFilled = isFavorite, compactIcon = true)
        trailerKey?.let { key ->
            DetailsActionButton(null, { onTrailer(key) }, icon = OwnTVIcon.PLAY_CIRCLE, compactIcon = true, modifier = Modifier.focusRequester(handles.trailer))
        }
        DetailsActionButton(null, onDownload, icon = OwnTVIcon.DOWNLOADS, compactIcon = true)
        DetailsActionButton(null, onOpenMenu, icon = OwnTVIcon.MORE, compactIcon = true, modifier = Modifier.focusRequester(handles.more))
    }
    DetailsActionButton(
        text = playLabel, icon = OwnTVIcon.PLAY, iconFilled = true, primary = true,
        onClick = onPlay, modifier = Modifier.fillMaxWidth().focusRequester(handles.play),
    )
    if (progressFraction != null) {
        DetailsProgressBar(progressFraction, Modifier.fillMaxWidth())
    }
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
        modifier = Modifier.focusGroup(),
    ) {
        if (resumable) {
            DetailsActionButton(stringResource(R.string.common_start_over), onStartOver, icon = OwnTVIcon.REFRESH)
        }
        DetailsActionButton(
            text = stringResource(R.string.details_more_details),
            icon = OwnTVIcon.INFO,
            onClick = onMoreDetails,
            modifier = Modifier.focusRequester(handles.moreDetails),
        )
    }
}

@Composable
private fun SimilarMoviesRow(
    items: List<SimilarMovieItem>,
    topPadding: Dp,
    onSelectMovie: (SimilarMovieItem) -> Unit,
) {
    ContentRow(
        title = stringResource(R.string.details_more_like_this),
        items = items,
        key = { it.movie.id },
        modifier = Modifier.padding(top = topPadding),
    ) { item ->
        PosterCard(
            title = item.displayTitle,
            image = item.posterUrl,
            year = item.year,
            rating = item.rating,
            ratingSource = item.ratingSource,
            showCaption = true,
            onClick = { onSelectMovie(item) },
        )
    }
}

private fun resolveMovieFields(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    mode: MetadataMode,
    localImdbRating: Double?,
): ResolvedMovieDetails {
    val tmdbWins = mode.tmdbWins
    val cleanedProvider = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name)
    val displayTitle = resolveDetailsTitle(meta?.title, cleanedProvider, movie.name, tmdbWins)
    val tmdbPoster = MetadataImages.poster(meta?.posterPath)
    val provPoster = movie.posterUrl?.takeIf { it.isNotBlank() }
    val posterUrl = if (tmdbWins) tmdbPoster ?: provPoster else provPoster ?: tmdbPoster
    val backdropUrl = MetadataImages.backdrop(meta?.backdropPath, size = "w1280")
        ?: movie.backdropUrl?.takeIf { it.isNotBlank() }
    val year = (if (tmdbWins) meta?.year else null)
        ?: effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
        ?: meta?.year
    val tmdbRating = positiveRatingOrNull(meta?.rating)
    val provRating = positiveRatingOrNull(movie.rating)
    val imdbRating = positiveRatingOrNull(localImdbRating)
    val (rating, source) = when {
        imdbRating != null -> imdbRating to RatingSource.IMDB
        tmdbWins && tmdbRating != null -> tmdbRating to RatingSource.TMDB
        !tmdbWins && provRating != null -> provRating to RatingSource.PROVIDER
        provRating != null -> provRating to RatingSource.PROVIDER
        tmdbRating != null -> tmdbRating to RatingSource.TMDB
        else -> null to RatingSource.PROVIDER
    }
    val tmdbPlot = meta?.overview?.takeIf { it.isNotBlank() }
    val provPlot = movie.plot?.takeIf { it.isNotBlank() }
    val plot = if (tmdbWins) tmdbPlot ?: provPlot else provPlot ?: tmdbPlot
    return ResolvedMovieDetails(
        displayTitle = displayTitle,
        logoUrl = MetadataImages.logo(meta?.logoPath),
        backdropUrl = backdropUrl,
        posterUrl = posterUrl,
        year = year?.toString()?.westernDigits(),
        genres = parseJsonStringList(meta?.genresJson),
        rating = rating,
        ratingSource = source,
        badges = cinematicQualityBadges(movie.qualityRank, movie.advertisedCapabilities),
        plot = plot,
        cast = MetadataCast.parse(meta?.castJson),
        trailerKey = if (mode.enrich) meta?.trailerKey?.takeIf { it.isNotBlank() } else null,
    )
}
