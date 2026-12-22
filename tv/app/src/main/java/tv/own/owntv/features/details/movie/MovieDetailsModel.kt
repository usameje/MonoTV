package tv.own.owntv.features.details.movie

import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.compose.koinInject
import tv.own.owntv.R
import tv.own.owntv.core.database.dao.LinkedSubtitle
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.CastMember
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.details.SimilarMovieItem
import tv.own.owntv.features.details.SimilarMoviesReader
import tv.own.owntv.features.details.resolveRatingForDisplay
import tv.own.owntv.features.live.displayLabel
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.DetailsFacts
import tv.own.owntv.ui.shared.details.DetailsFactsInput
import tv.own.owntv.ui.shared.details.DetailsFactsResolver
import tv.own.owntv.ui.shared.details.canResume
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.details.progressFraction
import tv.own.owntv.ui.shared.details.remainingSeconds
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.westernDigits

/** Everything the movie page draws, merged once from the provider row, TMDB's cache and local state. */
@Immutable
internal data class MovieDetailsUi(
    val title: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val posterUrl: String?,
    val year: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    val facts: DetailsFacts,
    val cast: List<CastMember>,
    val trailerKey: String?,
    val meta: MetadataCacheEntity?,
    val metadataMode: MetadataMode,
    val categoryName: String?,
    val isFavorite: Boolean,
    val alreadyDownloaded: Boolean,
    val completed: Boolean,
    val resumable: Boolean,
    val positionMs: Long,
    val remainingSecs: Int?,
    val progress: Float?,
    val externalPlayerOn: Boolean,
    val similar: List<SimilarMovieItem>,
    val subtitles: List<LinkedSubtitle>,
)

/** What the provider and TMDB know before the merge, read straight from the entities. */
private data class MovieSources(
    val title: String,
    val logoUrl: String?,
    val backdropUrl: String?,
    val posterUrl: String?,
    val year: String?,
    val genres: List<String>,
    val rating: Double?,
    val ratingSource: RatingSource,
    val cast: List<CastMember>,
    val trailerKey: String?,
)

@Composable
internal fun rememberMovieDetailsUi(movie: MovieEntity, vm: MovieViewModel, removedSubs: Set<Long>): MovieDetailsUi {
    val selectedMovieMeta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
    val selectedMovie by vm.selectedMovie.collectAsStateWithLifecycle()
    val movieProgress by vm.movieProgress.collectAsStateWithLifecycle()
    val selectedProgress by vm.selectedProgress.collectAsStateWithLifecycle()
    val favoriteIds by vm.favoriteIds.collectAsStateWithLifecycle()
    val downloadStates by vm.downloadStates.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val externalPlayerOn by vm.externalPlayerOn.collectAsStateWithLifecycle()
    val railItems by vm.railItems.collectAsStateWithLifecycle()
    val sourceNames by vm.sourceNames.collectAsStateWithLifecycle()
    val mine = selectedMovieMeta?.takeIf { it.movieId == movie.id }
    val meta = mine?.cache
    val sources = remember(movie, meta, metadataMode, mine?.localImdbRating) {
        readSources(movie, meta, metadataMode, mine?.localImdbRating)
    }
    val categoryName = movie.categoryId?.let { id -> railItems.firstOrNull { it.key == LiveKey.Folder(id) } }
        ?.let { ProviderTags.parse(it.displayLabel(R.string.content_category_all_movies)).name }
    var loadedSubs by remember(movie.id) { mutableStateOf<List<LinkedSubtitle>>(emptyList()) }
    LaunchedEffect(movie.id) { loadedSubs = runCatching { vm.downloadedSubtitles(movie) }.getOrDefault(emptyList()) }
    // A deletion is written in the background: the page drops it at once instead of reading again.
    val subtitles = remember(loadedSubs, removedSubs) { loadedSubs.filterNot { it.cacheId in removedSubs } }
    // The real size once it is stored (playback or get_vod_info): the badge changes in place, nothing moves.
    val qualityRank = tv.own.owntv.features.vod.mono.rememberMovieQualityRank(movie)
    val language = currentMetadataLanguage()
    val facts = remember(movie, meta, metadataMode, language, sources.title, subtitles, sourceNames, categoryName, qualityRank) {
        DetailsFactsResolver.resolve(
            factsInput(movie, meta, metadataMode, sources, subtitles, sourceNames[movie.sourceId], categoryName, qualityRank, language),
        )
    }
    val similarReader = koinInject<SimilarMoviesReader>()
    var similar by remember(movie.id) { mutableStateOf<List<SimilarMovieItem>>(emptyList()) }
    LaunchedEffect(movie.id, sources.genres) { similarReader.observe(movie, sources.genres).collect { similar = it } }
    val progress = movieProgress[movie.id] ?: selectedProgress?.takeIf { selectedMovie?.id == movie.id }
    val completed = progress?.let { vm.isMovieCompleted(it) } == true
    val pos = progress?.positionMs ?: 0L
    val dur = progress?.durationMs ?: 0L
    val resumable = canResume(pos, dur, completed)
    return MovieDetailsUi(
        title = sources.title, logoUrl = sources.logoUrl, backdropUrl = sources.backdropUrl,
        posterUrl = sources.posterUrl, year = sources.year, genres = sources.genres, rating = sources.rating,
        ratingSource = sources.ratingSource, facts = facts, cast = sources.cast, trailerKey = sources.trailerKey,
        meta = meta, metadataMode = metadataMode, categoryName = categoryName,
        isFavorite = movie.id in favoriteIds, alreadyDownloaded = downloadStates[movie.id] != null,
        completed = completed, resumable = resumable, positionMs = pos,
        remainingSecs = remainingSeconds(pos, dur, completed),
        progress = progressFraction(pos, dur, completed)?.takeIf { resumable },
        externalPlayerOn = externalPlayerOn, similar = similar, subtitles = subtitles,
    )
}

private fun factsInput(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    mode: MetadataMode,
    sources: MovieSources,
    subtitles: List<LinkedSubtitle>,
    sourceName: String?,
    categoryName: String?,
    qualityRank: Int,
    language: String,
) = DetailsFactsInput(
    rawName = movie.name,
    tmdbWins = mode.tmdbWins,
    language = language,
    providerPlot = movie.plot,
    tmdbPlot = meta?.overview?.takeIf { mode.enrich },
    providerRuntimeSecs = movie.durationSecs,
    tmdbRuntimeMin = meta?.runtimeMin?.takeIf { mode.enrich },
    certification = meta?.certification?.takeIf { mode.enrich },
    qualityRank = qualityRank,
    advertisedCapabilities = movie.advertisedCapabilities,
    audioKind = movie.audioKind,
    providerLanguage = movie.providerLanguage,
    originalLanguage = meta?.originalLanguage,
    subtitleLang = movie.subtitleLang,
    downloadedSubtitleLangs = subtitles.mapNotNull { it.languageName ?: it.language },
    cast = sources.cast.map { it.name },
    providerOriginalTitle = movie.providerOriginalTitle,
    displayTitle = sources.title,
    releaseDate = movie.releaseDate,
    sourceName = sourceName,
    categoryName = categoryName,
)

private fun readSources(movie: MovieEntity, meta: MetadataCacheEntity?, mode: MetadataMode, localImdb: Double?): MovieSources {
    val tmdbWins = mode.tmdbWins
    val cleaned = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name)
    val tmdbPoster = MetadataImages.poster(meta?.posterPath)
    val provPoster = movie.posterUrl?.takeIf { it.isNotBlank() }
    val year = (if (tmdbWins) meta?.year else null)
        ?: effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
        ?: meta?.year
    val (rating, source) = resolveRatingForDisplay(localImdb, movie.rating, meta?.rating, mode)
    return MovieSources(
        title = resolveDetailsTitle(meta?.title, cleaned, movie.name, tmdbWins),
        logoUrl = MetadataImages.logo(meta?.logoPath),
        backdropUrl = MetadataImages.backdrop(meta?.backdropPath, size = "w1280") ?: movie.backdropUrl?.takeIf { it.isNotBlank() },
        posterUrl = if (tmdbWins) tmdbPoster ?: provPoster else provPoster ?: tmdbPoster,
        year = year?.toString()?.westernDigits(),
        genres = parseJsonStringList(meta?.genresJson),
        rating = rating,
        ratingSource = source,
        cast = MetadataCast.parse(meta?.castJson).distinctBy { it.name },
        trailerKey = if (mode.enrich) meta?.trailerKey?.takeIf { it.isNotBlank() } else null,
    )
}
