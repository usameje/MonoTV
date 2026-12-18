package tv.own.owntv.features.home.foryou

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.EpgProgrammeEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.home.effectiveReleaseYear
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.HeadlineTitle
import tv.own.owntv.core.metadata.MetadataCast
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.features.home.TrendingExtras
import tv.own.owntv.features.home.timeLeftText
import tv.own.owntv.features.shell.components.MediaDetailsUi
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.westernDigits

@Composable
internal fun slideHeroContent(
    slide: HeroSlide,
    trendingExtras: Map<String, TrendingExtras>,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
): HeroContent = when (slide) {
    is HeroSlide.Trending -> trendingHeroContent(slide.item, trendingExtras[slide.item.stableKey])
    is HeroSlide.FallbackMovie -> movieHeroContent(slide.movie, cachedArtwork, panelMeta, heroSize = true)
}

@Composable
internal fun trendingHeroContent(
    item: TrendingHomeItem,
    extras: TrendingExtras?,
): HeroContent {
    val snap = item.snapshot
    val providerBackdrop = when (item) {
        is TrendingHomeItem.Movie -> item.movie.backdropUrl
        is TrendingHomeItem.Series -> item.series.backdropUrl
    }
    val duration = if (item is TrendingHomeItem.Movie) {
        item.movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    } else null
    val title = snap.localizedTitle.ifBlank {
        when (item) {
            is TrendingHomeItem.Movie -> HeadlineTitle.of(item.movie.name)
            is TrendingHomeItem.Series -> HeadlineTitle.of(item.series.name)
        }
    }
    return HeroContent(
        title = title,
        backdrop = MetadataImages.backdrop(snap.backdropPath, size = "w1280") ?: providerBackdrop,
        description = snap.overview?.takeIf { it.isNotBlank() },
        year = snap.year?.toString()?.westernDigits(),
        rating = snap.rating,
        ratingSource = RatingSource.TMDB,
        details = buildList {
            duration?.let(::add)
            extras?.genres?.take(2)?.let(::addAll)
        },
        logo = extras?.logoUrl,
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
    return HeroContent(
        title = HeadlineTitle.of(movie.name),
        backdrop = backdrop,
        description = panel?.overview ?: movie.plot?.takeIf { it.isNotBlank() },
        year = year?.toString()?.westernDigits(),
        rating = panel?.rating ?: movie.rating,
        ratingSource = if (panel?.rating != null) RatingSource.TMDB else RatingSource.IMDB,
        details = buildList {
            duration?.let(::add)
            panel?.genres?.take(2)?.let(::addAll)
        },
        logo = panel?.logoUrl ?: cached?.logoUrl,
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
    return HeroContent(
        title = HeadlineTitle.of(series.name),
        backdrop = panel?.backdropUrl ?: cached?.backdropUrl ?: series.backdropUrl,
        description = panel?.overview ?: series.plot?.takeIf { it.isNotBlank() },
        year = year?.toString()?.westernDigits(),
        rating = panel?.rating ?: series.rating,
        ratingSource = if (panel?.rating != null) RatingSource.TMDB else RatingSource.IMDB,
        details = panel?.genres?.take(2).orEmpty(),
        logo = panel?.logoUrl ?: cached?.logoUrl,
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
    val title = when (item.kind) {
        LauncherContinuationKind.EPISODE -> item.containerTitle?.takeIf { it.isNotBlank() } ?: item.title
        else -> item.title
    }
    return HeroContent(
        title = HeadlineTitle.of(title),
        backdrop = panel?.backdropUrl ?: cached?.backdropUrl,
        description = panel?.overview ?: item.subtitle?.takeIf { it.isNotBlank() },
        year = (panel?.year ?: item.year)?.toString()?.westernDigits(),
        rating = panel?.rating,
        ratingSource = RatingSource.TMDB,
        details = buildList {
            durationText?.let(::add)
            panel?.genres?.take(2)?.let(::addAll)
            timeLeft?.let(::add)
        },
        progress = progress,
        logo = panel?.logoUrl ?: cached?.logoUrl,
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

@Composable
internal fun trendingDetailsUi(
    item: TrendingHomeItem,
    meta: MetadataCacheEntity?,
    tmdbWins: Boolean,
): MediaDetailsUi {
    val snap = item.snapshot
    val provPoster = when (item) {
        is TrendingHomeItem.Movie -> item.movie.posterUrl
        is TrendingHomeItem.Series -> item.series.posterUrl
    }
    val provBackdrop = when (item) {
        is TrendingHomeItem.Movie -> item.movie.backdropUrl
        is TrendingHomeItem.Series -> item.series.backdropUrl
    }
    val provTitle = when (item) {
        is TrendingHomeItem.Movie -> item.movie.name
        is TrendingHomeItem.Series -> item.series.name
    }
    val provPlot = when (item) {
        is TrendingHomeItem.Movie -> item.movie.plot?.takeIf { it.isNotBlank() }
        is TrendingHomeItem.Series -> item.series.plot?.takeIf { it.isNotBlank() }
    }
    val tmdbPlot = meta?.overview?.takeIf { it.isNotBlank() } ?: snap.overview
    val sep = stringResource(R.string.content_epg_bits_separator)
    return MediaDetailsUi(
        title = provTitle,
        subtitle = stringResource(if (item is TrendingHomeItem.Movie) R.string.home_trending_movie else R.string.home_trending_series),
        backdropUrl = MetadataImages.backdrop(meta?.backdropPath ?: snap.backdropPath, size = "w1280") ?: provBackdrop,
        posterUrl = if (tmdbWins) {
            MetadataImages.poster(meta?.posterPath ?: snap.posterPath, size = "w500") ?: provPoster
        } else {
            provPoster ?: MetadataImages.poster(meta?.posterPath ?: snap.posterPath, size = "w500")
        },
        metaLine = listOfNotNull(
            snap.year?.toString()?.westernDigits(),
            snap.rating?.let { stringResource(R.string.content_rating, it).westernDigits() },
        ).joinToString(sep),
        genres = parseGenresJson(meta?.genresJson),
        plot = if (tmdbWins) tmdbPlot ?: provPlot else provPlot ?: tmdbPlot,
        cast = MetadataCast.parse(meta?.castJson),
    )
}

@Composable
internal fun movieDetailsUi(
    movie: MovieEntity,
    meta: MetadataCacheEntity?,
    tmdbWins: Boolean,
): MediaDetailsUi {
    val tmdbPoster = MetadataImages.poster(meta?.posterPath, size = "w500")
    val tmdbBackdrop = MetadataImages.backdrop(meta?.backdropPath, size = "w1280")
    val year = meta?.year ?: effectiveReleaseYear(movie.year, movie.releaseDate, movie.parsedYear)
    val rating = if (tmdbWins) meta?.rating ?: movie.rating else movie.rating ?: meta?.rating
    val tmdbPlot = meta?.overview?.takeIf { it.isNotBlank() }
    val provPlot = movie.plot?.takeIf { it.isNotBlank() }
    val sep = stringResource(R.string.content_epg_bits_separator)
    return MediaDetailsUi(
        title = HeadlineTitle.of(movie.name),
        subtitle = stringResource(R.string.home_trending_movie),
        backdropUrl = tmdbBackdrop ?: movie.backdropUrl,
        posterUrl = if (tmdbWins) tmdbPoster ?: movie.posterUrl else movie.posterUrl ?: tmdbPoster,
        metaLine = listOfNotNull(
            year?.toString()?.westernDigits(),
            rating?.let { stringResource(R.string.content_rating, it).westernDigits() },
            movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) },
        ).joinToString(sep),
        genres = parseGenresJson(meta?.genresJson),
        plot = if (tmdbWins) tmdbPlot ?: provPlot else provPlot ?: tmdbPlot,
        cast = MetadataCast.parse(meta?.castJson),
    )
}

private fun parseGenresJson(json: String?): List<String> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
        val array = org.json.JSONArray(json)
        (0 until array.length()).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())
}
