package tv.own.owntv.features.home.foryou

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import tv.own.owntv.R
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.home.CardPicture
import tv.own.owntv.core.home.GuideSliceState
import tv.own.owntv.core.home.TrendingHomeItem
import tv.own.owntv.core.home.chooseCardPicture
import tv.own.owntv.core.launcher.LauncherContinuationItem
import tv.own.owntv.core.metadata.CachedArtwork
import tv.own.owntv.core.metadata.MetadataImages
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.features.home.TrendingExtras
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.HeroContent
import tv.own.owntv.ui.components.mono.LandscapeCard
import tv.own.owntv.ui.components.mono.MonoHint
import tv.own.owntv.ui.components.mono.PosterCard
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.features.home.toContinueCard
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import tv.own.owntv.features.live.LocalChannelNames
import tv.own.owntv.features.live.mono.LiveChannelTile
import tv.own.owntv.features.vod.mono.gridFit
import tv.own.owntv.ui.components.mono.keyHint
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

/** Holding OK does nothing yet on these rows' cards, so their hints name OK alone. */
private val DETAILS_ONLY = MonoHint.DETAILS.copy(hold = null)
private val WATCH_ONLY = MonoHint.WATCH.copy(hold = null)

/** Continue watching: OK resumes at once, Hold OK opens the row's panel. A show keeps its card as its episode changes. */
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
    actions: ForYouContinue,
) {
    val cards = remember(items) { items.mapNotNull { item -> item.toContinueCard()?.let { item to it } } }
    val (restoreKey, onRestored) = actions.rowFocus.track(cards.map { it.second.rowKey }, listState)
    ContentRow(
        title = stringResource(R.string.search_continue),
        items = cards,
        key = { (_, card) -> card.rowKey },
        modifier = actions.rowFocus.rowModifier,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = { actions.rowFocus.onCardFocused(it); onItemFocused(it) },
        restoreKey = restoreKey,
        onRestored = onRestored,
    ) { (item, card) ->
        val metaKey = continueMetaKey(item.stableKey)
        val pic = chooseCardPicture(
            tmdbBackdropUrl = panelMeta[metaKey]?.backdropUrl ?: cachedArtwork[metaKey]?.backdropUrl,
            providerBackdropUrl = null,
            posterUrl = item.posterUrl,
        )
        val rawTitle = if (card.isEpisode) item.containerTitle?.takeIf { it.isNotBlank() } ?: item.title else item.title
        val title = forYouDisplayTitle(panelMeta[metaKey]?.title, null, rawTitle)
        val heroContent = continueHeroContent(item, cachedArtwork, panelMeta)
        LandscapeCard(
            title = title,
            image = (pic as? CardPicture.Wide)?.url,
            poster = (pic as? CardPicture.Poster)?.url
                ?: panelMeta[metaKey]?.posterUrl?.takeIf { it.isNotBlank() }
                ?: item.posterUrl?.takeIf { it.isNotBlank() },
            progress = card.progress,
            episodeCode = card.episodeCode,
            onClick = { actions.resume(card) },
            onLongClick = { actions.hold(card, title) },
            modifier = Modifier.keyHint(MonoHint.PLAY).onFocusChanged {
                if (it.hasFocus) onCardFocused(card.rowKey, heroContent, ForYouResolveTarget.Continue(item))
            }.onPreviewKeyEvent {
                val menu = it.type == KeyEventType.KeyDown && it.key == Key.Menu
                if (menu) actions.hold(card, title)
                menu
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
        cardGap = CardSizes.homePosterGap,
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
            modifier = Modifier.keyHint(DETAILS_ONLY).onFocusChanged {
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
        cardGap = CardSizes.homePosterGap,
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
            modifier = Modifier.keyHint(DETAILS_ONLY).onFocusChanged {
                if (it.hasFocus) onCardFocused(series.id, heroContent, ForYouResolveTarget.Series(series))
            },
        )
    }
}

@Composable
internal fun TrendingRow(
    items: List<TrendingHomeItem>,
    trendingExtras: Map<String, TrendingExtras>,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
    listState: LazyListState,
    initialFocusedKey: Any?,
    focusedCardRequester: FocusRequester,
    onItemFocused: (Any) -> Unit,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
) {
    ContentRow(
        title = stringResource(R.string.home_row_trending),
        items = items,
        key = TrendingHomeItem::stableKey,
        listState = listState,
        initialFocusedKey = initialFocusedKey,
        focusedCardRequester = focusedCardRequester,
        onItemFocused = onItemFocused,
        cardGap = CardSizes.homePosterGap,
    ) { item ->
        TrendingPosterCard(
            item, trendingExtras[item.stableKey], cachedArtwork, panelMeta,
            onCardFocused, onOpenMovie, onOpenSeries,
        )
    }
}

@Composable
private fun TrendingPosterCard(
    item: TrendingHomeItem,
    extras: TrendingExtras?,
    cachedArtwork: Map<String, CachedArtwork>,
    panelMeta: Map<String, PanelMetadata>,
    onCardFocused: (Any, HeroContent, ForYouResolveTarget) -> Unit,
    onOpenMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
) {
    val snap = item.snapshot
    val metaKey = trendingMetaKey(item)
    val (canonical, rawName, providerPoster) = when (item) {
        is TrendingHomeItem.Movie -> Triple(item.movie.canonicalTitle, item.movie.name, item.movie.posterUrl)
        is TrendingHomeItem.Series -> Triple(item.series.canonicalTitle, item.series.name, item.series.posterUrl)
    }
    val poster = choosePortraitPosterUrl(
        panelMeta[metaKey]?.posterUrl ?: MetadataImages.poster(snap.posterPath),
        providerPoster,
    )
    val heroContent = trendingHeroContent(item, extras, cachedArtwork, panelMeta)
    PosterCard(
        title = forYouDisplayTitle(panelMeta[metaKey]?.title ?: snap.localizedTitle, canonical, rawName),
        image = poster,
        onClick = {
            when (item) {
                is TrendingHomeItem.Movie -> onOpenMovie(item.movie)
                is TrendingHomeItem.Series -> onOpenSeries(item.series)
            }
        },
        showCaption = false,
        modifier = Modifier.keyHint(DETAILS_ONLY).onFocusChanged {
            if (it.hasFocus) onCardFocused(item.stableKey, heroContent, ForYouResolveTarget.Trending(item))
        },
    )
}

/** Favourite channels, on the card and at the size the Live page has them. */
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
) = BoxWithConstraints {
    val context = LocalContext.current
    val spacing = MonoThemeTokens.spacing
    val dotSep = stringResource(R.string.content_epg_bits_separator)
    val seeAllLabel = stringResource(R.string.home_see_all)
    val gridWidth = maxWidth - spacing.tvSafeHorizontal * 2
    val width = remember(gridWidth) { gridFit(gridWidth.value, CardSizes.liveChannelWidth.value, spacing.lg.value).cardWidth.dp }
    val seeAll = remember(seeAllLabel, width, onSeeAll) {
        SeeAll(seeAllLabel, width, CardSizes.liveChannelHeight, onSeeAll)
    }
    val now = guide.now.takeIf { it > 0L } ?: System.currentTimeMillis()
    val clock = rememberUpdatedState(now)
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
        val name = LocalChannelNames.current.of(channel).name
        val heroContent = channelHeroContent(channel, programme, now, context, dotSep).copy(title = name)
        LiveChannelTile(
            channel = channel,
            programme = remember(programme) { programme?.let { XtEpgEntry(it.title, it.description, it.startMs, it.stopMs, it.id) } },
            now = clock,
            favorite = true,
            width = width,
            onClick = { onPlayChannel(channel.id, channels) },
            modifier = Modifier.keyHint(WATCH_ONLY).onFocusChanged {
                if (it.hasFocus) onCardFocused(channel.id, heroContent)
            },
        )
    }
}
