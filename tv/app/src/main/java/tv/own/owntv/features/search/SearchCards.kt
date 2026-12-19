package tv.own.owntv.features.search

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ChannelCard
import tv.own.owntv.ui.components.mono.FocusableCard
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.search.SearchSectionKind
import tv.own.owntv.ui.shared.search.cleanSearchVodTitle
import tv.own.owntv.ui.shared.search.computeProgrammeProgress
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PROGRAMME_LOGO_WIDTH = 44.dp
private val PROGRAMME_LOGO_HEIGHT = 26.dp
private val PROGRESS_TRACK_HEIGHT = 4.dp

internal fun SearchKind.toSectionKind(): SearchSectionKind = when (this) {
    SearchKind.LIVE -> SearchSectionKind.CHANNELS
    SearchKind.MOVIES -> SearchSectionKind.MOVIES
    SearchKind.SERIES -> SearchSectionKind.SERIES
    SearchKind.TV_SHOWS -> SearchSectionKind.PROGRAMMES
}

internal fun SearchSectionKind.toSearchKind(): SearchKind = when (this) {
    SearchSectionKind.CHANNELS -> SearchKind.LIVE
    SearchSectionKind.MOVIES -> SearchKind.MOVIES
    SearchSectionKind.SERIES -> SearchKind.SERIES
    SearchSectionKind.PROGRAMMES -> SearchKind.TV_SHOWS
}

internal fun searchCardWidthDp(section: SearchSectionKind): Float = when (section) {
    SearchSectionKind.CHANNELS -> CardSizes.channelWidth.value
    SearchSectionKind.MOVIES, SearchSectionKind.SERIES -> CardSizes.homePosterWidth.value
    SearchSectionKind.PROGRAMMES -> CardSizes.landscapeWidth.value
}

@Composable
internal fun SearchChannelCard(
    row: ChannelSearchResult,
    nowProgramme: XtEpgEntry?,
    nowPlayingTitle: String?,
    nowMs: Long,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val channel = row.channel
    val channelName = ProviderTags.parse(channel.name).name
    val programmeTitle = nowProgramme?.title ?: nowPlayingTitle
    val progress = nowProgramme?.let { computeProgrammeProgress(nowMs, it.startMs, it.stopMs) }
    ChannelCard(
        name = channelName,
        logo = channel.displayLogoUrl,
        programme = programmeTitle,
        progress = progress,
        onClick = onClick,
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    )
}

@Composable
internal fun SearchMovieCard(
    movie: MovieEntity,
    cachedPoster: String?,
    meta: MetadataCacheEntity?,
    localImdbRating: Double?,
    tmdbWins: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanedProvider = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name)
    val title = cleanSearchVodTitle(meta?.title, cleanedProvider, movie.name, tmdbWins)
    val poster = meta?.posterPath?.let { MetadataImages.poster(it) } ?: cachedPoster ?: movie.posterUrl
    val year = (meta?.year ?: movie.parsedYear ?: movie.year)?.takeIf { it > 0 }?.toString()?.westernDigits()
    val (rating, source) = resolveVodRating(localImdbRating = localImdbRating, tmdbScore = meta?.rating, providerScore = movie.rating, tmdbWins = tmdbWins)

    PosterCard(
        title = title,
        image = poster,
        onClick = onClick,
        year = year,
        rating = rating,
        ratingSource = source,
        showCaption = true,
        width = CardSizes.homePosterWidth,
        height = CardSizes.homePosterHeight,
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    )
}

@Composable
internal fun SearchSeriesCard(
    series: SeriesEntity,
    cachedPoster: String?,
    meta: MetadataCacheEntity?,
    localImdbRating: Double?,
    tmdbWins: Boolean,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cleanedProvider = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name)
    val title = cleanSearchVodTitle(meta?.title, cleanedProvider, series.name, tmdbWins)
    val poster = meta?.posterPath?.let { MetadataImages.poster(it) } ?: cachedPoster ?: series.posterUrl
    val year = (meta?.year ?: series.parsedYear ?: series.year)?.takeIf { it > 0 }?.toString()?.westernDigits()
    val (rating, source) = resolveVodRating(localImdbRating = localImdbRating, tmdbScore = meta?.rating, providerScore = series.rating, tmdbWins = tmdbWins)

    PosterCard(
        title = title,
        image = poster,
        onClick = onClick,
        year = year,
        rating = rating,
        ratingSource = source,
        showCaption = true,
        width = CardSizes.homePosterWidth,
        height = CardSizes.homePosterHeight,
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    )
}

@Composable
internal fun SearchProgrammeCard(
    found: ProgrammeSearchResult,
    nowMs: Long,
    onFocused: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val typography = MonoThemeTokens.typography
    val context = LocalContext.current
    val channel = found.channel
    val programme = found.programme
    val channelName = ProviderTags.parse(channel.name).name
    val timeRange = stringResource(
        R.string.content_live_time_range_plain,
        formatClock(context, programme.startMs),
        formatClock(context, programme.stopMs),
    )
    val progress = computeProgrammeProgress(nowMs, programme.startMs, programme.stopMs)

    FocusableCard(
        onClick = onClick,
        width = CardSizes.landscapeWidth,
        artworkHeight = CardSizes.landscapeHeight,
        modifier = modifier.onFocusChanged { if (it.hasFocus) onFocused() },
    ) { focused ->
        Column(Modifier.fillMaxSize().padding(spacing.md)) {
            ProgrammeChannelHeader(channel.displayLogoUrl, channelName, focused)
            Spacer(Modifier.height(spacing.xs))
            MonoText(
                text = programme.title,
                modifier = Modifier.weight(1f),
                style = typography.cardTitle,
                color = colors.onBackground,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            MonoText(
                text = timeRange,
                style = typography.meta,
                color = if (focused) colors.onBackground else colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(spacing.xs))
            ProgrammeProgressTrack(progress = progress, track = colors.surfaceVariant, fill = colors.accent)
        }
    }
}

@Composable
private fun ProgrammeChannelHeader(logoUrl: String?, channelName: String, focused: Boolean) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    Row(
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ChannelLogoTile(
            logoUrl = logoUrl,
            modifier = Modifier
                .size(PROGRAMME_LOGO_WIDTH, PROGRAMME_LOGO_HEIGHT)
                .clip(MonoThemeTokens.shapes.small),
            imageModifier = Modifier.fillMaxSize().padding(spacing.xs),
            fill = colors.surfaceVariant,
            surface = colors.surface,
        ) {
            MonoText(
                text = channelName.take(1),
                style = MonoThemeTokens.typography.meta,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        MonoText(
            text = channelName,
            style = MonoThemeTokens.typography.meta,
            color = if (focused) colors.onBackground else colors.onSurfaceMuted,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun ProgrammeProgressTrack(progress: Float?, track: Color, fill: Color) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(PROGRESS_TRACK_HEIGHT)
            .drawBehind {
                if (progress == null) return@drawBehind
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val done = size.width * progress.coerceIn(0f, 1f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f
                drawRoundRect(fill, Offset(left, 0f), Size(done, size.height), radius)
            },
    )
}

internal fun resolveVodRating(
    localImdbRating: Double?,
    tmdbScore: Double?,
    providerScore: Double?,
    tmdbWins: Boolean,
): Pair<Double?, RatingSource> {
    val imdb = localImdbRating?.takeIf { it > 0.0 && it.isFinite() }
    val tmdb = tmdbScore?.takeIf { it > 0.0 }
    val provider = providerScore?.takeIf { it > 0.0 }
    if (imdb != null) return imdb to RatingSource.IMDB
    val selected = if (tmdbWins) {
        tmdb?.let { it to RatingSource.TMDB } ?: provider?.let { it to RatingSource.PROVIDER }
    } else {
        provider?.let { it to RatingSource.PROVIDER } ?: tmdb?.let { it to RatingSource.TMDB }
    }
    return selected ?: (null to RatingSource.PROVIDER)
}
