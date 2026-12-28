package tv.own.owntv.features.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MetadataCacheEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.core.metadata.MetadataMode
import tv.own.owntv.core.parser.XtEpgEntry
import tv.own.owntv.ui.components.mono.CardSizes
import tv.own.owntv.ui.components.mono.ContentRow
import tv.own.owntv.ui.components.mono.PillButton
import tv.own.owntv.ui.components.mono.SeeAll
import tv.own.owntv.ui.shared.search.SearchSectionCounts
import tv.own.owntv.ui.shared.search.SearchSectionKind
import tv.own.owntv.ui.shared.search.formatSearchCount
import tv.own.owntv.ui.shared.search.gridColumnsForWidth
import tv.own.owntv.ui.shared.search.searchResultKey
import tv.own.owntv.ui.shared.search.shouldShowSeeAll
import tv.own.owntv.ui.shared.search.visibleSearchSections
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val FILTER_ORDER = listOf(
    SearchKind.SERIES,
    SearchKind.MOVIES,
    SearchKind.LIVE,
    SearchKind.TV_SHOWS,
)

internal enum class SearchListContentType {
    LAUNCHER_JUMP,
    LAUNCHER_RECENT,
    LAUNCHER_HINT,
    FILTER_PILL,
    SKELETON,
    EMPTY,
    ROW_SERIES,
    ROW_MOVIES,
    ROW_CHANNELS,
    ROW_PROGRAMMES,
    GRID_HEADER,
    GRID_ROW,
}

internal data class SearchResultUiData(
    val results: SearchResults,
    val nowProgrammes: Map<Long, XtEpgEntry>,
    val nowPlaying: Map<Long, String>,
    val cachedMoviePosters: Map<Long, String>,
    val cachedSeriesPosters: Map<Long, String>,
    val resolvedVodMeta: Map<String, MetadataCacheEntity>,
    val localImdbRatings: Map<String, Double>,
    val mode: MetadataMode,
    val nowMs: Long,
) {
    val tmdbWins: Boolean get() = mode.tmdbWins
}

internal data class SearchResultActions(
    val onSelectChannel: (key: String, ChannelEntity) -> Unit,
    val onSelectMovie: (key: String, MovieEntity) -> Unit,
    val onSelectSeries: (key: String, SeriesEntity) -> Unit,
    val onSelectProgramme: (key: String, ChannelEntity) -> Unit,
    val onFocusResult: (key: String, vodItem: Any?) -> Unit,
    val onShowOnly: (SearchKind) -> Unit,
    val requesterFor: (String) -> FocusRequester,
    val keyboardReturnFocus: FocusRequester,
    val uiIsRtl: Boolean,
)

@Composable
internal fun SearchFilterRow(
    results: SearchResults,
    selectedKinds: Set<SearchKind>,
    targets: SearchFocusTargets,
    keyboardReturnFocus: FocusRequester,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    onClearFilters: () -> Unit,
    onToggleKind: (SearchKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    LazyRow(
        state = rememberLazyListState(),
        modifier = modifier
            .fillMaxWidth()
            .focusRequester(targets.filterRowFocus)
            .focusRestorer()
            .focusGroup(),
        contentPadding = PaddingValues(start = startPadding, end = endPadding),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        item(key = "filter-all", contentType = SearchListContentType.FILTER_PILL) {
            PillButton(
                text = stringResource(R.string.search_filter_all),
                onClick = onClearFilters,
                primary = selectedKinds.isEmpty(),
                modifier = Modifier
                    .focusRequester(targets.allFilterFocus)
                    .focusProperties {
                        if (uiIsRtl) right = keyboardReturnFocus else left = keyboardReturnFocus
                        down = targets.resultsColumnFocus
                    },
            )
        }
        items(
            items = FILTER_ORDER,
            key = { it.name },
            contentType = { SearchListContentType.FILTER_PILL },
        ) { kind ->
            val label = stringResource(
                R.string.search_filter_with_count,
                searchFilterKindLabel(kind),
                formatSearchCount(results.count(kind)),
            )
            PillButton(
                text = label,
                onClick = { onToggleKind(kind) },
                primary = kind in selectedKinds,
                modifier = Modifier
                    .focusRequester(targets.filterFocus.getValue(kind))
                    .focusProperties { down = targets.resultsColumnFocus },
            )
        }
    }
}

internal fun LazyListScope.emitGroupedSearchResults(
    data: SearchResultUiData,
    selectedKinds: Set<SearchKind>,
    rowStates: Map<SearchSectionKind, LazyListState>,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val shown = data.results
    val counts = SearchSectionCounts(
        channels = shown.channels.size,
        movies = shown.movies.size,
        series = shown.series.size,
        programmes = shown.programmes.size,
    )
    val selectedSections = selectedKinds.map { it.toSectionKind() }.toSet()
    visibleSearchSections(counts, selectedSections).forEach { section ->
        when (section) {
            SearchSectionKind.SERIES -> emitSeriesRow(data, rowStates.getValue(section), startPadding, endPadding, actions)
            SearchSectionKind.MOVIES -> emitMoviesRow(data, rowStates.getValue(section), startPadding, endPadding, actions)
            SearchSectionKind.CHANNELS -> emitChannelsRow(data, rowStates.getValue(section), startPadding, endPadding, actions)
            SearchSectionKind.PROGRAMMES -> emitProgrammesRow(data, rowStates.getValue(section), startPadding, endPadding, actions)
        }
    }
}

internal fun LazyListScope.emitSingleKindGrid(
    section: SearchSectionKind,
    data: SearchResultUiData,
    availableWidthDp: Float,
    gapDp: Float,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val columns = gridColumnsForWidth(availableWidthDp, searchCardWidthDp(section), gapDp)
    item(key = "grid-header-${section.name}", contentType = SearchListContentType.GRID_HEADER) {
        GridSectionHeader(section, data.results.count(section.toSearchKind()), startPadding, endPadding)
    }
    when (section) {
        SearchSectionKind.SERIES -> emitSeriesGrid(data, columns, startPadding, endPadding, actions)
        SearchSectionKind.MOVIES -> emitMoviesGrid(data, columns, startPadding, endPadding, actions)
        SearchSectionKind.CHANNELS -> emitChannelsGrid(data, columns, startPadding, endPadding, actions)
        SearchSectionKind.PROGRAMMES -> emitProgrammesGrid(data, columns, startPadding, endPadding, actions)
    }
}

private fun startEdgeModifier(isStart: Boolean, actions: SearchResultActions): Modifier =
    if (!isStart) {
        Modifier
    } else {
        Modifier.focusProperties {
            if (actions.uiIsRtl) right = actions.keyboardReturnFocus else left = actions.keyboardReturnFocus
        }
    }

private fun LazyListScope.emitSeriesGrid(
    data: SearchResultUiData,
    columns: Int,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.series,
        columns = columns,
        section = SearchSectionKind.SERIES,
        startPadding = startPadding,
        endPadding = endPadding,
        keyOf = { searchResultKey(SearchSectionKind.SERIES, it.id) },
    ) { item, key, col ->
        SearchSeriesCard(
            series = item,
            cachedPoster = data.cachedSeriesPosters[item.id],
            meta = data.resolvedVodMeta[key],
            localImdbRating = data.localImdbRatings["s${item.id}"],
            mode = data.mode,
            onFocused = { actions.onFocusResult(key, item) },
            onClick = { actions.onSelectSeries(key, item) },
            modifier = Modifier
                .focusRequester(actions.requesterFor(key))
                .then(startEdgeModifier(col == 0, actions)),
        )
    }
}

private fun LazyListScope.emitMoviesGrid(
    data: SearchResultUiData,
    columns: Int,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.movies,
        columns = columns,
        section = SearchSectionKind.MOVIES,
        startPadding = startPadding,
        endPadding = endPadding,
        keyOf = { searchResultKey(SearchSectionKind.MOVIES, it.id) },
    ) { item, key, col ->
        SearchMovieCard(
            movie = item,
            cachedPoster = data.cachedMoviePosters[item.id],
            meta = data.resolvedVodMeta[key],
            localImdbRating = data.localImdbRatings["m${item.id}"],
            mode = data.mode,
            onFocused = { actions.onFocusResult(key, item) },
            onClick = { actions.onSelectMovie(key, item) },
            modifier = Modifier
                .focusRequester(actions.requesterFor(key))
                .then(startEdgeModifier(col == 0, actions)),
        )
    }
}

private fun LazyListScope.emitChannelsGrid(
    data: SearchResultUiData,
    columns: Int,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.channels,
        columns = columns,
        section = SearchSectionKind.CHANNELS,
        startPadding = startPadding,
        endPadding = endPadding,
        keyOf = { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) },
    ) { item, key, col ->
        SearchChannelCard(
            row = item,
            nowProgramme = data.nowProgrammes[item.channel.id],
            nowPlayingTitle = data.nowPlaying[item.channel.id],
            nowMs = data.nowMs,
            onFocused = { actions.onFocusResult(key, null) },
            onClick = { actions.onSelectChannel(key, item.channel) },
            modifier = Modifier
                .focusRequester(actions.requesterFor(key))
                .then(startEdgeModifier(col == 0, actions)),
        )
    }
}

private fun LazyListScope.emitProgrammesGrid(
    data: SearchResultUiData,
    columns: Int,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.programmes,
        columns = columns,
        section = SearchSectionKind.PROGRAMMES,
        startPadding = startPadding,
        endPadding = endPadding,
        keyOf = { searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id) },
    ) { item, key, col ->
        SearchProgrammeCard(
            found = item,
            nowMs = data.nowMs,
            onFocused = { actions.onFocusResult(key, null) },
            onClick = { actions.onSelectProgramme(key, item.channel) },
            modifier = Modifier
                .focusRequester(actions.requesterFor(key))
                .then(startEdgeModifier(col == 0, actions)),
        )
    }
}

private fun <T> LazyListScope.emitChunkedGridRows(
    items: List<T>,
    columns: Int,
    section: SearchSectionKind,
    startPadding: Dp,
    endPadding: Dp,
    keyOf: (T) -> String,
    card: @Composable (item: T, key: String, column: Int) -> Unit,
) {
    val rows = items.chunked(columns.coerceAtLeast(1))
    itemsIndexed(
        items = rows,
        key = { index, rowItems -> "grid-${section.name}-$index-${rowItems.firstOrNull()?.let(keyOf).orEmpty()}" },
        contentType = { _, _ -> SearchListContentType.GRID_ROW },
    ) { _, rowItems ->
        val spacing = MonoThemeTokens.spacing
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = startPadding, end = endPadding, top = spacing.sm, bottom = spacing.sm),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            rowItems.forEachIndexed { col, item -> card(item, keyOf(item), col) }
        }
    }
}

private fun LazyListScope.emitSeriesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val series = data.results.series
    val firstKey = series.firstOrNull()?.let { searchResultKey(SearchSectionKind.SERIES, it.id) }
    item(key = "row-series", contentType = SearchListContentType.ROW_SERIES) {
        val heading = sectionHeading(SearchSectionKind.SERIES, series.size)
        val seeAll = rememberSeeAll(
            count = series.size,
            width = CardSizes.homePosterWidth,
            height = CardSizes.homePosterHeight,
            onClick = { actions.onShowOnly(SearchKind.SERIES) },
        )
        ContentRow(
            title = heading,
            items = series,
            key = { searchResultKey(SearchSectionKind.SERIES, it.id) },
            seeAll = seeAll,
            listState = listState,
            startPadding = startPadding,
            endPadding = endPadding,
            cardGap = CardSizes.homePosterGap,
        ) { show ->
            val key = searchResultKey(SearchSectionKind.SERIES, show.id)
            SearchSeriesCard(
                series = show,
                cachedPoster = data.cachedSeriesPosters[show.id],
                meta = data.resolvedVodMeta[key],
                localImdbRating = data.localImdbRatings["s${show.id}"],
                mode = data.mode,
                onFocused = { actions.onFocusResult(key, show) },
                onClick = { actions.onSelectSeries(key, show) },
                modifier = Modifier
                    .focusRequester(actions.requesterFor(key))
                    .then(startEdgeModifier(key == firstKey, actions)),
            )
        }
    }
}

private fun LazyListScope.emitMoviesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val movies = data.results.movies
    val firstKey = movies.firstOrNull()?.let { searchResultKey(SearchSectionKind.MOVIES, it.id) }
    item(key = "row-movies", contentType = SearchListContentType.ROW_MOVIES) {
        val heading = sectionHeading(SearchSectionKind.MOVIES, movies.size)
        val seeAll = rememberSeeAll(
            count = movies.size,
            width = CardSizes.homePosterWidth,
            height = CardSizes.homePosterHeight,
            onClick = { actions.onShowOnly(SearchKind.MOVIES) },
        )
        ContentRow(
            title = heading,
            items = movies,
            key = { searchResultKey(SearchSectionKind.MOVIES, it.id) },
            seeAll = seeAll,
            listState = listState,
            startPadding = startPadding,
            endPadding = endPadding,
            cardGap = CardSizes.homePosterGap,
        ) { movie ->
            val key = searchResultKey(SearchSectionKind.MOVIES, movie.id)
            SearchMovieCard(
                movie = movie,
                cachedPoster = data.cachedMoviePosters[movie.id],
                meta = data.resolvedVodMeta[key],
                localImdbRating = data.localImdbRatings["m${movie.id}"],
                mode = data.mode,
                onFocused = { actions.onFocusResult(key, movie) },
                onClick = { actions.onSelectMovie(key, movie) },
                modifier = Modifier
                    .focusRequester(actions.requesterFor(key))
                    .then(startEdgeModifier(key == firstKey, actions)),
            )
        }
    }
}

private fun LazyListScope.emitChannelsRow(
    data: SearchResultUiData,
    listState: LazyListState,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val channels = data.results.channels
    val firstKey = channels.firstOrNull()?.let { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) }
    item(key = "row-channels", contentType = SearchListContentType.ROW_CHANNELS) {
        val heading = sectionHeading(SearchSectionKind.CHANNELS, channels.size)
        val seeAll = rememberSeeAll(
            count = channels.size,
            width = CardSizes.channelWidth,
            height = CardSizes.channelHeight,
            onClick = { actions.onShowOnly(SearchKind.LIVE) },
        )
        ContentRow(
            title = heading,
            items = channels,
            key = { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) },
            seeAll = seeAll,
            listState = listState,
            startPadding = startPadding,
            endPadding = endPadding,
        ) { item ->
            val key = searchResultKey(SearchSectionKind.CHANNELS, item.channel.id)
            SearchChannelCard(
                row = item,
                nowProgramme = data.nowProgrammes[item.channel.id],
                nowPlayingTitle = data.nowPlaying[item.channel.id],
                nowMs = data.nowMs,
                onFocused = { actions.onFocusResult(key, null) },
                onClick = { actions.onSelectChannel(key, item.channel) },
                modifier = Modifier
                    .focusRequester(actions.requesterFor(key))
                    .then(startEdgeModifier(key == firstKey, actions)),
            )
        }
    }
}

private fun LazyListScope.emitProgrammesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    startPadding: Dp,
    endPadding: Dp,
    actions: SearchResultActions,
) {
    val programmes = data.results.programmes
    val firstKey = programmes.firstOrNull()?.let {
        searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id)
    }
    item(key = "row-programmes", contentType = SearchListContentType.ROW_PROGRAMMES) {
        val heading = sectionHeading(SearchSectionKind.PROGRAMMES, programmes.size)
        val seeAll = rememberSeeAll(
            count = programmes.size,
            width = CardSizes.landscapeWidth,
            height = CardSizes.landscapeHeight,
            onClick = { actions.onShowOnly(SearchKind.TV_SHOWS) },
        )
        ContentRow(
            title = heading,
            items = programmes,
            key = { searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id) },
            seeAll = seeAll,
            listState = listState,
            startPadding = startPadding,
            endPadding = endPadding,
        ) { found ->
            val key = searchResultKey(SearchSectionKind.PROGRAMMES, found.programme.id, found.channel.id)
            SearchProgrammeCard(
                found = found,
                nowMs = data.nowMs,
                onFocused = { actions.onFocusResult(key, null) },
                onClick = { actions.onSelectProgramme(key, found.channel) },
                modifier = Modifier
                    .focusRequester(actions.requesterFor(key))
                    .then(startEdgeModifier(key == firstKey, actions)),
            )
        }
    }
}

@Composable
private fun rememberSeeAll(
    count: Int,
    width: Dp,
    height: Dp,
    onClick: () -> Unit,
): SeeAll? {
    if (!shouldShowSeeAll(count, singleFilterActive = false)) return null
    val label = stringResource(R.string.home_see_all)
    return remember(label, width, height, onClick, count) {
        SeeAll(label = label, width = width, height = height, onClick = onClick, count = count)
    }
}

@Composable
private fun GridSectionHeader(
    section: SearchSectionKind,
    count: Int,
    startPadding: Dp,
    endPadding: Dp,
) {
    MonoText(
        text = sectionHeading(section, count),
        modifier = Modifier.padding(start = startPadding, end = endPadding),
        style = MonoThemeTokens.typography.heading,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
internal fun searchKindLabel(kind: SearchKind): String = stringResource(
    when (kind) {
        SearchKind.LIVE -> R.string.search_channels
        SearchKind.MOVIES -> R.string.common_nav_movies
        SearchKind.SERIES -> R.string.common_nav_series
        SearchKind.TV_SHOWS -> R.string.search_programmes_on_now
    },
)

@Composable
private fun searchFilterKindLabel(kind: SearchKind): String = stringResource(
    when (kind) {
        SearchKind.LIVE -> R.string.search_channels
        SearchKind.MOVIES -> R.string.common_nav_movies
        SearchKind.SERIES -> R.string.common_nav_series
        SearchKind.TV_SHOWS -> R.string.search_filter_on_now
    },
)

@Composable
private fun sectionHeading(section: SearchSectionKind, count: Int): String = stringResource(
    R.string.search_section_heading_with_count,
    searchKindLabel(section.toSearchKind()),
    formatSearchCount(count),
)
