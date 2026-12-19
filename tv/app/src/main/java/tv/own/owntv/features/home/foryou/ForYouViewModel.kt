package tv.own.owntv.features.home.foryou

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import tv.own.owntv.core.customize.CustomizationStore
import tv.own.owntv.core.database.dao.MovieDao
import tv.own.owntv.core.database.dao.ProfileDao
import tv.own.owntv.core.database.dao.SeriesDao
import tv.own.owntv.core.database.dao.resolveExistingProfileId
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.home.NewReleasesReader
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.live.GuideReader
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.positiveRatingOrNull

private const val PREFETCH_PER_ROW = 8
private const val GUIDE_WINDOW_MS = 360 * 60_000L
private const val HALF_HOUR_MS = 30 * 60_000L

/**
 * Data and metadata state for the top-tab shell's "For you" Home rows (`New movies`, `New series`),
 * kept separate from [tv.own.owntv.features.home.HomeViewModel].
 */
class ForYouViewModel(
    private val reader: NewReleasesReader,
    private val metadata: MetadataRepository,
    private val movieDao: MovieDao,
    private val seriesDao: SeriesDao,
    private val progressDao: tv.own.owntv.core.database.dao.ProgressDao,
    private val settings: SettingsRepository,
    private val profileDao: ProfileDao,
    private val guide: GuideReader,
    private val customize: CustomizationStore,
) : ViewModel() {

    private val _newMovies = MutableStateFlow(ForYouRowState<MovieEntity>())
    val newMovies: StateFlow<ForYouRowState<MovieEntity>> = _newMovies.asStateFlow()

    private val _newSeries = MutableStateFlow(ForYouRowState<SeriesEntity>())
    val newSeries: StateFlow<ForYouRowState<SeriesEntity>> = _newSeries.asStateFlow()

    private val _cachedArtwork = MutableStateFlow<Map<String, CachedArtwork>>(emptyMap())
    val cachedArtwork: StateFlow<Map<String, CachedArtwork>> = _cachedArtwork.asStateFlow()

    private val _cachedPosters = MutableStateFlow<Map<String, String>>(emptyMap())
    val cachedPosters: StateFlow<Map<String, String>> = _cachedPosters.asStateFlow()

    private val _panelMeta = MutableStateFlow<Map<String, PanelMetadata>>(emptyMap())
    val panelMeta: StateFlow<Map<String, PanelMetadata>> = _panelMeta.asStateFlow()

    private val _fallbackGuide = MutableStateFlow(GuideSliceState())
    val fallbackGuide: StateFlow<GuideSliceState> = _fallbackGuide.asStateFlow()

    var lastFocus: ForYouFocusTarget = ForYouFocusTarget.Hero

    private var loadJob: Job? = null
    private var prefetchJob: Job? = null
    private val resolvingKeys = mutableSetOf<String>()
    private val prefetchedKeys = mutableSetOf<String>()

    fun refresh(profileId: Long?) {
        val pid = profileId?.takeIf { it >= 0 } ?: return
        loadJob?.cancel()
        prefetchJob?.cancel()
        loadJob = viewModelScope.launch {
            val moviesTask = async { loadMoviesRow(pid) }
            val seriesTask = async { loadSeriesRow(pid) }
            val allPrefetch = awaitAll(moviesTask, seriesTask).flatten()
            scheduleBackgroundPrefetch(allPrefetch)
        }
    }

    private suspend fun loadMoviesRow(profileId: Long): List<ForYouResolveTarget> {
        val movies = runCatching { reader.loadNewMovies(profileId) }.getOrDefault(emptyList())
        _newMovies.value = ForYouRowState(movies, loading = false)
        val cached = runCatching { metadata.cachedMovieArtwork(movies) }.getOrDefault(emptyMap())
        if (cached.isNotEmpty()) {
            _cachedArtwork.update { it + cached.mapKeys { (id, _) -> movieMetaKey(id) } }
        }
        val posters = runCatching { metadata.cachedMoviePosters(movies) }.getOrDefault(emptyMap())
        if (posters.isNotEmpty()) {
            _cachedPosters.update { it + posters.mapKeys { (id, _) -> movieMetaKey(id) } }
        }
        return movies.take(PREFETCH_PER_ROW).map { ForYouResolveTarget.Movie(it) }
    }

    private suspend fun loadSeriesRow(profileId: Long): List<ForYouResolveTarget> {
        val series = runCatching { reader.loadNewSeries(profileId) }.getOrDefault(emptyList())
        _newSeries.value = ForYouRowState(series, loading = false)
        val cached = runCatching { metadata.cachedSeriesArtwork(series) }.getOrDefault(emptyMap())
        if (cached.isNotEmpty()) {
            _cachedArtwork.update { it + cached.mapKeys { (id, _) -> seriesMetaKey(id) } }
        }
        val posters = runCatching { metadata.cachedSeriesPosters(series) }.getOrDefault(emptyMap())
        if (posters.isNotEmpty()) {
            _cachedPosters.update { it + posters.mapKeys { (id, _) -> seriesMetaKey(id) } }
        }
        return series.take(PREFETCH_PER_ROW).map { ForYouResolveTarget.Series(it) }
    }

    private fun scheduleBackgroundPrefetch(targets: List<ForYouResolveTarget>) {
        if (targets.isEmpty()) return
        prefetchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!settings.metadataConfig().enabled) return@launch
            for (target in targets.distinctBy { it.metaKey }) {
                if (!prefetchedKeys.add(target.metaKey)) continue
                if (_panelMeta.value.containsKey(target.metaKey)) continue
                resolveTarget(target)
            }
        }
    }

    /** Cache-only lookup for Continue watching cards (zero network). */
    fun loadContinueCachedArtwork(items: List<LauncherContinuationItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch(Dispatchers.IO) {
            val movieIds = items.filter { it.kind == LauncherContinuationKind.MOVIE }.map { it.sourceItemId }.distinct()
            val episodeIds = items.filter { it.kind == LauncherContinuationKind.EPISODE }.map { it.targetItemId }.distinct()
            val movies = if (movieIds.isEmpty()) emptyList() else movieDao.getByIds(movieIds)
            val episodes = episodeIds.mapNotNull { seriesDao.getEpisodeById(it) }
            val seriesIds = episodes.map { it.seriesId }.distinct()
            val seriesList = if (seriesIds.isEmpty()) emptyList() else seriesDao.getSeriesByIds(seriesIds)
            val movieArt = if (movies.isEmpty()) emptyMap() else metadata.cachedMovieArtwork(movies)
            val seriesArt = if (seriesList.isEmpty()) emptyMap() else metadata.cachedSeriesArtwork(seriesList)
            val epToSeries = episodes.associate { it.id to it.seriesId }
            val updates = buildMap {
                for (item in items) {
                    val art = when (item.kind) {
                        LauncherContinuationKind.MOVIE -> movieArt[item.sourceItemId]
                        LauncherContinuationKind.EPISODE -> epToSeries[item.targetItemId]?.let { seriesArt[it] }
                        LauncherContinuationKind.LIVE -> null
                    }
                    if (art != null) put(continueMetaKey(item.stableKey), art)
                }
            }
            if (updates.isNotEmpty()) _cachedArtwork.update { it + updates }
        }
    }

    /** Called after focus rests ~300 ms on a card. */
    fun onCardRested(target: ForYouResolveTarget) {
        val key = target.metaKey
        if (_panelMeta.value.containsKey(key) || !resolvingKeys.add(key)) return
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { resolveTarget(target) }
            } finally {
                resolvingKeys.remove(key)
            }
        }
    }

    /** Loads a current-programme slice for favourite channels if HomeFeed did not load one. */
    fun ensureFavoriteGuide(channels: List<ChannelEntity>) {
        if (channels.isEmpty()) {
            _fallbackGuide.value = GuideSliceState()
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val pid = currentProfileId() ?: return@launch
            val now = System.currentTimeMillis()
            val windowStart = now / HALF_HOUR_MS * HALF_HOUR_MS
            val windowEnd = windowStart + GUIDE_WINDOW_MS
            val programmes = guide.slice(
                channels = channels,
                cust = customize.observe(pid, MediaType.LIVE).first(),
                globalShiftMinutes = settings.epgOffsetMinutes.first(),
                from = windowStart,
                to = windowEnd,
            )
            _fallbackGuide.value = GuideSliceState(channels, programmes, windowStart, windowEnd, now)
        }
    }

    suspend fun savedMoviePositionMs(movieId: Long): Long = withContext(Dispatchers.IO) {
        val pid = currentProfileId() ?: return@withContext 0L
        progressDao.get(pid, MediaType.MOVIE, movieId)?.positionMs ?: 0L
    }

    private suspend fun resolveTarget(target: ForYouResolveTarget) {
        when (target) {
            is ForYouResolveTarget.Movie -> resolveMovieTarget(target.metaKey, target.movie)
            is ForYouResolveTarget.Series -> resolveSeriesTarget(target.metaKey, target.series)
            is ForYouResolveTarget.Continue -> resolveContinueTarget(target.metaKey, target.item)
            is ForYouResolveTarget.Trending -> resolveTrendingTarget(target.metaKey, target.item)
        }
    }

    private suspend fun resolveTrendingTarget(key: String, item: TrendingHomeItem) {
        val localRating = when (item) {
            is TrendingHomeItem.Movie -> localImdbRating(item.movie.sourceId, tv.own.owntv.core.model.MediaType.MOVIE.name, item.movie.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.movieLocalKey(item.movie))
            is TrendingHomeItem.Series -> localImdbRating(item.series.sourceId, tv.own.owntv.core.model.MediaType.SERIES.name, item.series.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.seriesLocalKey(item.series))
        }
        val (cache, durationSecs) = when (item) {
            is TrendingHomeItem.Movie -> runCatching {
                metadata.resolveKnownMovie(item.movie, item.snapshot.tmdbId)
            }.getOrNull() to item.movie.durationSecs
            is TrendingHomeItem.Series -> runCatching {
                metadata.resolveKnownSeries(item.series, item.snapshot.tmdbId)
            }.getOrNull() to null
        }
        val providerRating = when (item) {
            is TrendingHomeItem.Movie -> item.movie.rating
            is TrendingHomeItem.Series -> item.series.rating
        }
        if (cache != null) {
            publishCache(key, cache, durationSecs, providerRating, localRating)
        } else {
            val tmdbWins = settings.metadataConfig().mode.tmdbWins
            _panelMeta.update {
                it + (key to PanelMetadata(
                    rating = positiveRatingOrNull(item.snapshot.rating),
                    providerRating = positiveRatingOrNull(providerRating),
                    localImdbRating = localRating,
                    tmdbWins = tmdbWins,
                ))
            }
        }
    }

    private suspend fun resolveMovieTarget(key: String, movie: MovieEntity) {
        val localRating = localImdbRating(movie.sourceId, tv.own.owntv.core.model.MediaType.MOVIE.name, movie.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.movieLocalKey(movie))
        val cache = runCatching { metadata.resolveMovie(movie) }.getOrNull()
        val tmdbWins = settings.metadataConfig().mode.tmdbWins
        if (cache != null) publishCache(key, cache, movie.durationSecs, movie.rating, localRating)
        else _panelMeta.update {
            it + (key to PanelMetadata(
                providerRating = positiveRatingOrNull(movie.rating),
                localImdbRating = localRating,
                tmdbWins = tmdbWins,
                ratingSource = RatingSource.PROVIDER,
            ))
        }
    }

    private suspend fun resolveSeriesTarget(key: String, series: SeriesEntity) {
        val localRating = localImdbRating(series.sourceId, tv.own.owntv.core.model.MediaType.SERIES.name, series.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.seriesLocalKey(series))
        val cache = runCatching { metadata.resolveSeries(series) }.getOrNull()
        val tmdbWins = settings.metadataConfig().mode.tmdbWins
        if (cache != null) publishCache(key, cache, durationSecs = null, providerRating = series.rating, localRating = localRating)
        else _panelMeta.update {
            it + (key to PanelMetadata(
                providerRating = positiveRatingOrNull(series.rating),
                localImdbRating = localRating,
                tmdbWins = tmdbWins,
                ratingSource = RatingSource.PROVIDER,
            ))
        }
    }

    private suspend fun resolveContinueTarget(key: String, item: LauncherContinuationItem) {
        when (item.kind) {
            LauncherContinuationKind.MOVIE -> {
                val movie = movieDao.getById(item.sourceItemId) ?: return
                val localRating = localImdbRating(movie.sourceId, tv.own.owntv.core.model.MediaType.MOVIE.name, movie.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.movieLocalKey(movie))
                val cache = runCatching { metadata.resolveMovie(movie) }.getOrNull()
                val tmdbWins = settings.metadataConfig().mode.tmdbWins
                if (cache != null) {
                    publishCache(key, cache, movie.durationSecs, movie.rating, localRating)
                } else {
                    _panelMeta.update {
                        it + (key to PanelMetadata(
                            backdropUrl = movie.backdropUrl,
                            heroBackdropUrl = movie.backdropUrl,
                            overview = movie.plot,
                            year = movie.year ?: movie.parsedYear,
                            providerRating = positiveRatingOrNull(movie.rating),
                            localImdbRating = localRating,
                            ratingSource = RatingSource.PROVIDER,
                            tmdbWins = tmdbWins,
                            durationSecs = movie.durationSecs,
                        ))
                    }
                }
            }
            LauncherContinuationKind.EPISODE -> {
                val ep = seriesDao.getEpisodeById(item.targetItemId) ?: return
                val series = seriesDao.getSeriesById(ep.seriesId) ?: return
                val localRating = localImdbRating(series.sourceId, tv.own.owntv.core.model.MediaType.SERIES.name, series.remoteId ?: tv.own.owntv.core.metadata.MetadataRepository.seriesLocalKey(series))
                val showCache = runCatching { metadata.resolveSeries(series) }.getOrNull()
                val epCache = if (showCache?.overview.isNullOrBlank()) {
                    runCatching { metadata.resolveEpisode(series, ep) }.getOrNull()
                } else null
                val backdropPath = showCache?.backdropPath ?: epCache?.backdropPath ?: epCache?.posterPath
                val tmdbRating = positiveRatingOrNull(showCache?.rating)
                val provRating = positiveRatingOrNull(series.rating)
                val panel = PanelMetadata(
                    title = showCache?.title?.takeIf { t -> t.isNotBlank() },
                    backdropUrl = MetadataImages.backdrop(backdropPath) ?: series.backdropUrl,
                    heroBackdropUrl = MetadataImages.backdrop(backdropPath, size = "w1280") ?: series.backdropUrl,
                    logoUrl = MetadataImages.logo(showCache?.logoPath),
                    overview = showCache?.overview?.takeIf { o -> o.isNotBlank() }
                        ?: epCache?.overview?.takeIf { o -> o.isNotBlank() }
                        ?: ep.plot?.takeIf { o -> o.isNotBlank() }
                        ?: series.plot?.takeIf { o -> o.isNotBlank() },
                    year = showCache?.year ?: series.year ?: series.parsedYear,
                    rating = tmdbRating,
                    providerRating = provRating,
                    localImdbRating = localRating,
                    ratingSource = if (tmdbRating != null) RatingSource.TMDB else RatingSource.PROVIDER,
                    tmdbWins = settings.metadataConfig().mode.tmdbWins,
                    durationSecs = ep.durationSecs,
                    genres = parseGenres(showCache?.genresJson),
                    trailerKey = showCache?.trailerKey,
                )
                _panelMeta.update { it + (key to panel) }
                if (panel.backdropUrl != null || panel.logoUrl != null) {
                    _cachedArtwork.update {
                        it + (key to CachedArtwork(panel.backdropUrl, panel.heroBackdropUrl, panel.logoUrl))
                    }
                }
            }
            LauncherContinuationKind.LIVE -> Unit
        }
    }

    private suspend fun localImdbRating(sourceId: Long, contentType: String, streamId: String?): Double? {
        val id = streamId?.takeIf(String::isNotBlank) ?: return null
        return metadata.localImdbRatings(sourceId, contentType, listOf(id))[id]
    }

    private suspend fun publishCache(
        key: String,
        cache: MetadataCacheEntity,
        durationSecs: Int?,
        providerRating: Double?,
        localRating: Double? = null,
    ) {
        val backdrop = MetadataImages.backdrop(cache.backdropPath)
        val heroBackdrop = MetadataImages.backdrop(cache.backdropPath, size = "w1280")
        val logo = MetadataImages.logo(cache.logoPath)
        val poster = MetadataImages.poster(cache.posterPath)
        val panel = PanelMetadata(
            title = cache.title?.takeIf { it.isNotBlank() },
            backdropUrl = backdrop,
            heroBackdropUrl = heroBackdrop,
            logoUrl = logo,
            posterUrl = poster,
            overview = cache.overview?.takeIf { it.isNotBlank() },
            year = cache.year,
            rating = positiveRatingOrNull(cache.rating),
            providerRating = positiveRatingOrNull(providerRating),
            localImdbRating = localRating,
            ratingSource = RatingSource.TMDB,
            tmdbWins = settings.metadataConfig().mode.tmdbWins,
            durationSecs = durationSecs,
            genres = parseGenres(cache.genresJson),
            trailerKey = cache.trailerKey,
        )
        _panelMeta.update { it + (key to panel) }
        if (backdrop != null || logo != null) {
            _cachedArtwork.update { it + (key to CachedArtwork(backdrop, heroBackdrop, logo)) }
        }
        if (poster != null) {
            _cachedPosters.update { it + (key to poster) }
        }
    }

    private fun parseGenres(json: String?): List<String> {
        if (json.isNullOrBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
        }.getOrDefault(emptyList())
    }

    private suspend fun currentProfileId(): Long? {
        val preferred = settings.activeProfileId.first()
        return if (preferred >= 0) profileDao.resolveExistingProfileId(preferred) else null
    }
}
