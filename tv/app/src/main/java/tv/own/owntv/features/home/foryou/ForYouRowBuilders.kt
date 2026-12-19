package tv.own.owntv.features.home.foryou

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.epg.displayLogoUrl
import tv.own.owntv.core.home.CardPicture
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.home.NewArabicItem
import tv.own.owntv.core.home.chooseCardPicture
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.launcher.LauncherContinuationKind
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ChannelCard
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.SeeAll

@Composable
internal fun ContinueWatchingRow(
    items: List<LauncherContinuationItem>,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onPlayMovie: (Long, Long) -> Unit,
    onPlayEpisode: (Long, Long, Long) -> Unit,
) {
    ContentRow(
        title = stringResource(R.string.search_continue),
        items = items,
        key = LauncherContinuationItem::stableKey,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
    ) { item ->
        val metaKey = continueMetaKey(item.stableKey)
        val pic = chooseCardPicture(
            tmdbBackdropUrl = panelMeta[metaKey]?.backdropUrl ?: cachedArtwork[metaKey]?.backdropUrl,
            providerBackdropUrl = null,
            posterUrl = item.posterUrl,
        )
        val rawTitle = when (item.kind) {
            LauncherContinuationKind.EPISODE -> item.containerTitle?.takeIf { it.isNotBlank() } ?: item.title
            else -> item.title
        }
        val progress = if (item.durationMs > 0L) (item.positionMs.toFloat() / item.durationMs).coerceIn(0f, 1f) else null
        val heroContent = continueHeroContent(item, cachedArtwork, panelMeta)
        val fallbackPoster = (pic as? CardPicture.Poster)?.url
            ?: panelMeta[metaKey]?.posterUrl?.takeIf { it.isNotBlank() }
            ?: item.posterUrl?.takeIf { it.isNotBlank() }
        LandscapeCard(
            title = forYouDisplayTitle(panelMeta[metaKey]?.title, null, rawTitle),
            image = (pic as? CardPicture.Wide)?.url,
            poster = fallbackPoster,
            progress = progress,
            onClick = {
                when (item.kind) {
                    LauncherContinuationKind.MOVIE -> onPlayMovie(item.sourceItemId, item.positionMs)
                    LauncherContinuationKind.EPISODE -> onPlayEpisode(0L, item.targetItemId, item.positionMs)
                    LauncherContinuationKind.LIVE -> Unit
                }
            },
            modifier = Modifier.onFocusChanged {
                if (it.hasFocus) onCardFocused(item.stableKey, heroContent, ForYouResolveTarget.Continue(item))
            },
        )
    }
}

@Composable
internal fun NewMoviesRow(
    items: List<MovieEntity>,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onSeeAll: () -> Unit,
) {
    val seeAllLabel = stringResource(R.string.home_see_all)
    val seeAll = remember(seeAllLabel, onSeeAll) {
        SeeAll(seeAllLabel, CardSizes.homePosterWidth, CardSizes.homePosterHeight, onSeeAll)
    }
    ContentRow(
        title = stringResource(R.string.home_row_new_movies),
        items = items,
        key = MovieEntity::id,
        seeAll = seeAll,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
    ) { movie ->
        val metaKey = movieMetaKey(movie.id)
        val poster = choosePortraitPosterUrl(
            tmdbPosterUrl = panelMeta[metaKey]?.posterUrl ?: cachedPosters[metaKey],
            providerPosterUrl = movie.posterUrl,
        )
        val heroContent = movieHeroContent(movie, cachedArtwork, panelMeta)
        PosterCard(
            title = forYouDisplayTitle(panelMeta[metaKey]?.title, movie.canonicalTitle, movie.name),
            image = poster,
            onClick = { onOpenMovie(movie) },
            showCaption = false,
            modifier = Modifier.onFocusChanged {
                if (it.hasFocus) onCardFocused(movie.id, heroContent, ForYouResolveTarget.Movie(movie))
            },
        )
    }
}

@Composable
internal fun NewSeriesRow(
    items: List<SeriesEntity>,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onSeeAll: () -> Unit,
) {
    val seeAllLabel = stringResource(R.string.home_see_all)
    val seeAll = remember(seeAllLabel, onSeeAll) {
        SeeAll(seeAllLabel, CardSizes.homePosterWidth, CardSizes.homePosterHeight, onSeeAll)
    }
    ContentRow(
        title = stringResource(R.string.home_row_new_series),
        items = items,
        key = SeriesEntity::id,
        seeAll = seeAll,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
    ) { series ->
        val metaKey = seriesMetaKey(series.id)
        val poster = choosePortraitPosterUrl(
            tmdbPosterUrl = panelMeta[metaKey]?.posterUrl ?: cachedPosters[metaKey],
            providerPosterUrl = series.posterUrl,
        )
        val heroContent = seriesHeroContent(series, cachedArtwork, panelMeta)
        PosterCard(
            title = forYouDisplayTitle(panelMeta[metaKey]?.title, series.canonicalTitle, series.name),
            image = poster,
            onClick = { onOpenSeries(series) },
            showCaption = false,
            modifier = Modifier.onFocusChanged {
                if (it.hasFocus) onCardFocused(series.id, heroContent, ForYouResolveTarget.Series(series))
            },
        )
    }
}

@Composable
internal fun NewArabicRow(
    items: List<NewArabicItem>,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onSeeAll: () -> Unit,
) {
    val seeAllLabel = stringResource(R.string.home_see_all)
    val seeAll = remember(seeAllLabel, onSeeAll) {
        SeeAll(seeAllLabel, CardSizes.homePosterWidth, CardSizes.homePosterHeight, onSeeAll)
    }
    ContentRow(
        title = stringResource(R.string.home_row_new_arabic),
        items = items,
        key = NewArabicItem::stableKey,
        seeAll = seeAll,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
    ) { item ->
        NewArabicPosterCard(
            item, cachedArtwork, cachedPosters, panelMeta, onCardFocused, onOpenMovie, onOpenSeries,
        )
    }
}

@Composable
private fun NewArabicPosterCard(
    item: NewArabicItem,
    cachedArtwork: Map<String, CachedArtwork>,
    cachedPosters: Map<String, String>,
    panelMeta: Map<String, PanelMetadata>,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
) {
    when (item) {
        is NewArabicItem.Movie -> {
            val movie = item.movie
            val metaKey = movieMetaKey(movie.id)
            val poster = choosePortraitPosterUrl(
                tmdbPosterUrl = panelMeta[metaKey]?.posterUrl ?: cachedPosters[metaKey],
                providerPosterUrl = movie.posterUrl,
            )
            val heroContent = movieHeroContent(movie, cachedArtwork, panelMeta)
            PosterCard(
                title = forYouDisplayTitle(panelMeta[metaKey]?.title, movie.canonicalTitle, movie.name),
                image = poster,
                onClick = { onOpenMovie(movie) },
                showCaption = false,
                modifier = Modifier.onFocusChanged {
                    if (it.hasFocus) onCardFocused(item.stableKey, heroContent, ForYouResolveTarget.Movie(movie))
                },
            )
        }
        is NewArabicItem.Series -> {
            val series = item.series
            val metaKey = seriesMetaKey(series.id)
            val poster = choosePortraitPosterUrl(
                tmdbPosterUrl = panelMeta[metaKey]?.posterUrl ?: cachedPosters[metaKey],
                providerPosterUrl = series.posterUrl,
            )
            val heroContent = seriesHeroContent(series, cachedArtwork, panelMeta)
            PosterCard(
                title = forYouDisplayTitle(panelMeta[metaKey]?.title, series.canonicalTitle, series.name),
                image = poster,
                onClick = { onOpenSeries(series) },
                showCaption = false,
                modifier = Modifier.onFocusChanged {
                    if (it.hasFocus) onCardFocused(item.stableKey, heroContent, ForYouResolveTarget.Series(series))
                },
            )
        }
    }
}

@Composable
internal fun FavoriteChannelsRow(
    channels: List<ChannelEntity>,
    guide: GuideSliceState,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent) -> Unit,
    onPlayChannel: (Long, List<ChannelEntity>) -> Unit,
    onSeeAll: () -> Unit,
) {
    val context = LocalContext.current
    val dotSep = stringResource(R.string.content_epg_bits_separator)
    val seeAllLabel = stringResource(R.string.home_see_all)
    val seeAll = remember(seeAllLabel, onSeeAll) {
        SeeAll(seeAllLabel, CardSizes.channelWidth, CardSizes.channelHeight, onSeeAll)
    }
    val now = guide.now.takeIf { it > 0L } ?: System.currentTimeMillis()
    ContentRow(
        title = stringResource(R.string.home_row_favorite_channels),
        items = channels,
        key = ChannelEntity::id,
        seeAll = seeAll,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
    ) { channel ->
        val programme = guide.programmes[channel.id]?.firstOrNull { now in it.startMs until it.stopMs }
        val progress = programme?.let { p ->
            val duration = (p.stopMs - p.startMs).coerceAtLeast(1L)
            ((now - p.startMs).toFloat() / duration).coerceIn(0f, 1f)
        }
        val heroContent = channelHeroContent(channel, programme, now, context, dotSep)
        ChannelCard(
            name = channel.name,
            logo = channel.displayLogoUrl,
            programme = programme?.title,
            progress = progress,
            onClick = { onPlayChannel(channel.id, channels) },
            modifier = Modifier.onFocusChanged {
                if (it.hasFocus) onCardFocused(channel.id, heroContent)
            },
        )
    }
}
