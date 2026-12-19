package tv.own.owntv.features.search

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import coil3.size.Precision
import tv.own.owntv.R
import tv.own.owntv.core.content.ProgrammeSearchResult
import tv.own.owntv.core.database.dao.ChannelSearchResult
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.live.ProviderTags
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.metadata.TitleNormalizer
import tv.own.owntv.features.shell.components.vodRuntime
import tv.own.owntv.ui.components.ChannelLogoTile
import tv.own.owntv.ui.shared.components.RatingLabel
import tv.own.owntv.ui.shared.components.RatingSource
import tv.own.owntv.ui.shared.details.parseJsonStringList
import tv.own.owntv.ui.shared.format.formatClock
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.search.SearchSectionKind
import tv.own.owntv.ui.shared.search.cleanSearchVodTitle
import tv.own.owntv.ui.shared.search.computeProgrammeProgress
import tv.own.owntv.ui.shared.search.searchResultKey
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val PREVIEW_HEIGHT = 124.dp
private val PREVIEW_POSTER_WIDTH = 70.dp
private val PREVIEW_POSTER_HEIGHT = 104.dp
private val PREVIEW_LOGO_WIDTH = 104.dp
private val PREVIEW_LOGO_HEIGHT = 64.dp
private val PREVIEW_PROGRESS_HEIGHT = 3.dp
private val PREVIEW_VERTICAL_PADDING = 10.dp
private val PREVIEW_META_HEIGHT = 20.dp

@Immutable
internal data class SearchPreviewModel(
    val key: String,
    val title: String,
    val backdropUrl: String?,
    val posterUrl: String?,
    val channelLogoUrl: String?,
    val channelFallbackInitial: String?,
    val year: String?,
    val rating: Double?,
    val ratingSource: RatingSource,
    val metaDetails: List<String>,
    val synopsis: String?,
    val progress: Float?,
)

@Composable
internal fun resolveSearchPreview(
    focusedKey: String?,
    data: SearchResultUiData,
): SearchPreviewModel? {
    val results = data.results
    if (results.isEmpty) return null
    val key = focusedKey ?: firstResultKey(results) ?: return null
    return findSeriesPreview(key, data)
        ?: findMoviePreview(key, data)
        ?: findChannelPreview(key, data)
        ?: findProgrammePreview(key, data)
        ?: firstResultKey(results)?.takeIf { it != key }?.let { fallback ->
            findSeriesPreview(fallback, data)
                ?: findMoviePreview(fallback, data)
                ?: findChannelPreview(fallback, data)
                ?: findProgrammePreview(fallback, data)
        }
}

@Composable
private fun findSeriesPreview(key: String, data: SearchResultUiData): SearchPreviewModel? {
    val series = data.results.series.firstOrNull { searchResultKey(SearchSectionKind.SERIES, it.id) == key }
        ?: return null
    return seriesPreviewModel(key, series, data)
}

@Composable
private fun seriesPreviewModel(
    key: String,
    series: SeriesEntity,
    data: SearchResultUiData,
): SearchPreviewModel {
    val meta = data.resolvedVodMeta[key]
    val cleaned = TitleNormalizer.cleanTitle(series.canonicalTitle, series.name)
    val title = cleanSearchVodTitle(meta?.title, cleaned, series.name, data.tmdbWins)
    val backdrop = meta?.backdropPath?.let { MetadataImages.backdrop(it) }
        ?: series.backdropUrl?.takeIf { it.isNotBlank() }
    val poster = meta?.posterPath?.let { MetadataImages.poster(it) }
        ?: data.cachedSeriesPosters[series.id]
        ?: series.posterUrl?.takeIf { it.isNotBlank() }
    val year = (meta?.year ?: series.parsedYear ?: series.year)?.takeIf { it > 0 }?.toString()?.westernDigits()
    val (rating, source) = resolveVodRating(data.localImdbRatings["s${series.id}"], meta?.rating, series.rating, data.tmdbWins)
    val genre = remember(meta?.genresJson) { parseJsonStringList(meta?.genresJson).firstOrNull() }
    val details = listOfNotNull(stringResource(R.string.search_series), genre)
    val synopsis = meta?.overview?.takeIf { it.isNotBlank() } ?: series.plot?.takeIf { it.isNotBlank() }
    return SearchPreviewModel(
        key = key,
        title = title,
        backdropUrl = backdrop,
        posterUrl = poster,
        channelLogoUrl = null,
        channelFallbackInitial = null,
        year = year,
        rating = rating,
        ratingSource = source,
        metaDetails = details,
        synopsis = synopsis,
        progress = null,
    )
}

@Composable
private fun findMoviePreview(key: String, data: SearchResultUiData): SearchPreviewModel? {
    val movie = data.results.movies.firstOrNull { searchResultKey(SearchSectionKind.MOVIES, it.id) == key }
        ?: return null
    return moviePreviewModel(key, movie, data)
}

@Composable
private fun moviePreviewModel(
    key: String,
    movie: MovieEntity,
    data: SearchResultUiData,
): SearchPreviewModel {
    val meta = data.resolvedVodMeta[key]
    val cleaned = TitleNormalizer.cleanTitle(movie.canonicalTitle, movie.name)
    val title = cleanSearchVodTitle(meta?.title, cleaned, movie.name, data.tmdbWins)
    val backdrop = meta?.backdropPath?.let { MetadataImages.backdrop(it) }
        ?: movie.backdropUrl?.takeIf { it.isNotBlank() }
    val poster = meta?.posterPath?.let { MetadataImages.poster(it) }
        ?: data.cachedMoviePosters[movie.id]
        ?: movie.posterUrl?.takeIf { it.isNotBlank() }
    val year = (meta?.year ?: movie.parsedYear ?: movie.year)?.takeIf { it > 0 }?.toString()?.westernDigits()
    val (rating, source) = resolveVodRating(data.localImdbRatings["m${movie.id}"], meta?.rating, movie.rating, data.tmdbWins)
    val runtime = movie.durationSecs?.takeIf { it > 0 }?.let { vodRuntime(it) }
    val genre = remember(meta?.genresJson) { parseJsonStringList(meta?.genresJson).firstOrNull() }
    val details = listOfNotNull(runtime, genre).ifEmpty { listOf(stringResource(R.string.search_movie)) }
    val synopsis = meta?.overview?.takeIf { it.isNotBlank() } ?: movie.plot?.takeIf { it.isNotBlank() }
    return SearchPreviewModel(
        key = key,
        title = title,
        backdropUrl = backdrop,
        posterUrl = poster,
        channelLogoUrl = null,
        channelFallbackInitial = null,
        year = year,
        rating = rating,
        ratingSource = source,
        metaDetails = details,
        synopsis = synopsis,
        progress = null,
    )
}

@Composable
private fun findChannelPreview(key: String, data: SearchResultUiData): SearchPreviewModel? {
    val row = data.results.channels.firstOrNull { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) == key }
        ?: return null
    return channelPreviewModel(key, row, data)
}

@Composable
private fun channelPreviewModel(
    key: String,
    row: ChannelSearchResult,
    data: SearchResultUiData,
): SearchPreviewModel {
    val context = LocalContext.current
    val ch = row.channel
    val channelName = ProviderTags.parse(ch.name).name
    val nowProg = data.nowProgrammes[ch.id]
    val programmeTitle = nowProg?.title ?: data.nowPlaying[ch.id]
    val timeRange = nowProg?.let {
        stringResource(R.string.content_live_time_range_plain, formatClock(context, it.startMs), formatClock(context, it.stopMs))
    }
    val details = listOfNotNull(stringResource(R.string.common_nav_live_tv), programmeTitle, timeRange)
    val synopsis = nowProg?.description?.takeIf { it.isNotBlank() } ?: row.categoryName?.takeIf { it.isNotBlank() }
    val progress = nowProg?.let { computeProgrammeProgress(data.nowMs, it.startMs, it.stopMs) }
    return SearchPreviewModel(
        key = key,
        title = channelName,
        backdropUrl = null,
        posterUrl = null,
        channelLogoUrl = ch.displayLogoUrl,
        channelFallbackInitial = channelName.take(1),
        year = null,
        rating = null,
        ratingSource = RatingSource.IMDB,
        metaDetails = details,
        synopsis = synopsis,
        progress = progress,
    )
}

@Composable
private fun findProgrammePreview(key: String, data: SearchResultUiData): SearchPreviewModel? {
    val found = data.results.programmes.firstOrNull {
        searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id) == key
    } ?: return null
    return programmePreviewModel(key, found, data.nowMs)
}

@Composable
private fun programmePreviewModel(
    key: String,
    found: ProgrammeSearchResult,
    nowMs: Long,
): SearchPreviewModel {
    val context = LocalContext.current
    val channelName = ProviderTags.parse(found.channel.name).name
    val prog = found.programme
    val timeRange = stringResource(
        R.string.content_live_time_range_plain,
        formatClock(context, prog.startMs),
        formatClock(context, prog.stopMs),
    )
    return SearchPreviewModel(
        key = key,
        title = prog.title,
        backdropUrl = null,
        posterUrl = null,
        channelLogoUrl = found.channel.displayLogoUrl,
        channelFallbackInitial = channelName.take(1),
        year = prog.year?.takeIf { it > 0 }?.toString()?.westernDigits(),
        rating = null,
        ratingSource = RatingSource.IMDB,
        metaDetails = listOf(channelName, timeRange),
        synopsis = prog.description?.takeIf { it.isNotBlank() },
        progress = computeProgrammeProgress(nowMs, prog.startMs, prog.stopMs),
    )
}

/**
 * Static-height live preview header for the currently focused search result.
 * Zero live blur, zero animated layout changes, and RTL-aware scrims.
 */
@Composable
internal fun SearchPreviewHeader(
    model: SearchPreviewModel,
    modifier: Modifier = Modifier,
) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    Box(
        modifier
            .fillMaxWidth()
            .height(PREVIEW_HEIGHT)
            .clip(shapes.card)
            .background(colors.surface)
            .border(1.dp, colors.popupBorder, shapes.card),
    ) {
        if (model.backdropUrl != null) {
            PreviewBackdrop(model.backdropUrl, colors.surface)
            PreviewTextColumn(
                model = model,
                modifier = Modifier
                    .align(Alignment.CenterStart)
                    .fillMaxWidth(0.66f)
                    .padding(horizontal = spacing.lg, vertical = PREVIEW_VERTICAL_PADDING),
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = spacing.lg, vertical = PREVIEW_VERTICAL_PADDING),
                horizontalArrangement = Arrangement.spacedBy(spacing.md),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                PreviewTextColumn(model = model, modifier = Modifier.weight(1f))
                PreviewSideArtwork(model)
            }
        }
    }
}

@Composable
private fun PreviewBackdrop(url: String, surface: Color) {
    val context = LocalContext.current
    val request = remember(url, context) {
        ImageRequest.Builder(context)
            .data(url)
            .crossfade(false)
            .precision(Precision.EXACT)
            .build()
    }
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier.fillMaxSize().drawWithCache {
            val rtl = layoutDirection == LayoutDirection.Rtl
            val scrim = Brush.horizontalGradient(
                0f to surface,
                0.52f to surface,
                0.76f to surface.copy(alpha = 0.58f),
                1f to surface.copy(alpha = 0.15f),
                startX = if (rtl) size.width else 0f,
                endX = if (rtl) 0f else size.width,
            )
            onDrawWithContent {
                drawContent()
                drawRect(scrim)
            }
        },
    )
}

@Composable
private fun PreviewSideArtwork(model: SearchPreviewModel) {
    val context = LocalContext.current
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    if (model.posterUrl != null) {
        val request = remember(model.posterUrl, context) {
            ImageRequest.Builder(context)
                .data(model.posterUrl)
                .crossfade(false)
                .precision(Precision.EXACT)
                .build()
        }
        AsyncImage(
            model = request,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(PREVIEW_POSTER_WIDTH, PREVIEW_POSTER_HEIGHT)
                .clip(shapes.small),
        )
    } else if (model.channelLogoUrl != null || model.channelFallbackInitial != null) {
        ChannelLogoTile(
            logoUrl = model.channelLogoUrl,
            modifier = Modifier
                .size(PREVIEW_LOGO_WIDTH, PREVIEW_LOGO_HEIGHT)
                .clip(shapes.small),
            imageModifier = Modifier.fillMaxSize().padding(spacing.xs),
            fill = colors.surfaceVariant,
            surface = colors.surface,
        ) {
            MonoText(
                text = model.channelFallbackInitial.orEmpty(),
                style = MonoThemeTokens.typography.title,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PreviewTextColumn(model: SearchPreviewModel, modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val typography = MonoThemeTokens.typography
    Column(modifier = modifier.fillMaxHeight(), verticalArrangement = Arrangement.Center) {
        MonoText(
            text = model.title,
            style = typography.title,
            color = colors.onBackground,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(2.dp))
        PreviewMetaRow(model)
        if (model.progress != null) {
            Spacer(Modifier.height(4.dp))
            PreviewProgressTrack(model.progress, colors.surfaceVariant, colors.accent)
        }
        Spacer(Modifier.height(4.dp))
        MonoText(
            text = model.synopsis.orEmpty(),
            style = typography.body,
            color = colors.onSurfaceMuted,
            maxLines = 2,
            minLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun PreviewMetaRow(model: SearchPreviewModel) {
    val colors = MonoThemeTokens.colors
    val spacing = MonoThemeTokens.spacing
    val style = MonoThemeTokens.typography.meta
    val dot = stringResource(R.string.content_epg_bits_separator).trim()
    val hasRatingOrYear = model.year != null || model.rating != null
    Row(
        modifier = Modifier.fillMaxWidth().height(PREVIEW_META_HEIGHT),
        horizontalArrangement = Arrangement.spacedBy(spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (hasRatingOrYear) {
            RatingLabel(model.year, model.rating, model.ratingSource)
        }
        model.metaDetails.forEachIndexed { index, detail ->
            if (hasRatingOrYear || index > 0) {
                MonoText(dot, style = style, color = colors.onSurfaceMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            MonoText(
                text = detail.westernDigits(),
                modifier = if (index == model.metaDetails.lastIndex) Modifier.weight(1f, fill = false) else Modifier,
                style = style,
                color = colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun PreviewProgressTrack(progress: Float, track: Color, fill: Color) {
    Box(
        Modifier
            .fillMaxWidth(0.75f)
            .height(PREVIEW_PROGRESS_HEIGHT)
            .drawBehind {
                val radius = CornerRadius(size.height / 2f)
                drawRoundRect(track, cornerRadius = radius)
                val done = size.width * progress.coerceIn(0f, 1f)
                val left = if (layoutDirection == LayoutDirection.Rtl) size.width - done else 0f
                drawRoundRect(fill, Offset(left, 0f), Size(done, size.height), radius)
            },
    )
}

/** Static-height placeholder matching [SearchPreviewHeader] while search results load. */
@Composable
internal fun SearchPreviewSkeleton(modifier: Modifier = Modifier) {
    val colors = MonoThemeTokens.colors
    val shapes = MonoThemeTokens.shapes
    val spacing = MonoThemeTokens.spacing
    Box(
        modifier
            .fillMaxWidth()
            .height(PREVIEW_HEIGHT)
            .clip(shapes.card)
            .background(colors.surface)
            .border(1.dp, colors.popupBorder, shapes.card)
            .padding(horizontal = spacing.lg, vertical = PREVIEW_VERTICAL_PADDING),
    ) {
        Column(Modifier.fillMaxWidth(0.6f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Box(Modifier.fillMaxWidth(0.7f).height(20.dp).background(colors.surfaceVariant, shapes.small))
            Spacer(Modifier.height(spacing.sm))
            Box(Modifier.fillMaxWidth(0.45f).height(12.dp).background(colors.surfaceVariant, shapes.pill))
            Spacer(Modifier.height(spacing.sm))
            Box(Modifier.fillMaxWidth(0.95f).height(12.dp).background(colors.surfaceVariant, shapes.pill))
            Spacer(Modifier.height(spacing.xs))
            Box(Modifier.fillMaxWidth(0.72f).height(12.dp).background(colors.surfaceVariant, shapes.pill))
        }
    }
}
