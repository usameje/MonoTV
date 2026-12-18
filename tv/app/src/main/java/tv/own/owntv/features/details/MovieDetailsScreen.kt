package tv.own.owntv.features.details

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.components.InAppToast
import tv.own.owntv.ui.components.OwnTVIcon
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.rememberInAppToast
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.details.remainingSeconds
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private enum class MovieDetailsSection { HEADER, CAST, SIMILAR }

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

@Composable
internal fun MovieDetailsScreen(
    movie: MovieEntity,
    vm: MovieViewModel,
    onFullscreen: () -> Unit,
    onChildFocused: () -> Unit,
    restoreFocus: Boolean,
    onRestored: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val state = rememberMovieDetailsState(movie, vm)
    val listState = rememberLazyListState()
    val playFocus = remember { FocusRequester() }
    val trailerFocus = remember { FocusRequester() }
    val moreFocus = remember { FocusRequester() }
    val toast = rememberInAppToast()
    var overlayState by remember(movie.id) { mutableStateOf(MovieOverlayState()) }

    BackHandler { vm.closeMovie() }
    LaunchedEffect(movie.id) { vm.onMovieFocused(movie) }
    LaunchedEffect(movie.id, restoreFocus) {
        listState.scrollToItem(0)
        withFrameNanos { }
        runCatching { playFocus.requestFocus() }
        if (restoreFocus) onRestored()
    }
    val goFullscreen: () -> Unit = {
        if (!state.externalPlayerOn || isJellyfinCatalogItem(movie.streamUrl)) onFullscreen()
    }

    MovieDetailsBody(
        movie = movie, resolved = state.resolved, similar = state.similar,
        resumable = state.resumable, remainingSecs = state.remainingSecs, progressFraction = state.progressFraction,
        isFavorite = state.isFavorite, listState = listState, playFocus = playFocus,
        trailerFocus = trailerFocus, moreFocus = moreFocus, toast = toast,
        onChildFocused = onChildFocused,
        onPlay = { vm.play(movie, if (state.resumable) state.posMs else 0L); goFullscreen() },
        onStartOver = { vm.play(movie, 0L); goFullscreen() },
        onToggleFavorite = { vm.toggleFavorite(movie) },
        onTrailer = { key -> overlayState = overlayState.copy(trailerVideoKey = key, trailerFromMenu = false) },
        onMoreText = { overlayState = overlayState.copy(showOverview = true) },
        onOpenMenu = { overlayState = overlayState.copy(menuOpen = true) },
        onSelectSimilar = { vm.openMovie(it.movie, push = true) },
        modifier = modifier,
    )
    MovieDetailsOverlays(
        movie = movie, displayTitle = state.resolved.displayTitle, posterUrl = state.resolved.posterUrl,
        backdropUrl = state.resolved.backdropUrl, year = state.resolved.year, plot = state.resolved.plot,
        genres = state.resolved.genres, categoryName = state.categoryName, meta = state.meta,
        metadataMode = state.metadataMode, isFavorite = state.isFavorite, watched = state.completed,
        alreadyDownloaded = state.alreadyDownloaded, trailerKey = state.resolved.trailerKey, vm = vm,
        toast = toast, state = overlayState, onStateChange = { overlayState = it },
        playFocus = playFocus, trailerFocus = trailerFocus, moreFocus = moreFocus,
    )
}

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
    val resolved = remember(movie, meta, metadataMode) { resolveMovieFields(movie, meta, metadataMode) }
    val categoryName = movie.categoryId?.let { id -> railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_movies)).name }
    val progress = movieProgress[movie.id] ?: selectedProgress?.takeIf { selectedMovie?.id == movie.id }
    val completed = progress?.let { vm.isMovieCompleted(it) } == true
    val posMs = progress?.positionMs ?: 0L
    val durMs = progress?.durationMs ?: 0L
    val resumable = canResume(posMs, durMs, completed)
    val similarReader = koinInject<SimilarMoviesReader>()
    var similar by remember(movie.id) { mutableStateOf<List<SimilarMovieItem>>(emptyList()) }
    LaunchedEffect(movie.id, resolved.genres) { similar = similarReader.load(movie, resolved.genres) }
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
    resolved: ResolvedMovieDetails,
    similar: List<SimilarMovieItem>,
    resumable: Boolean,
    remainingSecs: Int?,
    progressFraction: Float?,
    isFavorite: Boolean,
    listState: androidx.compose.foundation.lazy.LazyListState,
    playFocus: FocusRequester,
    trailerFocus: FocusRequester,
    moreFocus: FocusRequester,
    toast: tv.own.owntv.ui.components.InAppToastState,
    onChildFocused: () -> Unit,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenMenu: () -> Unit,
    onSelectSimilar: (SimilarMovieItem) -> Unit,
    modifier: Modifier = Modifier,
) {
    MonoShellTheme {
        val spacing = MonoThemeTokens.spacing
        val (horizontalPad, topPad) = detailsContentPadding()
        Box(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
            DetailsBackdrop(resolved.backdropUrl)
            LazyColumn(
                state = listState,
                contentPadding = PaddingValues(top = topPad, bottom = spacing.xxl),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(key = MovieDetailsSection.HEADER, contentType = MovieDetailsSection.HEADER) {
                    MovieDetailsHeader(
                        movie = movie,
                        resolved = resolved,
                        horizontalPad = horizontalPad,
                        resumable = resumable,
                        remainingSecs = remainingSecs,
                        progressFraction = progressFraction,
                        isFavorite = isFavorite,
                        playFocus = playFocus,
                        trailerFocus = trailerFocus,
                        moreFocus = moreFocus,
                        onPlay = onPlay,
                        onStartOver = onStartOver,
                        onToggleFavorite = onToggleFavorite,
                        onTrailer = onTrailer,
                        onMoreText = onMoreText,
                        onOpenMenu = onOpenMenu,
                    )
                }
                if (resolved.cast.isNotEmpty()) {
                    item(key = MovieDetailsSection.CAST, contentType = MovieDetailsSection.CAST) {
                        DetailsCastRow(resolved.cast, Modifier.padding(top = spacing.xl))
                    }
                }
                if (similar.isNotEmpty()) {
                    item(key = MovieDetailsSection.SIMILAR, contentType = MovieDetailsSection.SIMILAR) {
                        SimilarMoviesRow(
                            items = similar,
                            topPadding = if (resolved.cast.isEmpty()) spacing.xl else spacing.sm,
                            onSelectMovie = onSelectSimilar,
                        )
                    }
                }
            }
            InAppToast(toast)
        }
    }
}

@Composable
private fun MovieDetailsHeader(
    movie: MovieEntity,
    resolved: ResolvedMovieDetails,
    horizontalPad: Dp,
    resumable: Boolean,
    remainingSecs: Int?,
    progressFraction: Float?,
    isFavorite: Boolean,
    playFocus: FocusRequester,
    trailerFocus: FocusRequester,
    moreFocus: FocusRequester,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onMoreText: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val runtime = movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    Column(Modifier.padding(horizontal = horizontalPad), verticalArrangement = Arrangement.spacedBy(spacing.md)) {
        DetailsHeaderTitle(title = resolved.displayTitle, logoUrl = resolved.logoUrl, compact = false)
        DetailsMetadataRow(resolved.year, runtime, resolved.genres, resolved.rating, resolved.ratingSource, resolved.badges)
        if (progressFraction != null) DetailsProgressBar(progressFraction, Modifier.width(240.dp))
        if (!resolved.plot.isNullOrBlank()) DetailsSynopsis(plot = resolved.plot, maxLines = 4, onMore = onMoreText)
        Spacer(Modifier.height(spacing.xs))
        MovieDetailsActionsRow(
            resumable = resumable, remainingSecs = remainingSecs, isFavorite = isFavorite,
            trailerKey = resolved.trailerKey, playFocus = playFocus, trailerFocus = trailerFocus,
            moreFocus = moreFocus, onPlay = onPlay, onStartOver = onStartOver,
            onToggleFavorite = onToggleFavorite, onTrailer = onTrailer, onOpenMenu = onOpenMenu,
        )
    }
}

@Composable
private fun MovieDetailsActionsRow(
    resumable: Boolean,
    remainingSecs: Int?,
    isFavorite: Boolean,
    trailerKey: String?,
    playFocus: FocusRequester,
    trailerFocus: FocusRequester,
    moreFocus: FocusRequester,
    onPlay: () -> Unit,
    onStartOver: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTrailer: (String) -> Unit,
    onOpenMenu: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val sep = stringResource(R.string.content_epg_bits_separator)
    val playLabel = if (resumable) {
        val left = remainingSecs?.let { stringResource(R.string.home_time_left, vodRuntime(it)) }
        if (left != null) stringResource(R.string.common_resume) + sep + left else stringResource(R.string.common_resume)
    } else stringResource(R.string.content_play)
    Row(Modifier.focusGroup(), horizontalArrangement = Arrangement.spacedBy(spacing.sm), verticalAlignment = Alignment.CenterVertically) {
        DetailsActionButton(
            text = playLabel, icon = OwnTVIcon.PLAY, iconFilled = true, primary = true,
            onClick = onPlay, modifier = Modifier.focusRequester(playFocus),
        )
        if (resumable) DetailsActionButton(text = stringResource(R.string.common_start_over), onClick = onStartOver, icon = OwnTVIcon.REFRESH)
        DetailsActionButton(
            text = stringResource(if (isFavorite) R.string.content_favorited else R.string.content_favorite),
            icon = OwnTVIcon.FAVORITE, iconFilled = isFavorite, onClick = onToggleFavorite,
        )
        trailerKey?.let { key ->
            DetailsActionButton(
                text = stringResource(R.string.home_trending_trailer), icon = OwnTVIcon.PLAY_CIRCLE,
                onClick = { onTrailer(key) }, modifier = Modifier.focusRequester(trailerFocus),
            )
        }
        DetailsActionButton(text = null, onClick = onOpenMenu, modifier = Modifier.focusRequester(moreFocus), icon = OwnTVIcon.MORE)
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
    val tmdbRating = meta?.rating?.takeIf { it > 0.0 }
    val provRating = movie.rating?.takeIf { it > 0.0 }
    val (rating, source) = if (tmdbWins) {
        if (tmdbRating != null) tmdbRating to RatingSource.TMDB else provRating to RatingSource.IMDB
    } else {
        if (provRating != null) provRating to RatingSource.IMDB else tmdbRating to RatingSource.TMDB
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
