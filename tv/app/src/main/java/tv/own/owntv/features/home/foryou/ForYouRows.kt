package tv.own.owntv.features.home.foryou

import androidx.compose.runtime.Immutable
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.MAX_NEW_ROW_ITEMS
import tv.own.owntv.core.home.NewArabicItem
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.model.HomeConfig
import tv.own.owntv.core.model.HomeRow

/** Card presentation used by each row on "For you". */
enum class ForYouRowCardType {
    LANDSCAPE,
    PORTRAIT_POSTER,
    CHANNEL,
}

/** Rows shown on the "For you" page, in fixed guide order. */
enum class ForYouRowId {
    CONTINUE,
    NEW_MOVIES,
    NEW_SERIES,
    NEW_ARABIC,
    FAVORITE_CHANNELS,
}

fun ForYouRowId.cardType(): ForYouRowCardType = when (this) {
    ForYouRowId.CONTINUE -> ForYouRowCardType.LANDSCAPE
    ForYouRowId.NEW_MOVIES,
    ForYouRowId.NEW_SERIES,
    ForYouRowId.NEW_ARABIC,
    -> ForYouRowCardType.PORTRAIT_POSTER
    ForYouRowId.FAVORITE_CHANNELS -> ForYouRowCardType.CHANNEL
}

/**
 * Chooses the portrait poster URL for a Home "New" card in priority order:
 * 1. Cached or resolved TMDB poster
 * 2. Provider poster URL
 * 3. Null (card renders title fallback inside)
 */
fun choosePortraitPosterUrl(
    tmdbPosterUrl: String?,
    providerPosterUrl: String?,
): String? =
    tmdbPosterUrl?.trim()?.takeIf { it.isNotEmpty() }
        ?: providerPosterUrl?.trim()?.takeIf { it.isNotEmpty() }

/** A slide in the "For you" hero carousel. */
@Immutable
sealed interface HeroSlide {
    val stableKey: String

    data class Trending(val item: TrendingHomeItem) : HeroSlide {
        override val stableKey: String = "trending:${item.stableKey}"
    }

    data class FallbackMovie(val movie: MovieEntity) : HeroSlide {
        override val stableKey: String = "movie:${movie.id}"
    }
}

fun movieMetaKey(movieId: Long): String = "movie:$movieId"
fun seriesMetaKey(seriesId: Long): String = "series:$seriesId"
fun continueMetaKey(stableKey: String): String = "cont:$stableKey"

/** Whether [HomeConfig] keeps Now Trending enabled for the hero carousel. */
fun heroTrendingEnabled(config: HomeConfig): Boolean = HomeRow.TRENDING !in config.hidden

/**
 * Generic Continue-merge helper respecting per-profile [HomeConfig] visibility, newest engagement
 * first, capped at [MAX_NEW_ROW_ITEMS].
 */
fun <T> mergeContinueEntries(
    config: HomeConfig,
    movies: List<T>,
    series: List<T>,
    engagedAt: (T) -> Long,
): List<T> = buildList {
    if (HomeRow.CONTINUE_MOVIES !in config.hidden) addAll(movies)
    if (HomeRow.CONTINUE_SERIES !in config.hidden) addAll(series)
}.sortedByDescending(engagedAt)
    .take(MAX_NEW_ROW_ITEMS)

fun mergeContinueItems(
    config: HomeConfig,
    movies: List<LauncherContinuationItem>,
    series: List<LauncherContinuationItem>,
): List<LauncherContinuationItem> = mergeContinueEntries(config, movies, series) { it.lastEngagementAt }

/**
 * Visible rows on "For you" in fixed guide order. Empty rows are omitted;
 * [ForYouRowId.FAVORITE_CHANNELS] also honours [HomeRow.FAVORITE_CHANNELS].
 */
fun visibleForYouRows(
    config: HomeConfig,
    hasContinue: Boolean,
    hasNewMovies: Boolean,
    hasNewSeries: Boolean,
    hasNewArabic: Boolean,
    hasFavoriteChannels: Boolean,
): List<ForYouRowId> = buildList {
    if (hasContinue) add(ForYouRowId.CONTINUE)
    if (hasNewMovies) add(ForYouRowId.NEW_MOVIES)
    if (hasNewSeries) add(ForYouRowId.NEW_SERIES)
    if (hasNewArabic) add(ForYouRowId.NEW_ARABIC)
    if (HomeRow.FAVORITE_CHANNELS !in config.hidden && hasFavoriteChannels) {
        add(ForYouRowId.FAVORITE_CHANNELS)
    }
}

fun visibleForYouRows(
    config: HomeConfig,
    continueItems: List<LauncherContinuationItem>,
    newMovies: List<MovieEntity>,
    newSeries: List<SeriesEntity>,
    newArabic: List<NewArabicItem>,
    favoriteChannels: List<ChannelEntity>,
): List<ForYouRowId> = visibleForYouRows(
    config = config,
    hasContinue = continueItems.isNotEmpty(),
    hasNewMovies = newMovies.isNotEmpty(),
    hasNewSeries = newSeries.isNotEmpty(),
    hasNewArabic = newArabic.isNotEmpty(),
    hasFavoriteChannels = favoriteChannels.isNotEmpty(),
)

/**
 * Selects up to [maxSlides] slides for the hero carousel: trending when enabled and non-empty,
 * otherwise the newest movies that have a wide backdrop (TMDB cached or provider).
 */
fun buildHeroSlides(
    trending: List<TrendingHomeItem>,
    trendingEnabled: Boolean,
    newMovies: List<MovieEntity>,
    cachedArtwork: Map<String, CachedArtwork>,
    maxSlides: Int = 7,
): List<HeroSlide> {
    if (trendingEnabled && trending.isNotEmpty()) {
        return trending.take(maxSlides).map { HeroSlide.Trending(it) }
    }
    return newMovies
        .filter { movie ->
            val cached = cachedArtwork[movieMetaKey(movie.id)]
            !cached?.heroBackdropUrl.isNullOrBlank() ||
                !cached?.backdropUrl.isNullOrBlank() ||
                !movie.backdropUrl.isNullOrBlank()
        }
        .take(maxSlides)
        .map { HeroSlide.FallbackMovie(it) }
}
