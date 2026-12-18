package tv.own.owntv.features.search

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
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
import tv.own.owntv.ui.shared.text.MonoText
import tv.own.owntv.ui.shared.theme.MonoThemeTokens

private val DOCK_TOP_PADDING = 44.dp
private const val MIN_SEARCH_CHARS = 2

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

/**
 * Global search in the Mono design system, restyled in place for both the dock and top-tab shells.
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
            vm = vm,
            liveVm = liveVm,
            onGoToChannel = onGoToChannel,
            onGoToMovie = onGoToMovie,
            onOpenSeries = onOpenSeries,
            onChildFocused = onChildFocused,
            returnToHomeOnBack = returnToHomeOnBack,
            onReturnToHome = onReturnToHome,
            focusOnOpen = focusOnOpen,
            onEntryHook = onEntryHook,
            modifier = modifier,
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
        query = query,
        intent = intent,
        recent = recent,
        kinds = kinds,
        results = results,
        uiData = SearchResultUiData(
            results = shown,
            nowProgrammes = nowProgrammes,
            nowPlaying = nowPlaying,
            cachedMoviePosters = cachedMoviePosters,
            cachedSeriesPosters = cachedSeriesPosters,
            resolvedVodMeta = resolvedVodMeta,
            tmdbWins = metadataMode.tmdbWins,
            nowMs = System.currentTimeMillis(),
        ),
        searching = searching,
        showingResults = showingResults,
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
    val localeLanguage = LocalConfiguration.current.locales[0].language
    var keyboardLayout by rememberSaveable { mutableStateOf(SearchKeyboardLayouts.defaultForLanguage(localeLanguage)) }
    var pendingGridKind by remember { mutableStateOf<SearchKind?>(null) }
    var pendingIntentFocus by remember { mutableStateOf(false) }

    SearchSideEffects(vm, liveVm, state.uiData.results, targets, onEntryHook, returnToHomeOnBack, state.query, state.intent, onReturnToHome)
    val actions = rememberSearchActions(vm, targets, onGoToChannel, onGoToMovie, onOpenSeries) {
        pendingGridKind = it
    }

    SearchScreenLayout(
        vm = vm,
        state = state,
        targets = targets,
        keyboardLayout = keyboardLayout,
        onToggleLayout = { keyboardLayout = SearchKeyboardLayouts.toggle(keyboardLayout) },
        focusOnOpen = focusOnOpen,
        pendingGridKind = pendingGridKind,
        onConsumeGridKind = { pendingGridKind = null },
        pendingIntentFocus = pendingIntentFocus,
        onConsumeIntentFocus = { pendingIntentFocus = false },
        onSelectIntent = { pendingIntentFocus = true; vm.setIntent(it) },
        actions = actions,
        onChildFocused = onChildFocused,
        modifier = modifier,
    )
}

@Composable
private fun SearchSideEffects(
    vm: SearchViewModel,
    liveVm: LiveViewModel,
    shown: SearchResults,
    targets: SearchFocusTargets,
    onEntryHook: (((() -> Boolean)?) -> Unit)?,
    returnToHomeOnBack: Boolean,
    query: String,
    intent: SearchIntent?,
    onReturnToHome: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { liveVm.stopPreview() }
    LaunchedEffect(shown.channels.map { it.channel.id }) {
        liveVm.ensureNowPlaying(shown.channels.map { it.channel })
    }
    DisposableEffect(onEntryHook) {
        onEntryHook?.invoke {
            val backKey = vm.lastFocusKey
            (backKey != null && runCatching { targets.requesterFor(backKey).requestFocus() }.getOrDefault(false)) ||
                runCatching { targets.firstKeyFocus.requestFocus() }.getOrDefault(false) ||
                runCatching { targets.fieldFocus.requestFocus() }.getOrDefault(false)
        }
        onDispose { onEntryHook?.invoke(null) }
    }
    BackHandler(enabled = returnToHomeOnBack || query.isNotBlank() || intent != null) {
        vm.setQuery(""); vm.setIntent(null); vm.clearKinds(); vm.lastFocusKey = null
        if (returnToHomeOnBack) {
            onReturnToHome()
        } else {
            scope.launch {
                runCatching { targets.listState.scrollToItem(0) }
                withFrameNanos { }
                if (!runCatching { targets.firstKeyFocus.requestFocus() }.getOrDefault(false)) {
                    runCatching { targets.fieldFocus.requestFocus() }
                }
            }
        }
    }
}

@Composable
private fun rememberSearchActions(
    vm: SearchViewModel,
    targets: SearchFocusTargets,
    onGoToChannel: (ChannelEntity) -> Unit,
    onGoToMovie: (MovieEntity) -> Unit,
    onOpenSeries: (SeriesEntity) -> Unit,
    onPendingGridKind: (SearchKind) -> Unit,
): SearchResultActions = remember(vm, targets, onGoToChannel, onGoToMovie, onOpenSeries) {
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
        onFocusVod = vm::focusVod,
        onShowOnly = { kind -> onPendingGridKind(kind); vm.showOnly(kind) },
        requesterFor = targets::requesterFor,
    )
}

@Composable
private fun SearchScreenLayout(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    keyboardLayout: SearchKeyboardLayout,
    onToggleLayout: () -> Unit,
    focusOnOpen: Boolean,
    pendingGridKind: SearchKind?,
    onConsumeGridKind: () -> Unit,
    pendingIntentFocus: Boolean,
    onConsumeIntentFocus: () -> Unit,
    onSelectIntent: (SearchIntent) -> Unit,
    actions: SearchResultActions,
    onChildFocused: () -> Unit,
    modifier: Modifier = Modifier,
) {
    BoxWithConstraints(modifier.fillMaxSize().onFocusChanged { if (it.hasFocus) onChildFocused() }) {
        val spacing = MonoThemeTokens.spacing
        val horizontalPadding = spacing.tvSafeHorizontal
        val topPadding = belowShellTop(DOCK_TOP_PADDING, DOCK_TOP_PADDING)
        val availableWidthDp = (maxWidth - horizontalPadding * 2).value.coerceAtLeast(1f)
        val filterEntry = state.kinds.firstOrNull()?.let { targets.filterFocus.getValue(it) } ?: targets.allFilterFocus
        val keyboardDown = when {
            state.searching -> filterEntry
            state.showingResults -> firstResultKey(state.uiData.results)?.let(targets::requesterFor) ?: FocusRequester.Default
            else -> targets.jumpFocus
        }
        SearchFocusEffects(
            focusOnOpen, vm.lastFocusKey, state.uiData.results, state.searching, state.singleKind, state.kinds,
            state.isLoading, pendingGridKind, onConsumeGridKind, pendingIntentFocus, onConsumeIntentFocus,
            availableWidthDp, targets,
        )
        Column(Modifier.fillMaxSize().padding(top = topPadding)) {
            SearchTopArea(state, horizontalPadding, targets.fieldFocus, targets.firstKeyFocus, vm::setQuery)
            Spacer(Modifier.height(spacing.sm))
            SearchBodyList(
                vm, state, targets, keyboardLayout, onToggleLayout, keyboardDown,
                horizontalPadding, availableWidthDp, actions, onSelectIntent,
                Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SearchTopArea(
    state: SearchScreenState,
    horizontalPadding: Dp,
    fieldFocus: FocusRequester,
    fieldDown: FocusRequester,
    onQueryChange: (String) -> Unit,
) {
    val spacing = MonoThemeTokens.spacing
    val subtitle = searchSubtitle(state)
    Column(
        Modifier.fillMaxWidth().padding(horizontal = horizontalPadding),
        verticalArrangement = Arrangement.spacedBy(spacing.xs),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(spacing.md),
            verticalAlignment = Alignment.Bottom,
        ) {
            MonoText(
                text = stringResource(R.string.search_title),
                style = MonoThemeTokens.typography.title,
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
        SearchFieldRow(state.query, onQueryChange, fieldFocus, fieldDown, Modifier.fillMaxWidth())
    }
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

@Composable
private fun SearchBodyList(
    vm: SearchViewModel,
    state: SearchScreenState,
    targets: SearchFocusTargets,
    keyboardLayout: SearchKeyboardLayout,
    onToggleLayout: () -> Unit,
    keyboardDown: FocusRequester,
    horizontalPadding: Dp,
    availableWidthDp: Float,
    actions: SearchResultActions,
    onSelectIntent: (SearchIntent) -> Unit,
    modifier: Modifier = Modifier,
) {
    val spacing = MonoThemeTokens.spacing
    val scope = rememberCoroutineScope()
    val emptyTitle = emptySearchTitle(state)
    LazyColumn(
        state = targets.listState,
        modifier = modifier.focusGroup(),
        contentPadding = PaddingValues(bottom = spacing.tvSafeVertical),
        verticalArrangement = Arrangement.spacedBy(spacing.md),
    ) {
        item(key = "keyboard", contentType = SearchListContentType.KEYBOARD) {
            SearchOnScreenKeyboard(
                keyboardLayout,
                onKey = { key ->
                    if (key is SearchKey.ActionKey && key.action == SearchKeyAction.SWITCH_LANGUAGE) onToggleLayout()
                    else vm.setQuery(SearchQueryEditor.apply(state.query, key))
                },
                targets.firstKeyFocus, targets.fieldFocus, keyboardDown, Modifier.padding(horizontal = horizontalPadding),
            )
        }
        if (state.searching) {
            item(key = "filters", contentType = SearchListContentType.FILTERS) {
                SearchFilterRow(state.results, state.kinds, targets.allFilterFocus, targets.filterFocus, horizontalPadding, vm::clearKinds, vm::toggleKind)
            }
        }
        when {
            !state.showingResults -> emitSearchLauncher(
                state.recent, targets.jumpFocus, horizontalPadding, onSelectIntent,
                onRecent = { term ->
                    vm.setQuery(term)
                    scope.launch { withFrameNanos { }; runCatching { targets.allFilterFocus.requestFocus() } }
                },
                onClearRecent = vm::clearRecentSearches,
            )
            state.isLoading -> emitSearchSkeletons()
            state.uiData.results.isEmpty -> emitSearchEmpty(emptyTitle, horizontalPadding) {
                vm.setQuery(""); vm.setIntent(null); vm.clearKinds()
                scope.launch { runCatching { targets.listState.scrollToItem(0) }; withFrameNanos { }; runCatching { targets.firstKeyFocus.requestFocus() } }
            }
            state.singleKind -> emitSingleKindGrid(
                state.kinds.single().toSectionKind(),
                state.uiData,
                availableWidthDp,
                spacing.lg.value,
                horizontalPadding,
                actions,
            )
            else -> emitGroupedSearchResults(state.uiData, state.kinds, targets.rowStates, actions)
        }
    }
}
