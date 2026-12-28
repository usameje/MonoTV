package tv.own.owntv.features.vod.mono

import tv.own.owntv.ui.shared.details.pickOverview
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.map
import org.koin.androidx.compose.koinViewModel
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.customize.CustomizeKeys
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.live.LiveKey
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.metadata.MetadataRepository
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.model.MediaType
import tv.own.owntv.core.settings.SettingsRepository.SortMode
import tv.own.owntv.features.details.shared.TmdbName
import tv.own.owntv.features.details.displayRating
import tv.own.owntv.features.movies.MovieViewModel
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.RatingFilterOption
import tv.own.owntv.ui.shared.details.resolveDetailsTitle

/** The Movies tab of `MonoShell`: [MonoBrowseScreen] over [MovieViewModel]. */
@Composable
internal fun MonoMoviesBrowseScreen(
    monoBrowse: MonoBrowseHost,
    restoreFocus: Boolean = false,
    onRestored: () -> Unit = {},
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val vm: MovieViewModel = koinViewModel()
    val hubVm: MonoVodHubViewModel = koinViewModel()
    ContinueFeedFromHome(hubVm, monoBrowse.activeProfileId, monoBrowse.activePlaylistId)
    val model = remember(vm, hubVm) { MovieBrowseModel(vm, hubVm) }
    MonoBrowseScreen(model, monoBrowse, restoreFocus, onRestored, onEntryHook, modifier)
}

/**
 * Hands For you's Continue watching (the activity's `HomeViewModel`, read from core's `HomeFeedReader`)
 * to the hub: the same resume points and filters, refreshed with it, but up to 20 of each type
 * where For you keeps 10 mixed. The trending titles of the heroes come the same way.
 */
@Composable
internal fun ContinueFeedFromHome(
    hubVm: MonoVodHubViewModel,
    activeProfileId: Long?,
    activePlaylistId: Long,
) {
    val homeVm: tv.own.owntv.features.home.HomeViewModel = koinViewModel()
    val home by homeVm.uiState.collectAsStateWithLifecycle()
    val scope = HubScope.of(activeProfileId, activePlaylistId)
    val loadedPlaylist = home.loadedPlaylistId?.let(HubScope::normalizePlaylist)
    val feedReady = !home.isLoading &&
        home.loadedProfileId == activeProfileId &&
        (loadedPlaylist == null || loadedPlaylist == scope.playlistId)
    androidx.compose.runtime.LaunchedEffect(scope) {
        hubVm.setExpectedHomeScope(scope)
    }
    androidx.compose.runtime.LaunchedEffect(
        feedReady,
        scope,
        home.hubContinueMovies,
        home.hubContinueSeries,
        home.hubTrendingMovies,
        home.hubTrendingSeries,
    ) {
        if (feedReady) {
            hubVm.setHomeFeed(
                scope = scope,
                continueMovies = home.hubContinueMovies,
                continueSeries = home.hubContinueSeries,
                trendingMovies = home.hubTrendingMovies,
                trendingSeries = home.hubTrendingSeries,
            )
        }
    }
}

internal class MovieBrowseModel(
    private val vm: MovieViewModel,
    private val hub: MonoVodHubViewModel,
) : MonoVodModel<MovieEntity> {
    override val series = false
    override val mediaType = MediaType.MOVIE
    override val allLabelRes = R.string.content_category_all_movies
    override val moveTitleRes = R.string.content_reorder_movie
    override val nav = hub.movies

    override val pager = vm.movies
    override val railItems = vm.railItems
    override val selectedKey = vm.selectedKey
    override val count = vm.count
    override val searchQuery = vm.searchQuery
    override val sortMode = vm.sortMode
    override val ratingFilter = vm.ratingFilter
    override val metadataMode = vm.metadataMode
    override val cachedPosters = vm.cachedPosters
    override val selected = vm.selectedMovie

    override val slides = hub.movieSlides
    override val topRated = hub.movieTopRated
    override val recent = hub.movieRecent
    override val tmdbRows = hub.movieTmdbRows
    override val continueItems = hub.movieContinue
    override val favorites = hub.movieFavorites
    override val continueCards = hub.movieContinueCards
    override val allCount = hub.movieAllCount
    override val categoryCounts = hub.movieCategoryCounts
    override val artwork = hub.movieArtwork
    override val readyScope = hub.movieReadyScope
    override val gateMemory = hub.gateMemory
    override val trailerKeys = hub.movieTrailerKeys
    override val marks = hub.movieMarks

    override val moveState = vm.moveState.map { state -> state?.let { s -> MonoItemMove(s.items.map { it.name }, s.activeIndex) } }
    override val categoryMoveState = vm.categoryMoveState
    override val moveTargets = vm.moveTargets

    override fun id(item: MovieEntity) = item.id
    override fun name(item: MovieEntity) = item.name
    override fun title(item: MovieEntity) = item.cardTitle()
    override fun providerPoster(item: MovieEntity) = item.posterUrl
    override fun year(item: MovieEntity) = item.year
    override fun rating(item: MovieEntity) = monoCardRating(item.effectiveRatingX10, item.ratingSource, item.rating)

    override fun select(key: LiveKey) = vm.select(key)
    override fun focused(item: MovieEntity) = vm.onMovieFocused(item)
    override fun open(item: MovieEntity) { vm.openMovie(item) }
    override fun setSort(mode: SortMode) = vm.setSort(mode)
    override fun showSort(temporary: SortMode?) = vm.showSort(temporary)
    override fun setSessionRatingFilter(option: RatingFilterOption?) = vm.setSessionRatingFilter(option)
    override fun refreshFavorites() = hub.refreshFavorites()
    override fun setSearchQuery(query: String) = vm.setSearchQuery(query)
    override fun postersWanted(items: List<MovieEntity>) = vm.onPostersWanted(items)
    override val facts = hub.movieFacts.facts
    override val factsSettled = hub.movieFacts.settled
    override val imdbRatings = hub.movieImdbRatings
    override fun requestFacts(item: MovieEntity) = hub.movieFacts.request(item)
    override fun focusFacts(item: MovieEntity) = hub.movieFacts.requestFocused(item)
    override val seasonCounts = kotlinx.coroutines.flow.MutableStateFlow(emptyMap<Long, Int>())
    override fun requestSeasonCounts(ids: List<Long>) = Unit
    override fun providerBackdrop(item: MovieEntity) = item.backdropUrl
    override suspend fun noteTrailer(item: MovieEntity) =
        hub.noteMovieTrailer(item.id, hub.movieDetailCache(item)?.trailerKey ?: hub.movieFacts.facts.value[item.id]?.trailerKey)

    override fun createCustomCategory(name: String) = vm.createCustomCategory(name)
    override fun moveToCategory(item: MovieEntity, originKey: String, targetId: String, keepInOrigin: Boolean) =
        vm.moveToCategory(CustomizeKeys.movie(item), item.id, originKey, targetId, keepInOrigin)
    override suspend fun tmdbName(item: MovieEntity) =
        vm.movieTmdbNamePrefill(item).let { TmdbName(it.title, it.year, it.hasOverride) }
    override fun setTmdbName(item: MovieEntity, title: String, year: Int?) = vm.setMovieTmdbName(item, title, year)
    override fun clearTmdbName(item: MovieEntity) = vm.clearMovieTmdbName(item)
    override fun moveItem(from: Int, to: Int) = vm.move(from, to)
    override fun commitMove() = vm.commitMove()
    override fun cancelMove() = vm.cancelMove()

    override suspend fun categoryRestorePlan(key: LiveKey) = vm.categoryRestorePlan(key)
    override fun hideCategory(key: LiveKey) = vm.hideCategory(key)
    override fun setCategoryFavourite(key: LiveKey, favourite: Boolean) = vm.setCategoryFavourite(key, favourite)
    override fun enterCategoryMoveMode(key: LiveKey) = vm.enterCategoryMoveMode(key)
    override fun restoreCategory(key: LiveKey) = vm.restoreCategory(key)
    override fun moveCategory(from: Int, to: Int) = vm.moveCategory(from, to)
    override fun commitCategoryMove() = vm.commitCategoryMove()
    override fun cancelCategoryMove() = vm.cancelCategoryMove()

    @Composable
    override fun heroInfo(item: MovieEntity, posterUrl: String?, texts: MonoHeaderTexts): MonoVodHeroInfo {
        val meta by vm.selectedMovieMeta.collectAsStateWithLifecycle()
        val facts by hub.movieFacts.facts.collectAsStateWithLifecycle()
        return buildMovieHeroInfo(item, meta?.takeIf { it.movieId == item.id }, facts[item.id], posterUrl, texts.mode, texts.localImdbRating, texts.language)
    }

    @Composable
    override fun hubContent(item: MovieEntity, art: CachedArtwork?, facts: MetadataCacheEntity?, texts: MonoHeaderTexts) =
        movieHubHeroContent(
            item, art, facts, texts.mode, texts.localImdbRating, texts.language, movieLength(item, facts), stringResource(R.string.details_list_separator),
            qualityRank = rememberMovieQualityRank(item),
        )

    @Composable
    override fun OptionsMenu(item: MovieEntity, callbacks: MonoMenuCallbacks) =
        MonoMovieOptionsHost(vm, item, callbacks)
}

@Composable
internal fun buildMovieHeroInfo(
    movie: MovieEntity,
    meta: MovieViewModel.MovieMeta?,
    facts: MetadataCacheEntity?,
    posterUrl: String?,
    metadataMode: tv.own.owntv.core.metadata.MetadataMode,
    localImdbRating: Double?,
    language: String,
): MonoVodHeroInfo {
    val cache = facts ?: meta?.cache
    val tmdbWins = metadataMode == tv.own.owntv.core.metadata.MetadataMode.TMDB_ONLY
    val title = movie.ownName ?: tv.own.owntv.ui.shared.details.resolveDetailsTitle(
        tmdbTitle = cache?.title,
        cleanedProviderTitle = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name),
        rawName = movie.name,
        tmdbWins = tmdbWins,
    )
    val (rating, ratingSource) = movie.displayRating(meta?.localImdbRating ?: localImdbRating, cache?.rating, metadataMode)
    val year = (if (tmdbWins) cache?.year ?: movie.year else movie.year ?: cache?.year)?.toString()
    val duration = movieLength(movie, cache)
    val genres = remember(cache?.genresJson) { parseJsonArray(cache?.genresJson) }
    val providerPlot = movie.plot?.takeIf { it.isNotBlank() }
    return MonoVodHeroInfo(
        id = movie.id,
        title = title,
        backdropUrl = MetadataImages.backdrop(cache?.backdropPath, size = "w1280")
            ?: movie.backdropUrl?.takeIf { it.isNotBlank() },
        posterFallbackUrl = monoCardImages(posterUrl, MetadataImages.poster(cache?.posterPath)).first,
        // The logo is the title drawn: not over a name the user gave.
        logoUrl = if (movie.ownName == null) MetadataImages.logo(cache?.logoPath) else null,
        year = null,
        rating = rating?.takeIf { it > 0.0 && it <= 10.0 },
        ratingSource = ratingSource,
        details = monoHeroFacts(genres, duration, year, stringResource(R.string.details_list_separator)),
        ageRating = cache?.certification,
        overview = pickOverview(providerPlot, cache?.overview?.takeIf { metadataMode.enrich }, language, tmdbWins),
        badges = monoHeroBadges(movie.name, cache?.certification, rememberMovieQualityRank(movie), movie.advertisedCapabilities, movie.subtitleLang),
        genresIndex = monoHeroGenresIndex(genres),
    )
}

/** The provider's length, else TMDB's. */
@Composable
private fun movieLength(movie: MovieEntity, facts: MetadataCacheEntity?): String? =
    (movie.durationSecs?.takeIf { it > 0 } ?: facts?.runtimeMin?.let { it * 60 })?.let { vodRuntime(it) }

/**
 * Level 1 `HeroContent` for a movie: TMDB artwork and facts over the provider's own data.
 * [lengthLabel] is precomputed by the composable caller (string resources are not callable here).
 */
internal fun movieHubHeroContent(
    movie: MovieEntity,
    art: CachedArtwork?,
    facts: MetadataCacheEntity?,
    mode: MetadataMode,
    localImdbRating: Double?,
    language: String,
    lengthLabel: String?,
    listSeparator: String,
    /** The badge's rank: the stored real size over the title's ([rememberMovieQualityRank]). */
    qualityRank: Int = movie.qualityRank,
): HeroContent {
    val (rating, ratingSource) = movie.displayRating(localImdbRating, facts?.rating, mode)
    val tmdbWins = mode == MetadataMode.TMDB_ONLY
    val plot = movie.plot?.takeIf { it.isNotBlank() }
    val year = if (tmdbWins) facts?.year ?: movie.year else movie.year ?: facts?.year
    return HeroContent(
        title = movie.cardTitle(),
        backdrop = art?.heroBackdropUrl ?: art?.backdropUrl ?: movie.backdropUrl?.takeIf { it.isNotBlank() },
        description = pickOverview(plot, facts?.overview?.takeIf { mode.enrich }, language, tmdbWins),
        rating = rating,
        ratingSource = ratingSource,
        details = monoHeroFacts(parseJsonArray(facts?.genresJson), lengthLabel, year?.toString(), listSeparator),
        ageRating = facts?.certification,
        logo = art?.logoUrl.takeIf { movie.ownName == null },
        posterFallback = monoCardImages(movie.posterUrl, art?.posterUrl).first,
        badges = monoHeroBadges(movie.name, facts?.certification, qualityRank, movie.advertisedCapabilities, movie.subtitleLang),
        genresIndex = monoHeroGenresIndex(parseJsonArray(facts?.genresJson)),
        id = MetadataRepository.movieLocalKey(movie),
        holdRoom = true,
    )
}

internal fun parseJsonArray(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val arr = org.json.JSONArray(json)
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }.getOrDefault(emptyList())
}
