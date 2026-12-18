package tv.own.owntv.features.search

import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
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
    SearchKind.LIVE,
    SearchKind.MOVIES,
    SearchKind.SERIES,
    SearchKind.TV_SHOWS,
)

internal enum class SearchListContentType {
    KEYBOARD,
    LAUNCHER_JUMP,
    LAUNCHER_RECENT,
    LAUNCHER_HINT,
    FILTERS,
    SKELETON,
    EMPTY,
    ROW_CHANNELS,
    ROW_MOVIES,
    ROW_SERIES,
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
    val tmdbWins: Boolean,
    val nowMs: Long,
)

internal data class SearchResultActions(
    val onSelectChannel: (key: String, ChannelEntity) -> Unit,
    val onSelectMovie: (key: String, MovieEntity) -> Unit,
    val onSelectSeries: (key: String, SeriesEntity) -> Unit,
    val onSelectProgramme: (key: String, ChannelEntity) -> Unit,
    val onFocusVod: (Any?) -> Unit,
    val onShowOnly: (SearchKind) -> Unit,
    val requesterFor: (String) -> FocusRequester,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SearchFilterRow(
    results: SearchResults,
    selectedKinds: Set<SearchKind>,
    allFilterFocus: FocusRequester,
    filterFocus: Map<SearchKind, FocusRequester>,
    horizontalPadding: Dp,
    onClearFilters: () -> Unit,
    onToggleKind: (SearchKind) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = horizontalPadding)
            .focusGroup(),
        horizontalArrangement = Arrangement.spacedBy(spacing.sm),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        PillButton(
            text = stringResource(R.string.search_filter_all),
            onClick = onClearFilters,
            primary = selectedKinds.isEmpty(),
            modifier = Modifier.focusRequester(allFilterFocus),
        )
        FILTER_ORDER.forEach { kind ->
            val label = stringResource(
                R.string.search_filter_with_count,
                searchKindLabel(kind),
                formatSearchCount(results.count(kind)),
            )
            PillButton(
                text = label,
                onClick = { onToggleKind(kind) },
                primary = kind in selectedKinds,
                modifier = Modifier.focusRequester(filterFocus.getValue(kind)),
            )
        }
    }
}

internal fun LazyListScope.emitGroupedSearchResults(
    data: SearchResultUiData,
    selectedKinds: Set<SearchKind>,
    rowStates: Map<SearchSectionKind, LazyListState>,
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
            SearchSectionKind.CHANNELS -> emitChannelsRow(data, rowStates.getValue(section), actions)
            SearchSectionKind.MOVIES -> emitMoviesRow(data, rowStates.getValue(section), actions)
            SearchSectionKind.SERIES -> emitSeriesRow(data, rowStates.getValue(section), actions)
            SearchSectionKind.PROGRAMMES -> emitProgrammesRow(data, rowStates.getValue(section), actions)
        }
    }
}

internal fun LazyListScope.emitSingleKindGrid(
    section: SearchSectionKind,
    data: SearchResultUiData,
    availableWidthDp: Float,
    gapDp: Float,
    horizontalPadding: Dp,
    actions: SearchResultActions,
) {
    val cardWidthDp = gridCardWidthDp(section)
    val columns = gridColumnsForWidth(availableWidthDp, cardWidthDp, gapDp)
    item(key = "grid-header-${section.name}", contentType = SearchListContentType.GRID_HEADER) {
        GridSectionHeader(section, data.results.count(section.toSearchKind()), horizontalPadding)
    }
    when (section) {
        SearchSectionKind.CHANNELS -> emitChannelsGrid(data, columns, horizontalPadding, actions)
        SearchSectionKind.MOVIES -> emitMoviesGrid(data, columns, horizontalPadding, actions)
        SearchSectionKind.SERIES -> emitSeriesGrid(data, columns, horizontalPadding, actions)
        SearchSectionKind.PROGRAMMES -> emitProgrammesGrid(data, columns, horizontalPadding, actions)
    }
}

private fun gridCardWidthDp(section: SearchSectionKind): Float = when (section) {
    SearchSectionKind.CHANNELS -> CardSizes.channelWidth.value
    SearchSectionKind.MOVIES, SearchSectionKind.SERIES -> CardSizes.posterWidth.value
    SearchSectionKind.PROGRAMMES -> CardSizes.landscapeWidth.value
}

private fun LazyListScope.emitChannelsGrid(
    data: SearchResultUiData,
    columns: Int,
    horizontalPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.channels,
        columns = columns,
        section = SearchSectionKind.CHANNELS,
        horizontalPadding = horizontalPadding,
        keyOf = { searchResultKey(SearchSectionKind.CHANNELS, it.channel.id) },
    ) { item, key ->
        SearchChannelCard(
            row = item,
            nowProgramme = data.nowProgrammes[item.channel.id],
            nowPlayingTitle = data.nowPlaying[item.channel.id],
            nowMs = data.nowMs,
            onClick = { actions.onSelectChannel(key, item.channel) },
            modifier = Modifier.focusRequester(actions.requesterFor(key)),
        )
    }
}

private fun LazyListScope.emitMoviesGrid(
    data: SearchResultUiData,
    columns: Int,
    horizontalPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.movies,
        columns = columns,
        section = SearchSectionKind.MOVIES,
        horizontalPadding = horizontalPadding,
        keyOf = { searchResultKey(SearchSectionKind.MOVIES, it.id) },
    ) { item, key ->
        SearchMovieCard(
            movie = item,
            cachedPoster = data.cachedMoviePosters[item.id],
            meta = data.resolvedVodMeta[key],
            tmdbWins = data.tmdbWins,
            onFocused = { actions.onFocusVod(item) },
            onClick = { actions.onSelectMovie(key, item) },
            modifier = Modifier.focusRequester(actions.requesterFor(key)),
        )
    }
}

private fun LazyListScope.emitSeriesGrid(
    data: SearchResultUiData,
    columns: Int,
    horizontalPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.series,
        columns = columns,
        section = SearchSectionKind.SERIES,
        horizontalPadding = horizontalPadding,
        keyOf = { searchResultKey(SearchSectionKind.SERIES, it.id) },
    ) { item, key ->
        SearchSeriesCard(
            series = item,
            cachedPoster = data.cachedSeriesPosters[item.id],
            meta = data.resolvedVodMeta[key],
            tmdbWins = data.tmdbWins,
            onFocused = { actions.onFocusVod(item) },
            onClick = { actions.onSelectSeries(key, item) },
            modifier = Modifier.focusRequester(actions.requesterFor(key)),
        )
    }
}

private fun LazyListScope.emitProgrammesGrid(
    data: SearchResultUiData,
    columns: Int,
    horizontalPadding: Dp,
    actions: SearchResultActions,
) {
    emitChunkedGridRows(
        items = data.results.programmes,
        columns = columns,
        section = SearchSectionKind.PROGRAMMES,
        horizontalPadding = horizontalPadding,
        keyOf = { searchResultKey(SearchSectionKind.PROGRAMMES, it.programme.id, it.channel.id) },
    ) { item, key ->
        SearchProgrammeCard(
            found = item,
            nowMs = data.nowMs,
            onClick = { actions.onSelectProgramme(key, item.channel) },
            modifier = Modifier.focusRequester(actions.requesterFor(key)),
        )
    }
}

private fun <T> LazyListScope.emitChunkedGridRows(
    items: List<T>,
    columns: Int,
    section: SearchSectionKind,
    horizontalPadding: Dp,
    keyOf: (T) -> String,
    card: @Composable (item: T, key: String) -> Unit,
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
                .padding(horizontal = horizontalPadding, vertical = spacing.xs),
            horizontalArrangement = Arrangement.spacedBy(spacing.lg),
        ) {
            rowItems.forEach { item -> card(item, keyOf(item)) }
        }
    }
}

private fun LazyListScope.emitChannelsRow(
    data: SearchResultUiData,
    listState: LazyListState,
    actions: SearchResultActions,
) {
    val channels = data.results.channels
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
        ) { item ->
            val key = searchResultKey(SearchSectionKind.CHANNELS, item.channel.id)
            SearchChannelCard(
                row = item,
                nowProgramme = data.nowProgrammes[item.channel.id],
                nowPlayingTitle = data.nowPlaying[item.channel.id],
                nowMs = data.nowMs,
                onClick = { actions.onSelectChannel(key, item.channel) },
                modifier = Modifier.focusRequester(actions.requesterFor(key)),
            )
        }
    }
}

private fun LazyListScope.emitMoviesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    actions: SearchResultActions,
) {
    val movies = data.results.movies
    item(key = "row-movies", contentType = SearchListContentType.ROW_MOVIES) {
        val heading = sectionHeading(SearchSectionKind.MOVIES, movies.size)
        val seeAll = rememberSeeAll(
            count = movies.size,
            width = CardSizes.posterWidth,
            height = CardSizes.posterHeight,
            onClick = { actions.onShowOnly(SearchKind.MOVIES) },
        )
        ContentRow(
            title = heading,
            items = movies,
            key = { searchResultKey(SearchSectionKind.MOVIES, it.id) },
            seeAll = seeAll,
            listState = listState,
        ) { movie ->
            val key = searchResultKey(SearchSectionKind.MOVIES, movie.id)
            SearchMovieCard(
                movie = movie,
                cachedPoster = data.cachedMoviePosters[movie.id],
                meta = data.resolvedVodMeta[key],
                tmdbWins = data.tmdbWins,
                onFocused = { actions.onFocusVod(movie) },
                onClick = { actions.onSelectMovie(key, movie) },
                modifier = Modifier.focusRequester(actions.requesterFor(key)),
            )
        }
    }
}

private fun LazyListScope.emitSeriesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    actions: SearchResultActions,
) {
    val series = data.results.series
    item(key = "row-series", contentType = SearchListContentType.ROW_SERIES) {
        val heading = sectionHeading(SearchSectionKind.SERIES, series.size)
        val seeAll = rememberSeeAll(
            count = series.size,
            width = CardSizes.posterWidth,
            height = CardSizes.posterHeight,
            onClick = { actions.onShowOnly(SearchKind.SERIES) },
        )
        ContentRow(
            title = heading,
            items = series,
            key = { searchResultKey(SearchSectionKind.SERIES, it.id) },
            seeAll = seeAll,
            listState = listState,
        ) { show ->
            val key = searchResultKey(SearchSectionKind.SERIES, show.id)
            SearchSeriesCard(
                series = show,
                cachedPoster = data.cachedSeriesPosters[show.id],
                meta = data.resolvedVodMeta[key],
                tmdbWins = data.tmdbWins,
                onFocused = { actions.onFocusVod(show) },
                onClick = { actions.onSelectSeries(key, show) },
                modifier = Modifier.focusRequester(actions.requesterFor(key)),
            )
        }
    }
}

private fun LazyListScope.emitProgrammesRow(
    data: SearchResultUiData,
    listState: LazyListState,
    actions: SearchResultActions,
) {
    val programmes = data.results.programmes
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
        ) { found ->
            val key = searchResultKey(SearchSectionKind.PROGRAMMES, found.programme.id, found.channel.id)
            SearchProgrammeCard(
                found = found,
                nowMs = data.nowMs,
                onClick = { actions.onSelectProgramme(key, found.channel) },
                modifier = Modifier.focusRequester(actions.requesterFor(key)),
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
    return remember(label, width, height, onClick) {
        SeeAll(label = label, width = width, height = height, onClick = onClick)
    }
}

@Composable
private fun GridSectionHeader(section: SearchSectionKind, count: Int, horizontalPadding: Dp) {
    MonoText(
        text = sectionHeading(section, count),
        modifier = Modifier.padding(horizontal = horizontalPadding),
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
private fun sectionHeading(section: SearchSectionKind, count: Int): String = stringResource(
    R.string.search_section_heading_with_count,
    searchKindLabel(section.toSearchKind()),
    formatSearchCount(count),
)
