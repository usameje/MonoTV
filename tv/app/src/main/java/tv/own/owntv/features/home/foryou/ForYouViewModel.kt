package tv.own.owntv.features.home.foryou

import tv.own.owntv.ui.shared.details.pickOverview
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.collect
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
import tv.own.owntv.features.vod.mono.MetadataSettingsReload
import tv.own.owntv.ui.components.mono.FirstScreenGateMemory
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

    private data class LocalRatingIdentity(
        val sourceId: Long,
        val contentType: String,
        val streamId: String,
        val localKey: String,
    )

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

    private val _continueArtKeys = MutableStateFlow<List<String>?>(null)
    val continueArtKeys: StateFlow<List<String>?> = _continueArtKeys.asStateFlow()

    /** Keeps the For you gate open across tab switches, Details and playback for one profile and playlist. */
    val firstScreenGate = FirstScreenGateMemory()

    var lastFocus: ForYouFocusTarget = ForYouFocusTarget.Hero

    private var loadJob: Job? = null
    private var continueArtJob: Job? = null
    private var prefetchJob: Job? = null
    private var movieRatingsJob: Job? = null
    private var seriesRatingsJob: Job? = null
    private var focusedRatingJob: Job? = null
    private val resolvingKeys = mutableSetOf<String>()
    private val prefetchedKeys = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private var lastScope: Pair<Long, Long>? = null
    private var lastContinueItems: List<LauncherContinuationItem> = emptyList()

    init {
        MetadataSettingsReload(settings.metadataConfigFlow, viewModelScope) {
            val localRatings = _panelMeta.value.mapNotNull { (key, panel) ->
                panel.localImdbRating?.let { key to PanelMetadata(localImdbRating = it) }
            }.toMap()
            _panelMeta.value = localRatings
            _cachedArtwork.value = emptyMap()
            _cachedPosters.value = emptyMap()
            prefetchedKeys.clear()
            lastScope?.let { (pid, playlistId) -> refresh(pid, playlistId) }
            loadContinueCachedArtwork(lastContinueItems)
        }
    }

    fun refresh(profileId: Long?, playlistId: Long = 0L) {
        val pid = profileId?.takeIf { it >= 0 } ?: return
        val scope = pid to playlistId
        val firstLoad = lastScope == null
        val scopeChanged = lastScope != null && lastScope != scope
        lastScope = scope
        loadJob?.cancel()
        prefetchJob?.cancel()
        if (scopeChanged) {
            continueArtJob?.cancel()
            _cachedArtwork.value = emptyMap()
            _cachedPosters.value = emptyMap()
            _panelMeta.value = emptyMap()
            _fallbackGuide.value = GuideSliceState()
            _continueArtKeys.value = null
            prefetchedKeys.clear()
            resolvingKeys.clear()
            lastFocus = ForYouFocusTarget.Hero
        }
        if (firstLoad || scopeChanged) {
            _newMovies.value = ForYouRowState(loading = true)
            _newSeries.value = ForYouRowState(loading = true)
        }
        loadJob = viewModelScope.launch {
            val moviesTask = async { loadMoviesRow(pid) }
            val seriesTask = async { loadSeriesRow(pid) }
            val allPrefetch = awaitAll(moviesTask, seriesTask).flatten()
            scheduleBackgroundPrefetch(allPrefetch)
        }
    }

    private suspend fun loadMoviesRow(profileId: Long): List<ForYouResolveTarget> {
        val movies = runCatching { reader.loadNewMovies(profileId) }.getOrDefault(emptyList())
        watchMovieLocalRatings(movies)
        val cached = runCatching { metadata.cachedMovieArtwork(movies) }.getOrDefault(emptyMap())
        if (cached.isNotEmpty()) {
            _cachedArtwork.update { it + cached.mapKeys { (id, _) -> movieMetaKey(id) } }
        }
        val posters = runCatching { metadata.cachedMoviePosters(movies) }.getOrDefault(emptyMap())
        if (posters.isNotEmpty()) {
            _cachedPosters.update { it + posters.mapKeys { (id, _) -> movieMetaKey(id) } }
        }
        _newMovies.value = ForYouRowState(movies, loading = false)
        return movies.take(PREFETCH_PER_ROW).map { ForYouResolveTarget.Movie(it) }
    }

    private suspend fun loadSeriesRow(profileId: Long): List<ForYouResolveTarget> {
        val series = runCatching { reader.loadNewSeries(profileId) }.getOrDefault(emptyList())
        watchSeriesLocalRatings(series)
        val cached = runCatching { metadata.cachedSeriesArtwork(series) }.getOrDefault(emptyMap())
        if (cached.isNotEmpty()) {
            _cachedArtwork.update { it + cached.mapKeys { (id, _) -> seriesMetaKey(id) } }
        }
        val posters = runCatching { metadata.cachedSeriesPosters(series) }.getOrDefault(emptyMap())
        if (posters.isNotEmpty()) {
            _cachedPosters.update { it + posters.mapKeys { (id, _) -> seriesMetaKey(id) } }
        }
        _newSeries.value = ForYouRowState(series, loading = false)
        return series.take(PREFETCH_PER_ROW).map { ForYouResolveTarget.Series(it) }
    }

    private fun scheduleBackgroundPrefetch(targets: List<ForYouResolveTarget>) {
        if (targets.isEmpty()) return
        prefetchJob = viewModelScope.launch(Dispatchers.IO) {
            if (!settings.metadataConfig().enabled) return@launch
            for (target in targets.distinctBy { it.metaKey }) {
                if (!needsFullPanelMetadata(_panelMeta.value, target.metaKey)) continue
                if (!prefetchedKeys.add(target.metaKey)) continue
                resolveTarget(target)
            }
        }
    }

    /** Cache-only lookup for Continue watching cards (zero network). */
    fun loadContinueCachedArtwork(items: List<LauncherContinuationItem>) {
        lastContinueItems = items
        continueArtJob?.cancel()
        val keys = items.map { it.stableKey }
        if (items.isEmpty()) {
            _continueArtKeys.value = emptyList()
            return
        }
        val scope = lastScope
        continueArtJob = viewModelScope.launch(Dispatchers.IO) {
            val updates: Map<String, CachedArtwork> = try {
                val movieIds = items.filter { it.kind == LauncherContinuationKind.MOVIE }.map { it.sourceItemId }.distinct()
                val episodeIds = items.filter { it.kind == LauncherContinuationKind.EPISODE }.map { it.targetItemId }.distinct()
                val movies = if (movieIds.isEmpty()) emptyList() else movieDao.getByIds(movieIds)
                val episodes = episodeIds.mapNotNull { seriesDao.getEpisodeById(it) }
                val seriesIds = episodes.map { it.seriesId }.distinct()
                val seriesList = if (seriesIds.isEmpty()) emptyList() else seriesDao.getSeriesByIds(seriesIds)
                val movieArt = if (movies.isEmpty()) emptyMap() else metadata.cachedMovieArtwork(movies)
                val seriesArt = if (seriesList.isEmpty()) emptyMap() else metadata.cachedSeriesArtwork(seriesList)
                val epToSeries = episodes.associate { it.id to it.seriesId }
                buildMap {
                    for (item in items) {
                        val art = when (item.kind) {
                            LauncherContinuationKind.MOVIE -> movieArt[item.sourceItemId]
                            LauncherContinuationKind.EPISODE -> epToSeries[item.targetItemId]?.let { seriesArt[it] }
                            LauncherContinuationKind.LIVE -> null
                        }
                        if (art != null) put(continueMetaKey(item.stableKey), art)
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                emptyMap()
            }
            if (lastScope != scope) return@launch
            if (updates.isNotEmpty()) _cachedArtwork.update { it + updates }
            _continueArtKeys.value = keys
        }
    }

    /** Resolves the first hero slide's metadata without cancelling a focused card's rating observer. */
    fun resolveHeroSlide(target: ForYouResolveTarget) {
        launchResolveTarget(target)
    }

    /** Called after focus rests ~300 ms on a card. */
    fun onCardRested(target: ForYouResolveTarget) {
        watchFocusedLocalRating(target)
        launchResolveTarget(target)
    }

    private fun launchResolveTarget(target: ForYouResolveTarget) {
        val key = target.metaKey
        if (!needsFullPanelMetadata(_panelMeta.value, key) || !resolvingKeys.add(key)) return
        val scope = lastScope
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { resolveTarget(target) }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                if (lastScope == scope && needsFullPanelMetadata(_panelMeta.value, key)) {
                    publishResolvedPanel(key, PanelMetadata())
                }
            } finally {
                resolvingKeys.remove(key)
            }
        }
    }

    private fun watchFocusedLocalRating(target: ForYouResolveTarget) {
        focusedRatingJob?.cancel()
        focusedRatingJob = viewModelScope.launch(Dispatchers.IO) {
            val identity = localRatingIdentity(target) ?: return@launch
            metadata.localImdbRatingsFlow(
                identity.sourceId,
                identity.contentType,
                listOf(identity.streamId),
                mapOf(identity.localKey to identity.streamId),
            ).collect { ratings ->
                _panelMeta.update { current ->
                    current + (target.metaKey to current[target.metaKey].withLocalImdbRating(ratings[identity.streamId]))
                }
            }
        }
    }

    private suspend fun localRatingIdentity(target: ForYouResolveTarget): LocalRatingIdentity? = when (target) {
        is ForYouResolveTarget.Movie -> target.movie.localRatingIdentity(MediaType.MOVIE.name)
        is ForYouResolveTarget.Series -> target.series.localRatingIdentity(MediaType.SERIES.name)
        is ForYouResolveTarget.Trending -> when (val item = target.item) {
            is TrendingHomeItem.Movie -> item.movie.localRatingIdentity(MediaType.MOVIE.name)
            is TrendingHomeItem.Series -> item.series.localRatingIdentity(MediaType.SERIES.name)
        }
        is ForYouResolveTarget.Continue -> when (target.item.kind) {
            LauncherContinuationKind.MOVIE -> movieDao.getById(target.item.sourceItemId)?.localRatingIdentity(MediaType.MOVIE.name)
            LauncherContinuationKind.EPISODE -> seriesDao.getEpisodeById(target.item.targetItemId)
                ?.let { seriesDao.getSeriesById(it.seriesId) }
                ?.localRatingIdentity(MediaType.SERIES.name)
            LauncherContinuationKind.LIVE -> null
        }
    }

    private fun MovieEntity.localRatingIdentity(contentType: String): LocalRatingIdentity {
        val localKey = MetadataRepository.movieLocalKey(this)
        return LocalRatingIdentity(sourceId, contentType, remoteId?.takeIf(String::isNotBlank) ?: localKey, localKey)
    }

    private fun SeriesEntity.localRatingIdentity(contentType: String): LocalRatingIdentity {
        val localKey = MetadataRepository.seriesLocalKey(this)
        return LocalRatingIdentity(sourceId, contentType, remoteId?.takeIf(String::isNotBlank) ?: localKey, localKey)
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
        val initialLocalRating = when (item) {
            is TrendingHomeItem.Movie -> localImdbRating(item.movie)
            is TrendingHomeItem.Series -> localImdbRating(item.series)
        }
        val (cache, durationSecs) = when (item) {
            is TrendingHomeItem.Movie -> runCatching {
                metadata.resolveKnownMovie(item.movie, item.snapshot.tmdbId)
            }.getOrNull() to item.movie.durationSecs
            is TrendingHomeItem.Series -> runCatching {
                metadata.resolveKnownSeries(item.series, item.snapshot.tmdbId)
            }.getOrNull() to null
        }
        val localRating = when (item) {
            is TrendingHomeItem.Movie -> localImdbRating(item.movie)
            is TrendingHomeItem.Series -> localImdbRating(item.series)
        } ?: initialLocalRating
        val providerRating = when (item) {
            is TrendingHomeItem.Movie -> item.movie.rating
            is TrendingHomeItem.Series -> item.series.rating
        }
        if (cache != null) {
            publishCache(key, cache, durationSecs, providerRating, localRating)
        } else {
            val mode = settings.metadataConfig().mode
            publishResolvedPanel(
                key,
                PanelMetadata(
                    rating = positiveRatingOrNull(item.snapshot.rating),
                    providerRating = positiveRatingOrNull(providerRating),
                    localImdbRating = localRating,
                    mode = mode,
                ),
            )
        }
    }

    private suspend fun resolveMovieTarget(key: String, movie: MovieEntity) {
        val initialLocalRating = localImdbRating(movie)
        val cache = runCatching { metadata.resolveMovie(movie) }.getOrNull()
        val localRating = localImdbRating(movie) ?: initialLocalRating
        val mode = settings.metadataConfig().mode
        if (cache != null) publishCache(key, cache, movie.durationSecs, movie.rating, localRating)
        else publishResolvedPanel(
            key,
            PanelMetadata(
                providerRating = positiveRatingOrNull(movie.rating),
                localImdbRating = localRating,
                mode = mode,
                ratingSource = RatingSource.PROVIDER,
            ),
        )
    }

    private suspend fun resolveSeriesTarget(key: String, series: SeriesEntity) {
        val initialLocalRating = localImdbRating(series)
        val cache = runCatching { metadata.resolveSeries(series) }.getOrNull()
        val localRating = localImdbRating(series) ?: initialLocalRating
        val mode = settings.metadataConfig().mode
        if (cache != null) publishCache(key, cache, durationSecs = null, providerRating = series.rating, localRating = localRating)
        else publishResolvedPanel(
            key,
            PanelMetadata(
                providerRating = positiveRatingOrNull(series.rating),
                localImdbRating = localRating,
                mode = mode,
                ratingSource = RatingSource.PROVIDER,
            ),
        )
    }

    private suspend fun resolveContinueTarget(key: String, item: LauncherContinuationItem) {
        when (item.kind) {
            LauncherContinuationKind.MOVIE -> resolveContinueMovie(key, item.sourceItemId)
            LauncherContinuationKind.EPISODE -> resolveContinueEpisode(key, item.targetItemId)
            LauncherContinuationKind.LIVE -> Unit
        }
    }

    private suspend fun resolveContinueMovie(key: String, movieId: Long) {
        val movie = movieDao.getById(movieId) ?: return
        val initialLocalRating = localImdbRating(movie)
        val cache = runCatching { metadata.resolveMovie(movie) }.getOrNull()
        val localRating = localImdbRating(movie) ?: initialLocalRating
        val mode = settings.metadataConfig().mode
        if (cache != null) {
            publishCache(
                key, cache, movie.durationSecs, movie.rating, localRating, providerPlot = movie.plot,
                stored = movie.effectiveRatingX10 to movie.ratingSource, watched = WatchedTitle.Movie(movie),
            )
        } else {
            publishResolvedPanel(
                key,
                PanelMetadata(
                    backdropUrl = movie.backdropUrl,
                    heroBackdropUrl = movie.backdropUrl,
                    overview = movie.plot,
                    year = movie.year ?: movie.parsedYear,
                    providerRating = positiveRatingOrNull(movie.rating),
                    localImdbRating = localRating,
                    ratingSource = RatingSource.PROVIDER,
                    mode = mode,
                    storedRatingX10 = movie.effectiveRatingX10,
                    storedRatingSource = movie.ratingSource,
                    durationSecs = movie.durationSecs,
                    watched = WatchedTitle.Movie(movie),
                ),
            )
        }
    }

    private suspend fun resolveContinueEpisode(key: String, episodeId: Long) {
        val episode = seriesDao.getEpisodeById(episodeId) ?: return
        val series = seriesDao.getSeriesById(episode.seriesId) ?: return
        val initialLocalRating = localImdbRating(series)
        val showCache = runCatching { metadata.resolveSeries(series) }.getOrNull()
        val localRating = localImdbRating(series) ?: initialLocalRating
        val episodeCache = if (showCache?.overview.isNullOrBlank()) {
            runCatching { metadata.resolveEpisode(series, episode) }.getOrNull()
        } else null
        val backdropPath = showCache?.backdropPath ?: episodeCache?.backdropPath ?: episodeCache?.posterPath
        val tmdbRating = positiveRatingOrNull(showCache?.rating)
        val providerRating = positiveRatingOrNull(series.rating)
        val config = settings.metadataConfig()
        val panel = PanelMetadata(
            title = showCache?.title?.takeIf { it.isNotBlank() },
            backdropUrl = MetadataImages.backdrop(backdropPath) ?: series.backdropUrl,
            heroBackdropUrl = MetadataImages.backdrop(backdropPath, size = "w1280") ?: series.backdropUrl,
            logoUrl = MetadataImages.logo(showCache?.logoPath),
            overview = pickOverview(
                listOf(showCache?.overview, episodeCache?.overview).let { tmdb ->
                    val provider = listOf(episode.plot, series.plot)
                    if (config.mode.tmdbWins) tmdb + provider else provider + tmdb
                },
                config.resolvedLanguage,
            ),
            year = showCache?.year ?: series.year ?: series.parsedYear,
            rating = tmdbRating,
            providerRating = providerRating,
            localImdbRating = localRating,
            ratingSource = if (tmdbRating != null) RatingSource.TMDB else RatingSource.PROVIDER,
            mode = config.mode,
            storedRatingX10 = series.effectiveRatingX10,
            storedRatingSource = series.ratingSource,
            durationSecs = episode.durationSecs,
            genres = parseGenres(showCache?.genresJson),
            trailerKey = showCache?.trailerKey,
            watched = WatchedTitle.Episode(series, episode),
        )
        publishResolvedPanel(key, panel)
        if (panel.backdropUrl != null || panel.logoUrl != null) {
            _cachedArtwork.update {
                it + (key to CachedArtwork(panel.backdropUrl, panel.heroBackdropUrl, panel.logoUrl))
            }
        }
    }

    private suspend fun localImdbRating(movie: MovieEntity): Double? {
        val localKey = MetadataRepository.movieLocalKey(movie)
        val streamId = movie.remoteId?.takeIf(String::isNotBlank) ?: localKey
        return localImdbRating(movie.sourceId, MediaType.MOVIE.name, streamId, localKey)
    }

    private suspend fun localImdbRating(series: SeriesEntity): Double? {
        val localKey = MetadataRepository.seriesLocalKey(series)
        val streamId = series.remoteId?.takeIf(String::isNotBlank) ?: localKey
        return localImdbRating(series.sourceId, MediaType.SERIES.name, streamId, localKey)
    }

    private suspend fun localImdbRating(sourceId: Long, contentType: String, streamId: String, localKey: String): Double? {
        return metadata.localImdbRatings(sourceId, contentType, listOf(streamId), mapOf(localKey to streamId))[streamId]
    }

    private fun watchMovieLocalRatings(movies: List<MovieEntity>) {
        movieRatingsJob?.cancel()
        val grouped = movies.groupBy { it.sourceId }.map { (sourceId, items) ->
            val ids = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it)) to it.id
            }
            val aliases = items.associate {
                MetadataRepository.movieLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.movieLocalKey(it))
            }
            ids to metadata.localImdbRatingsFlow(sourceId, MediaType.MOVIE.name, ids.keys.toList(), aliases)
        }
        if (grouped.isEmpty()) return
        movieRatingsJob = viewModelScope.launch(Dispatchers.IO) {
            combine(grouped.map { it.second }) { results ->
                grouped.mapIndexed { index, (ids, _) -> ids to results[index] }
            }.collect { sourceRatings ->
                _panelMeta.update { current ->
                    current.toMutableMap().apply {
                        sourceRatings.forEach { (ids, ratings) ->
                            ids.forEach { (streamId, movieId) ->
                                val key = movieMetaKey(movieId)
                                put(key, get(key).withLocalImdbRating(ratings[streamId]))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun watchSeriesLocalRatings(series: List<SeriesEntity>) {
        seriesRatingsJob?.cancel()
        val grouped = series.groupBy { it.sourceId }.map { (sourceId, items) ->
            val ids = items.associate {
                (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it)) to it.id
            }
            val aliases = items.associate {
                MetadataRepository.seriesLocalKey(it) to
                    (it.remoteId?.takeIf(String::isNotBlank) ?: MetadataRepository.seriesLocalKey(it))
            }
            ids to metadata.localImdbRatingsFlow(sourceId, MediaType.SERIES.name, ids.keys.toList(), aliases)
        }
        if (grouped.isEmpty()) return
        seriesRatingsJob = viewModelScope.launch(Dispatchers.IO) {
            combine(grouped.map { it.second }) { results ->
                grouped.mapIndexed { index, (ids, _) -> ids to results[index] }
            }.collect { sourceRatings ->
                _panelMeta.update { current ->
                    current.toMutableMap().apply {
                        sourceRatings.forEach { (ids, ratings) ->
                            ids.forEach { (streamId, seriesId) ->
                                val key = seriesMetaKey(seriesId)
                                put(key, get(key).withLocalImdbRating(ratings[streamId]))
                            }
                        }
                    }
                }
            }
        }
    }

    private fun publishResolvedPanel(key: String, panel: PanelMetadata) {
        _panelMeta.update { current ->
            current + (key to mergeResolvedPanelMetadata(current[key], panel))
        }
    }

    private suspend fun publishCache(
        key: String,
        cache: MetadataCacheEntity,
        durationSecs: Int?,
        providerRating: Double?,
        localRating: Double? = null,
        /** The provider's text, when the panel is the only place that shows the title (Continue watching). */
        providerPlot: String? = null,
        /** The stored rating and its source, for the same case. */
        stored: Pair<Int?, String>? = null,
        watched: WatchedTitle? = null,
    ) {
        val config = settings.metadataConfig()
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
            overview = pickOverview(providerPlot, cache.overview, config.resolvedLanguage, config.mode.tmdbWins),
            year = cache.year,
            rating = positiveRatingOrNull(cache.rating),
            providerRating = positiveRatingOrNull(providerRating),
            localImdbRating = localRating,
            ratingSource = RatingSource.TMDB,
            mode = config.mode,
            storedRatingX10 = stored?.first,
            storedRatingSource = stored?.second ?: tv.own.owntv.core.metadata.EffectiveRatingSource.NONE.name,
            durationSecs = durationSecs,
            genres = parseGenres(cache.genresJson),
            certification = cache.certification?.takeIf { it.isNotBlank() },
            trailerKey = cache.trailerKey,
            watched = watched,
        )
        publishResolvedPanel(key, panel)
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
