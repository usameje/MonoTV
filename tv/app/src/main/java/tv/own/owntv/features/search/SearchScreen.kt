package tv.own.owntv.features.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.koin.androidx.compose.koinViewModel
import tv.own.owntv.R
import tv.own.owntv.core.content.SearchIntent
import tv.own.owntv.core.content.SearchKind
import tv.own.owntv.core.content.SearchResults
import tv.own.owntv.core.database.entity.ChannelEntity
import tv.own.owntv.core.database.entity.MovieEntity
import tv.own.owntv.core.database.entity.SeriesEntity
import tv.own.owntv.features.live.LiveViewModel
import tv.own.owntv.features.shell.belowShellTop
import tv.own.owntv.features.shell.mono.MonoShellTheme
import tv.own.owntv.ui.shared.format.westernDigits
import tv.own.owntv.ui.shared.search.SearchKey
import tv.own.owntv.ui.shared.search.SearchKeyAction
import tv.own.owntv.ui.shared.search.SearchKeyboardLayout
import tv.own.owntv.ui.shared.search.SearchKeyboardLayouts
import tv.own.owntv.ui.shared.search.SearchQueryEditor
import tv.own.owntv.ui.shared.search.SearchSectionKind
import tv.own.owntv.ui.shared.search.searchResultKey
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val DOCK_TOP_PADDING = 44.dp
private val LEFT_COLUMN_MAX_WIDTH = 384.dp
private val LEFT_COLUMN_MIN_WIDTH = 320.dp
private const val LEFT_COLUMN_WIDTH_FRACTION = 0.42f
private const val MIN_SEARCH_CHARS = 2
private const val PREVIEW_DEBOUNCE_MS = 160L

private data class SearchScreenState(
    val query: String,
    val intent: SearchIntent?,
    val recent: List<String>,
    val kinds: Set<SearchKind>,
    val results: SearchResults,
    val uiData: SearchResultUiData,
    val searching: Boolean,
    val showingResults: Boolean,
    val singleKind: Boolean,
    val isLoading: Boolean,
)

private data class SearchColumnTargets(val rightTop: FocusRequester, val rightBody: FocusRequester)

/**
 * Fixed two-column global search in the Mono design system, compatible with both shells.
 */
@Composable
fun SearchScreen(
    onGoToChannel: (ChannelEntity) -> Unit,
    onGoToMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onChildFocused: () -> Unit,
    liveVm: LiveViewModel,
    @Suppress("unused") previewEnabled: Boolean,
    modifier: Modifier = Modifier,
    vm: SearchViewModel = koinViewModel(),
    returnToHomeOnBack: Boolean = false,
    onReturnToHome: () -> Unit = {},
    focusOnOpen: Boolean = true,
    onEntryHook: (((() -> Boolean)?) -> Unit)? = null,
) {
    MonoShellTheme {
        SearchScreenContent(
            vm, liveVm, onGoToChannel, onGoToMovie, onOpenSeries, onChildFocused,
            returnToHomeOnBack, onReturnToHome, focusOnOpen, onEntryHook, modifier,
        )
    }
}

@Composable
private fun rememberSearchScreenState(vm: SearchViewModel, liveVm: LiveViewModel): SearchScreenState {
    val query by vm.query.collectAsStateWithLifecycle()
    val results by vm.results.collectAsStateWithLifecycle()
    val curated by vm.curatedResults.collectAsStateWithLifecycle()
    val intent by vm.intent.collectAsStateWithLifecycle()
    val recent by vm.recentSearches.collectAsStateWithLifecycle()
    val kinds by vm.kinds.collectAsStateWithLifecycle()
    val isSearching by vm.isSearching.collectAsStateWithLifecycle()
    val isLoadingCurated by vm.isLoadingCurated.collectAsStateWithLifecycle()
    val metadataMode by vm.metadataMode.collectAsStateWithLifecycle()
    val cachedMoviePosters by vm.cachedMoviePosters.collectAsStateWithLifecycle()
    val cachedSeriesPosters by vm.cachedSeriesPosters.collectAsStateWithLifecycle()
    val resolvedVodMeta by vm.resolvedVodMeta.collectAsStateWithLifecycle()
    val nowPlaying by liveVm.nowPlaying.collectAsStateWithLifecycle()
    val nowProgrammes by liveVm.nowProgrammes.collectAsStateWithLifecycle()
    val searching = query.trim().length >= MIN_SEARCH_CHARS
    val showingResults = searching || intent != null
    val shown = if (searching) results.only(kinds) else curated.only(kinds)
    return SearchScreenState(
        query = query, intent = intent, recent = recent, kinds = kinds, results = results,
        uiData = SearchResultUiData(
            shown, nowProgrammes, nowPlaying, cachedMoviePosters, cachedSeriesPosters,
            resolvedVodMeta, metadataMode.tmdbWins, System.currentTimeMillis(),
        ),
        searching = searching, showingResults = showingResults,
        singleKind = showingResults && kinds.size == 1,
        isLoading = (searching && isSearching) || (intent != null && isLoadingCurated),
    )
}

@Composable
private fun SearchScreenContent(
    vm: SearchViewModel,
    liveVm: LiveViewModel,
    onGoToChannel: (ChannelEntity) -> Unit,
    onGoToMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onChildFocused: () -> Unit,
    returnToHomeOnBack: Boolean,
    onReturnToHome: () -> Unit,
    focusOnOpen: Boolean,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val state = rememberSearchScreenState(vm, liveVm)
    val targets = rememberSearchFocusTargets()
    val scope = rememberCoroutineScope()
    val uiIsRtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val localeLanguage = LocalConfiguration.current.locales[0].language
    var keyboardLayout by rememberSaveable { mutableStateOf(SearchKeyboardLayouts.defaultForLanguage(localeLanguage)) }
    var showLayoutPicker by remember { mutableStateOf(false) }
    var pendingGridKind by remember { mutableStateOf<SearchKind?>(null) }
    var pendingIntentFocus by remember { mutableStateOf(false) }
    var rawFocusedKey by remember { mutableStateOf(vm.lastFocusKey) }
    var previewKey by remember { mutableStateOf(vm.lastFocusKey) }
    var lastQueryKey by remember { mutableStateOf(state.query.trim() to state.intent) }

    SearchPreviewEffects(
        vm, state.query, state.intent, state.uiData.results, lastQueryKey, rawFocusedKey, previewKey,
        onQueryKeyChanged = { lastQueryKey = it; rawFocusedKey = null; previewKey = null },
        onPreviewKeyChanged = { previewKey = it },
    )
    SearchSideEffects(
        vm, liveVm, state, targets, onEntryHook, returnToHomeOnBack,
        onResetPreview = { rawFocusedKey = null; previewKey = null }, onReturnToHome = onReturnToHome,
    )
    val actions = rememberSearchActions(
        vm, targets, uiIsRtl, onGoToChannel, onGoToMovie, onOpenSeries,
        onFocusKey = { rawFocusedKey = it }, onPendingGridKind = { pendingGridKind = it },
    )
    val nextLayout = SearchKeyboardLayouts.nextForLanguage(keyboardLayout, localeLanguage)
    val dismissPicker: () -> Unit = {
        showLayoutPicker = false
        scope.launch { withFrameNanos { }; runCatching { targets.switchLangFocus.requestFocus() } }
    }
    SearchSplitLayout(
        vm, state, targets, keyboardLayout, nextLayout, previewKey, uiIsRtl, focusOnOpen,
        pendingGridKind, { pendingGridKind = null }, pendingIntentFocus, { pendingIntentFocus = false },
        { keyboardLayout = nextLayout }, { showLayoutPicker = true },
        { pendingIntentFocus = true; vm.setIntent(it) }, actions, onChildFocused, modifier,
    )
    if (showLayoutPicker) {
        SearchKeyboardLayoutPickerPopup(keyboardLayout, { chosen -> keyboardLayout = chosen; dismissPicker() }, dismissPicker)
    }
}

@Composable
private fun SearchPreviewEffects(
    vm: SearchViewModel,
    query: String,
    intent: SearchIntent?,
    results: SearchResults,
    lastQueryKey: Pair<String, SearchIntent?>,
    rawFocusedKey: String?,
    previewKey: String?,
    onQueryKeyChanged: (Pair<String, SearchIntent?>) -> Unit,
    onPreviewKeyChanged: (String?) -> Unit,
) {
    LaunchedEffect(query.trim(), intent) {
        val nextKey = query.trim() to intent
        if (nextKey != lastQueryKey) onQueryKeyChanged(nextKey)
    }
    LaunchedEffect(rawFocusedKey) {
        if (rawFocusedKey != null && previewKey != null) delay(PREVIEW_DEBOUNCE_MS)
        onPreviewKeyChanged(rawFocusedKey)
    }
    LaunchedEffect(previewKey, results) {
        vm.focusVod(findVodItem(previewKey, results))
    }
}

@Composable
private fun SearchSideEffects(
    vm: SearchViewModel,
    liveVm: LiveViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    returnToHomeOnBack: Boolean,
    onResetPreview: () -> Unit,
    onReturnToHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val shown = state.uiData.results
    LaunchedEffect(Unit) { liveVm.stopPreview() }
    LaunchedEffect(shown.channels.map { it.channel.id }) { liveVm.ensureNowPlaying(shown.channels.map { it.channel }) }
    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke {
            val backKey = vm.lastFocusKey
            (backKey != null && runCatching { targets.requesterFor(backKey).requestFocus() }.getOrDefault(false)) ||
                runCatching { targets.firstKeyFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { targets.fieldFocus.requestFocus() }.getOrDefault(false)
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    val hasActiveState = state.kinds.isNotEmpty() || state.query.isNotBlank() || state.intent != null
    BackHandler(enabled = returnToHomeOnBack || hasActiveState) {
        if (state.showingResults && state.kinds.isNotEmpty()) {
            val previousKind = state.kinds.singleOrNull()
            vm.clearKinds()
            scope.launch {
                runCatching { targets.listState.scrollToItem(0) }
                withFrameNanos { }; focusFilterAfterUnwind(state.searching, previousKind, targets)
            }
        } else {
            vm.setQuery(""); vm.setIntent(null); vm.clearKinds(); vm.lastFocusKey = null; onResetPreview()
            if (returnToHomeOnBack) onReturnToHome() else scope.launch {
                runCatching { targets.listState.scrollToItem(0) }
                withFrameNanos { }
                if (!runCatching { targets.firstKeyFocus.requestFocus() }.getOrDefault(false)) runCatching { targets.fieldFocus.requestFocus() }
            }
        }
    }
}

private fun focusFilterAfterUnwind(searching: Boolean, previousKind: SearchKind?, targets: SearchFocusTargets) {
    if (!searching) {
        runCatching { targets.resultsColumnFocus.requestFocus() }
        return
    }
    val preferred = previousKind?.let { targets.filterFocus[it] } ?: targets.allFilterFocus
    if (!runCatching { preferred.requestFocus() }.getOrDefault(false) &&
        !runCatching { targets.allFilterFocus.requestFocus() }.getOrDefault(false)
    ) {
        runCatching { targets.filterRowFocus.requestFocus() }
    }
}

@Composable
private fun rememberSearchActions(
    vm: SearchViewModel,
    targets: SearchFocusTargets,
    uiIsRtl: Boolean,
    onGoToChannel: (ChannelEntity) -> Unit,
    onGoToMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onFocusKey: (String) -> Unit,
    onPendingGridKind: (SearchKind) -> Unit,
): SearchResultActions = remember(vm, targets, uiIsRtl, onGoToChannel, onGoToMovie, onOpenSeries) {
    fun openResult(key: String, navigate: () -> Unit) {
        vm.lastFocusKey = key
        vm.rememberCurrentQuery()
        navigate()
    }
    SearchResultActions(
        onSelectChannel = { key, ch -> openResult(key) { onGoToChannel(ch) } },
        onSelectMovie = { key, m -> openResult(key) { onGoToMovie(m) } },
        onSelectSeries = { key, s -> openResult(key) { onOpenSeries(s) } },
        onSelectProgramme = { key, ch -> openResult(key) { onGoToChannel(ch) } },
        onFocusResult = { key, vodItem -> onFocusKey(key); vm.focusVod(vodItem) },
        onShowOnly = { kind -> onPendingGridKind(kind); vm.showOnly(kind) },
        requesterFor = targets::requesterFor,
        keyboardReturnFocus = targets.keyboardGroupFocus,
        uiIsRtl = uiIsRtl,
    )
}

@Composable
private fun SearchSplitLayout(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    keyboardLayout: SearchKeyboardLayout,
    nextLayout: SearchKeyboardLayout,
    previewKey: String?,
    uiIsRtl: Boolean,
    focusOnOpen: Boolean,
    pendingGridKind: SearchKind?,
    onConsumeGridKind: () -> Unit,
    pendingIntentFocus: Boolean,
    onConsumeIntentFocus: () -> Unit,
    onToggleLayout: () -> Unit,
    onOpenLayoutPicker: () -> Unit,
    onSelectIntent: (SearchIntent) -> Unit,
    actions: SearchResultActions,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val spacing = MonoThemeTokens.spacing
        val topPadding = belowShellTop(DOCK_TOP_PADDING, DOCK_TOP_PADDING)
        val leftWidth = min(LEFT_COLUMN_MAX_WIDTH, (maxWidth - spacing.tvSafeHorizontal * 2) * LEFT_COLUMN_WIDTH_FRACTION)
            .coerceAtLeast(LEFT_COLUMN_MIN_WIDTH)
        val rightStart = spacing.md
        val rightEnd = spacing.tvSafeHorizontal
        val rightInnerWidthDp = (maxWidth - spacing.tvSafeHorizontal - leftWidth - spacing.md - rightStart - rightEnd)
            .value.coerceAtLeast(1f)
        val columnTargets = resolveColumnTargets(state, targets)

        SearchFocusEffects(
            focusOnOpen, vm.lastFocusKey, state.uiData.results, state.searching, state.singleKind, state.kinds,
            state.isLoading, pendingGridKind, onConsumeGridKind, pendingIntentFocus, onConsumeIntentFocus,
            rightInnerWidthDp, targets,
        )
        Row(Modifier.fillMaxSize().padding(top = topPadding)) {
            SearchLeftColumn(
                state, targets, keyboardLayout, nextLayout, columnTargets, uiIsRtl,
                leftWidth, vm::setQuery, onToggleLayout, onOpenLayoutPicker,
            )
            Spacer(Modifier.width(spacing.md))
            SearchRightColumn(
                vm, state, targets, previewKey, uiIsRtl, rightStart, rightEnd, rightInnerWidthDp,
                actions, onSelectIntent, Modifier.weight(1f).fillMaxHeight(),
            )
        }
    }
}

private fun resolveColumnTargets(state: SearchScreenState, targets: SearchFocusTargets): SearchColumnTargets = when {
    !state.showingResults -> SearchColumnTargets(targets.resultsColumnFocus, targets.resultsColumnFocus)
    state.isLoading -> {
        val target = if (state.searching) targets.filterRowFocus else FocusRequester.Cancel
        SearchColumnTargets(target, target)
    }
    else -> SearchColumnTargets(
        rightTop = if (state.searching) targets.filterRowFocus else targets.resultsColumnFocus,
        rightBody = targets.resultsColumnFocus,
    )
}

@Composable
private fun SearchLeftColumn(
    state: SearchScreenState,
    targets: SearchFocusTargets,
    keyboardLayout: SearchKeyboardLayout,
    nextLayout: SearchKeyboardLayout,
    columnTargets: SearchColumnTargets,
    uiIsRtl: Boolean,
    width: Dp,
    onQueryChange: (String) -> Unit,
    onToggleLayout: () -> Unit,
    onOpenLayoutPicker: () -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    Column(Modifier.width(width).fillMaxHeight().padding(start = spacing.tvSafeHorizontal, bottom = spacing.tvSafeVertical)) {
        SearchTitleRow(searchSubtitle(state))
        Spacer(Modifier.height(spacing.sm))
        SearchFieldRow(
            state.query, onQueryChange, targets.fieldFocus, targets.topRowKeyFocus,
            columnTargets.rightTop, uiIsRtl, Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(spacing.md))
        SearchOnScreenKeyboard(
            layout = keyboardLayout,
            nextLayout = nextLayout,
            onKey = { key ->
                if (key is SearchKey.ActionKey && key.action == SearchKeyAction.SWITCH_LANGUAGE) onToggleLayout()
                else onQueryChange(SearchQueryEditor.apply(state.query, key))
            },
            onOpenLayoutPicker = onOpenLayoutPicker,
            targets = targets,
            focusToResultsTop = columnTargets.rightTop,
            focusToResultsBody = columnTargets.rightBody,
            uiIsRtl = uiIsRtl,
        )
    }
}

@Composable
private fun SearchTitleRow(subtitle: String?) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(MonoThemeTokens.spacing.sm),
        verticalAlignment = Alignment.Bottom,
    ) {
        MonoText(
            text = stringResource(R.string.search_title),
            style = MonoThemeTokens.typography.heading,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle != null) {
            MonoText(
                text = subtitle,
                style = MonoThemeTokens.typography.meta,
                color = MonoThemeTokens.colors.onSurfaceMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun SearchRightColumn(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    previewKey: String?,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    availableWidthDp: Float,
    actions: SearchResultActions,
    onSelectIntent: (SearchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val previewModel = if (state.showingResults && !state.isLoading) resolveSearchPreview(previewKey, state.uiData) else null
    Column(modifier = modifier) {
        if (state.showingResults) {
            SearchRightPinnedHeader(vm, state, targets, previewModel, uiIsRtl, startPadding, endPadding)
        }
        SearchResultsList(
            vm, state, targets, uiIsRtl, startPadding, endPadding, availableWidthDp,
            actions, onSelectIntent, Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
private fun SearchRightPinnedHeader(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    previewModel: SearchPreviewModel?,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
) {
    val spacing = MonoThemeTokens.spacing
    if (state.isLoading) {
        SearchPreviewSkeleton(Modifier.padding(start = startPadding, end = endPadding))
        Spacer(Modifier.height(spacing.sm))
    } else if (previewModel != null) {
        SearchPreviewHeader(previewModel, Modifier.padding(start = startPadding, end = endPadding))
        Spacer(Modifier.height(spacing.sm))
    }
    if (state.searching) {
        SearchFilterRow(
            state.results, state.kinds, targets, targets.keyboardGroupFocus,
            uiIsRtl, startPadding, endPadding, vm::clearKinds, vm::toggleKind,
        )
        Spacer(Modifier.height(spacing.sm))
    }
}

@Composable
private fun SearchResultsList(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    uiIsRtl: Boolean,
    startPadding: Dp,
    endPadding: Dp,
    availableWidthDp: Float,
    actions: SearchResultActions,
    onSelectIntent: (SearchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val scope = rememberCoroutineScope()
    val emptyTitle = emptySearchTitle(state)
    val onEnterList: () -> Unit = {
        val target = when {
            !state.showingResults -> targets.launcherEntryFocus
            state.uiData.results.isEmpty -> targets.emptyClearFocus
            else -> firstResultKey(state.uiData.results)?.let(targets::requesterFor)
        }
        if (target != null) runCatching { target.requestFocus() }
    }
    LazyColumn(
        state = targets.listState,
        modifier = modifier.focusRequester(targets.resultsColumnFocus).focusProperties { onEnter = { onEnterList() } }.focusRestorer().focusGroup(),
        contentPadding = PaddingValues(bottom = spacing.tvSafeVertical),
        verticalArrangement = Arrangement.spacedBy(spacing.sm),
    ) {
        when {
            !state.showingResults -> emitSearchLauncher(
                state.recent, targets.launcherEntryFocus, targets.jumpFocus, targets.keyboardGroupFocus,
                uiIsRtl, startPadding, endPadding, onSelectIntent,
                onRecent = { term ->
                    vm.setQuery(term)
                    scope.launch { withFrameNanos { }; runCatching { targets.allFilterFocus.requestFocus() } }
                },
                onClearRecent = vm::clearRecentSearches,
            )
            state.isLoading -> emitSearchSkeletons(startPadding, endPadding)
            state.uiData.results.isEmpty -> emitSearchEmpty(
                emptyTitle, targets.emptyClearFocus, targets.keyboardGroupFocus, uiIsRtl, startPadding, endPadding,
            ) {
                vm.setQuery(""); vm.setIntent(null); vm.clearKinds()
                scope.launch {
                    runCatching { targets.listState.scrollToItem(0) }
                    withFrameNanos { }; runCatching { targets.firstKeyFocus.requestFocus() }
                }
            }
            state.singleKind -> emitSingleKindGrid(
                state.kinds.single().toSectionKind(), state.uiData, availableWidthDp,
                spacing.lg.value, startPadding, endPadding, actions,
            )
            else -> emitGroupedSearchResults(state.uiData, state.kinds, targets.rowStates, startPadding, endPadding, actions)
        }
    }
}

private fun findVodItem(key: String?, results: SearchResults): Any? = when {
    key == null -> results.series.firstOrNull() ?: results.movies.firstOrNull()
    key.startsWith('s') -> results.series.firstOrNull { searchResultKey(SearchSectionKind.SERIES, it.id) == key }
    key.startsWith('m') -> results.movies.firstOrNull { searchResultKey(SearchSectionKind.MOVIES, it.id) == key }
    else -> null
}

@Composable
private fun searchSubtitle(state: SearchScreenState): String? {
    if (!state.showingResults || state.isLoading) return null
    val shown = state.uiData.results
    val total = shown.channels.size + shown.movies.size + shown.series.size + shown.programmes.size
    val countText = pluralStringResource(R.plurals.search_result_count, total, total).westernDigits()
    return when {
        state.query.trim().length >= MIN_SEARCH_CHARS -> stringResource(
            R.string.search_section_heading_with_count,
            stringResource(R.string.search_query_quoted, state.query.trim()),
            countText,
        )
        state.intent != null -> stringResource(
            R.string.search_section_heading_with_count,
            searchIntentLabel(state.intent),
            countText,
        )
        else -> null
    }
}

@Composable
private fun emptySearchTitle(state: SearchScreenState): String =
    if (!state.showingResults || state.isLoading || !state.uiData.results.isEmpty) ""
    else if (state.searching) stringResource(R.string.search_nothing_found, state.query.trim())
    else stringResource(R.string.search_nothing_in_list, state.intent?.let { searchIntentLabel(it) }.orEmpty())
