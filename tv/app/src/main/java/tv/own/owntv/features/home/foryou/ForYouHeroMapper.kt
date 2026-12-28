package tv.own.owntv.features.home.foryou

import tv.own.owntv.features.vod.mono.currentMetadataLanguage
import tv.own.owntv.ui.shared.details.pickOverview
import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.home.TrendingExtras
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.features.details.displayRating
import tv.own.owntv.features.details.titleRating
import tv.own.owntv.ui.format.vodRuntime
import tv.own.owntv.features.vod.mono.monoHeroBadges
import tv.own.owntv.features.vod.mono.rememberEpisodeQualityRank
import tv.own.owntv.features.vod.mono.rememberMovieQualityRank
import tv.own.owntv.features.vod.mono.titleFacts
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.components.TechBadge
import tv.own.owntv.ui.shared.details.resolveDetailsTitle
import tv.own.owntv.ui.shared.format.formatClock

internal fun forYouDisplayTitle(
    tmdbTitle: String?,
    canonicalTitle: String?,
    rawName: String,
): String = resolveDetailsTitle(
    tmdbTitle = tmdbTitle,
    cleanedProviderTitle = TitleNormalizer.cleanTitle(canonicalTitle, rawName),
    rawName = rawName,
    tmdbWins = true,
)

private val PanelMetadata?.metadataMode: MetadataMode get() = this?.mode ?: MetadataMode.TMDB_ONLY

internal fun firstNonBlankText(vararg values: String?): String? =
    values.firstOrNull { !it.isNullOrBlank() }

internal fun trendingOverviewCandidates(
    panelOverview: String?,
    extrasOverview: String?,
    snapshotOverview: String?,
    providerPlot: String?,
    tmdbWins: Boolean,
): List<String?> {
    val tmdb = listOf(panelOverview, extrasOverview, snapshotOverview)
    return if (tmdbWins) tmdb + providerPlot else listOf(providerPlot) + tmdb
}

/** The badges the Movies hub shows for [movie]: quality, HDR, audio, CC. The age rating has its own place. */
@Composable
private fun qualityBadges(movie: MovieEntity): List<TechBadge> =
    monoHeroBadges(movie.name, null, rememberMovieQualityRank(movie), movie.advertisedCapabilities, movie.subtitleLang)

/** The badges the Series hub shows for [series]; an episode being watched brings its own [rank]. */
private fun qualityBadges(series: SeriesEntity, rank: Int = series.qualityRank): List<TechBadge> =
    monoHeroBadges(series.name, null, rank, series.advertisedCapabilities, series.subtitleLang)

@Composable
internal fun slideHeroContent(
    slide: HeroSlide,
    trendingExtras: Map<String, TrendingExtras>,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
): HeroContent = when (slide) {
    is HeroSlide.Trending -> trendingHeroContent(
        slide.item, trendingExtras[slide.item.stableKey], cachedArtwork, panelMeta,
    )
    is HeroSlide.FallbackMovie -> movieHeroContent(slide.movie, cachedArtwork, panelMeta, heroSize = true)
}

@Composable
internal fun trendingHeroContent(
    item: TrendingHomeItem,
    extras: TrendingExtras?,
    cachedArtwork: Map<String, CachedArtwork> = emptyMap(),
    panelMeta: Map<String, PanelMetadata> = emptyMap(),
): HeroContent {
    val snap = item.snapshot
    val key = trendingMetaKey(item)
    val cached = cachedArtwork[key]
    val panel = panelMeta[key]
    val providerBackdrop = when (item) {
        is TrendingHomeItem.Movie -> item.movie.backdropUrl
        is TrendingHomeItem.Series -> item.series.backdropUrl
    }
    val providerPoster = when (item) {
        is TrendingHomeItem.Movie -> item.movie.posterUrl
        is TrendingHomeItem.Series -> item.series.posterUrl
    }
    val duration = if (item is TrendingHomeItem.Movie) {
        (panel?.durationSecs ?: item.movie.durationSecs)?.takeIf { it > 0 }?.let { vodRuntime(it) }
    } else null
    val providerPlot = when (item) {
        is TrendingHomeItem.Movie -> item.movie.plot
        is TrendingHomeItem.Series -> item.series.plot
    }
    val (canonical, rawName) = when (item) {
        is TrendingHomeItem.Movie -> item.movie.canonicalTitle to item.movie.name
        is TrendingHomeItem.Series -> item.series.canonicalTitle to item.series.name
    }
    val genres = panel?.genres?.takeIf { it.isNotEmpty() } ?: extras?.genres.orEmpty()
    val tmdbRating = panel?.rating ?: snap.rating
    val (rating, ratingSource) = when (item) {
        is TrendingHomeItem.Movie -> item.movie.displayRating(panel?.localImdbRating, tmdbRating, panel.metadataMode)
        is TrendingHomeItem.Series -> item.series.displayRating(panel?.localImdbRating, tmdbRating, panel.metadataMode)
    }
    val facts = titleFacts((panel?.year ?: snap.year)?.toString(), duration, genres, stringResource(R.string.details_list_separator))
    return HeroContent(
        title = forYouDisplayTitle(
            firstNonBlankText(panel?.title, extras?.title, snap.localizedTitle),
            canonical,
            rawName,
        ),
        backdrop = firstNonBlankText(panel?.heroBackdropUrl, panel?.backdropUrl, extras?.backdropUrl)
            ?: MetadataImages.backdrop(snap.backdropPath, size = "w1280")
            ?: cached?.heroBackdropUrl
            ?: cached?.backdropUrl
            ?: providerBackdrop,
        description = pickOverview(
            trendingOverviewCandidates(
                panel?.overview,
                extras?.overview,
                snap.overview,
                providerPlot,
                panel?.tmdbWins != false,
            ),
            currentMetadataLanguage(),
        ),
        rating = rating,
        ratingSource = ratingSource,
        details = facts.line,
        genresIndex = facts.genresIndex,
        logo = panel?.logoUrl ?: extras?.logoUrl ?: cached?.logoUrl,
        ageRating = panel?.certification ?: extras?.certification,
        badges = when (item) {
            is TrendingHomeItem.Movie -> qualityBadges(item.movie)
            is TrendingHomeItem.Series -> qualityBadges(item.series)
        },
        posterFallback = panel?.posterUrl?.takeIf { it.isNotBlank() }
            ?: MetadataImages.poster(snap.posterPath)
            ?: providerPoster?.takeIf { it.isNotBlank() },
    )
}

@Composable
internal fun movieHeroContent(
    movie: MovieEntity,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
    heroSize: Boolean = false,
): HeroContent {
    val key = movieMetaKey(movie.id)
    val cached = cachedArtwork[key]
    val panel = panelMeta[key]
    val backdrop = if (heroSize) {
        panel?.heroBackdropUrl ?: cached?.heroBackdropUrl ?: panel?.backdropUrl ?: cached?.backdropUrl ?: movie.backdropUrl
    } else {
        panel?.backdropUrl ?: cached?.backdropUrl ?: movie.backdropUrl
    }
    val year = panel?.year ?: effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
    val duration = (panel?.durationSecs ?: movie.durationSecs)?.takeIf { it > 0 }?.let { vodRuntime(it) }
    val (rating, ratingSource) = movie.displayRating(panel?.localImdbRating, panel?.rating, panel.metadataMode)
    val facts = titleFacts(year?.toString(), duration, panel?.genres.orEmpty(), stringResource(R.string.details_list_separator))
    return HeroContent(
        title = forYouDisplayTitle(panel?.title, movie.canonicalTitle, movie.name),
        backdrop = backdrop,
        description = pickOverview(movie.plot, panel?.overview, currentMetadataLanguage(), panel?.tmdbWins ?: true),
        rating = rating,
        ratingSource = ratingSource,
        details = facts.line,
        genresIndex = facts.genresIndex,
        logo = panel?.logoUrl ?: cached?.logoUrl,
        ageRating = panel?.certification,
        badges = qualityBadges(movie),
        posterFallback = panel?.posterUrl?.takeIf { it.isNotBlank() }
            ?: movie.posterUrl?.takeIf { it.isNotBlank() },
    )
}

@Composable
internal fun seriesHeroContent(
    series: SeriesEntity,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
): HeroContent {
    val key = seriesMetaKey(series.id)
    val cached = cachedArtwork[key]
    val panel = panelMeta[key]
    val year = panel?.year ?: effectiveReleaseYear(series.year, series.releaseDate, series.parsedYear)
    val (rating, ratingSource) = series.displayRating(panel?.localImdbRating, panel?.rating, panel.metadataMode)
    val facts = titleFacts(year?.toString(), null, panel?.genres.orEmpty(), stringResource(R.string.details_list_separator))
    return HeroContent(
        title = forYouDisplayTitle(panel?.title, series.canonicalTitle, series.name),
        backdrop = panel?.backdropUrl ?: cached?.backdropUrl ?: series.backdropUrl,
        description = pickOverview(series.plot, panel?.overview, currentMetadataLanguage(), panel?.tmdbWins ?: true),
        rating = rating,
        ratingSource = ratingSource,
        details = facts.line,
        genresIndex = facts.genresIndex,
        logo = panel?.logoUrl ?: cached?.logoUrl,
        ageRating = panel?.certification,
        badges = qualityBadges(series),
        posterFallback = panel?.posterUrl?.takeIf { it.isNotBlank() }
            ?: series.posterUrl?.takeIf { it.isNotBlank() },
    )
}

@Composable
internal fun continueHeroContent(
    item: LauncherContinuationItem,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
): HeroContent {
    val key = continueMetaKey(item.stableKey)
    val cached = cachedArtwork[key]
    val panel = panelMeta[key]
    val progress = if (item.durationMs > 0L) (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f) else null
    val durationSecs = panel?.durationSecs ?: (item.durationMs / 1_000L).toInt().takeIf { it > 0 }
    val durationText = durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    val remainingMin = if (item.durationMs > item.positionMs) {
        ((item.durationMs - item.positionMs) + 59_999L) / 60_000L
    } else 0L
    val timeLeft = if (remainingMin > 0L) timeLeftText(remainingMin) else null
    // The card knows no rating of its own: nothing until the title is read, so no score is shown and then swapped.
    val (rating, ratingSource) = if (panel?.metadataResolved != true) null to RatingSource.PROVIDER
    else titleRating(panel.storedRatingX10, panel.storedRatingSource, panel.localImdbRating, panel.providerRating, panel.rating, panel.mode)
    val rawTitle = when (item.kind) {
        LauncherContinuationKind.EPISODE -> item.containerTitle?.takeIf { it.isNotBlank() } ?: item.title
        else -> item.title
    }
    val year = (panel?.year ?: item.year)?.toString()
    val facts = titleFacts(year, durationText, panel?.genres.orEmpty(), stringResource(R.string.details_list_separator), timeLeft)
    return HeroContent(
        title = forYouDisplayTitle(panel?.title, null, rawTitle),
        backdrop = panel?.backdropUrl ?: cached?.backdropUrl,
        description = panel?.overview ?: item.subtitle?.takeIf { it.isNotBlank() },
        rating = rating,
        ratingSource = ratingSource,
        details = facts.line,
        genresIndex = facts.genresIndex,
        progress = progress,
        logo = panel?.logoUrl ?: cached?.logoUrl,
        ageRating = panel?.certification,
        badges = when (val watched = panel?.watched) {
            is WatchedTitle.Movie -> qualityBadges(watched.movie)
            is WatchedTitle.Episode -> qualityBadges(watched.series, rememberEpisodeQualityRank(watched.series, watched.episode))
            null -> emptyList()
        },
        posterFallback = panel?.posterUrl?.takeIf { it.isNotBlank() }
            ?: item.posterUrl?.takeIf { it.isNotBlank() },
    )
}

internal fun channelHeroContent(
    channel: ChannelEntity,
    programme: EpgProgrammeEntity?,
    now: Long,
    context: Context,
    dotSeparator: String,
): HeroContent {
    val progress = programme?.let { p ->
        val duration = (p.stopMs - p.startMs).coerceAtLeast(1L)
        ((now - p.startMs).toFloat() / duration).coerceIn(0f, 1f)
    }
    val times = programme?.let { p ->
        context.getString(R.string.content_epg_time_range, formatClock(context, p.startMs), formatClock(context, p.stopMs))
    }
    val description = programme?.let { p ->
        val title = p.title.takeIf { it.isNotBlank() }
        val desc = p.description?.takeIf { it.isNotBlank() }
        listOfNotNull(title, desc).joinToString(dotSeparator)
    }
    return HeroContent(
        title = channel.name,
        backdrop = null,
        description = description,
        details = listOfNotNull(times),
        progress = progress,
    )
}
